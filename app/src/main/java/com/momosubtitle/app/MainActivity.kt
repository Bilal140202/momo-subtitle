package com.momosubtitle.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.momosubtitle.app.navigation.MomoRoot
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.ui.MomoSubtitleTheme
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val incoming = sharedMedia(intent)
        setContent {
            // The theme is a setting, so it is read from settings rather than
            // fixed at build time. The app is drawn dark first: "system" on a
            // phone that has never been in light mode looks the way it always did.
            val mode by remember { Graph.settings.settings.map { it.themeMode } }
                .collectAsState(initial = "system")
            val dark = when (mode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            MomoSubtitleTheme(darkTheme = dark) {
                MomoRoot(initialMediaUri = incoming)
                UpdatePrompt()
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
