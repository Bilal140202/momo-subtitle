package com.momosubtitle.feature.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * Handing the finished video to another app.
 *
 * The burn writes into the app's own storage, which no other app can read, so
 * the file is offered through the app's FileProvider and the receiving app is
 * granted read access to that one URI. A destination the person picked in the
 * system picker is already shareable and passes through untouched.
 */
fun shareIntentFor(context: Context, uri: Uri, mime: String = "video/mp4"): Intent {
    val sendable = if (uri.scheme == "file") {
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.files",
            File(uri.path.orEmpty())
        )
    } else {
        uri
    }
    return Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, sendable)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/** The system share sheet, for a file this screen has just written. */
fun shareExport(context: Context, uri: Uri, mime: String = "video/mp4") {
    val chooser = Intent.createChooser(
        shareIntentFor(context, uri, mime),
        "Share the subtitled video"
    )
    runCatching { context.startActivity(chooser) }
}
