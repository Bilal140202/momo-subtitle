package com.momosubtitle.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.momosubtitle.app.navigation.MomoRoot
import com.momosubtitle.core.ui.MomoSubtitleTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val incoming = sharedMedia(intent)
        setContent {
            MomoSubtitleTheme {
                MomoRoot(initialMediaUri = incoming)
            }
        }
    }

    /**
     * A video or audio file handed to us by the system share sheet or by
     * "Open with", so nobody has to go hunting for the file picker.
     */
    private fun sharedMedia(intent: Intent?): String? {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }

            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        return uri?.toString()
    }
}
