package com.momosubtitle.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private data class UpdateInfo(val versionName: String, val apkUrl: String, val notes: String)

/**
 * Self-hosted update prompt for sideload distribution.
 *
 * Once a day on launch, GET https://momoverse.cv/apps/momo-subtitle/latest.json
 * ({"versionCode", "versionName", "apkUrl", "notes"}). If the manifest's
 * versionCode is newer than the installed one, show a dismissible dialog
 * whose Download button opens the APK URL. Any failure (offline, 404,
 * malformed JSON) is silent. The manifest must be updated on every release.
 */
@Composable
fun UpdatePrompt() {
    val context = LocalContext.current
    var update by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        checkForUpdate(context.applicationContext) { update = it }
    }
    val info = update ?: return
    AlertDialog(
        onDismissRequest = { update = null },
        title = { Text("Update available") },
        text = {
            Text(
                buildString {
                    append("Version ")
                    append(info.versionName)
                    append(" is available.")
                    if (info.notes.isNotBlank()) {
                        append("\n\n")
                        append(info.notes)
                    }
                }
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    update = null
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.apkUrl)))
                    }
                }
            ) { Text("Download") }
        },
        dismissButton = {
            TextButton(onClick = { update = null }) { Text("Later") }
        },
    )
}

private fun checkForUpdate(context: Context, onUpdate: (UpdateInfo) -> Unit) {
    val prefs = context.getSharedPreferences("update_check", Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    if (now - prefs.getLong("last_check_ms", 0L) < 24L * 60 * 60 * 1000) return
    prefs.edit().putLong("last_check_ms", now).apply()
    Thread {
        val info = runCatching {
            val conn = URL("https://momoverse.cv/apps/momo-subtitle/latest.json")
                .openConnection() as HttpURLConnection
            conn.connectTimeout = 5_000
            conn.readTimeout = 5_000
            conn.setRequestProperty("Accept", "application/json")
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val apkUrl = json.optString("apkUrl")
                if (json.optLong("versionCode", 0L) <= installedVersionCode(context)) {
                    return@runCatching null
                }
                if (!apkUrl.startsWith("https://momoverse.cv/")) return@runCatching null
                UpdateInfo(json.optString("versionName"), apkUrl, json.optString("notes"))
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
        if (info != null) Handler(Looper.getMainLooper()).post { onUpdate(info) }
    }.start()
}

private fun installedVersionCode(context: Context): Long {
    val info = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)
    }.getOrNull() ?: return Long.MAX_VALUE
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        info.longVersionCode
    } else {
        @Suppress("DEPRECATION")
        info.versionCode.toLong()
    }
}
