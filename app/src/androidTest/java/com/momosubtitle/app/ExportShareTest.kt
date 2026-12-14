package com.momosubtitle.app

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.momosubtitle.feature.export.shareIntentFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The share path, checked where it can actually fail.
 *
 * An intent that names a file is not proof that another app can read it: the
 * FileProvider has to be configured for that directory and the read grant has to
 * travel with the intent. So the test opens the URI back through the content
 * resolver, the way the receiving app would, and compares the bytes.
 */
@RunWith(AndroidJUnit4::class)
class ExportShareTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun theSharedFileIsOneAnotherAppCanRead() {
        val file = File(context.filesDir, "share-check.mp4")
        val payload = ByteArray(64 * 1024) { (it % 251).toByte() }
        file.writeBytes(payload)

        val intent = shareIntentFor(context, Uri.fromFile(file))

        assertEquals("it is a share", Intent.ACTION_SEND, intent.action)
        assertEquals("a video is shared", "video/mp4", intent.type)
        assertTrue(
            "the receiving app is granted read access",
            intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0
        )
        @Suppress("DEPRECATION")
        val stream: Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)
        assertNotNull("the file travels with the intent", stream)
        assertEquals("it is offered through the app's own provider", "content", stream!!.scheme)
        assertEquals("${context.packageName}.files", stream.authority)

        val read = context.contentResolver.openInputStream(stream)?.use { it.readBytes() }
        assertNotNull("the provider can serve the file", read)
        assertTrue("the bytes arrive intact", read!!.contentEquals(payload))

        file.delete()
    }

    @Test
    fun aPickerDestinationIsSharedUntouched() {
        val uri = Uri.parse("content://media/external/video/media/42")
        val intent = shareIntentFor(context, uri)
        @Suppress("DEPRECATION")
        val stream: Uri? = intent.getParcelableExtra(Intent.EXTRA_STREAM)
        assertEquals("a document the person picked is not rewritten", uri, stream)
    }
}
