package com.momosubtitle.feature.settings

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.MomoSettings
import com.momosubtitle.core.common.SettingsRepository
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.speech.WhisperJni
import com.momosubtitle.core.ui.Slate500
import com.momosubtitle.core.ui.Spacing
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settings: SettingsRepository,
    private val appContext: Context
) : ViewModel() {

    var state by mutableStateOf(MomoSettings(2, 30, "auto", "translate", "base-q5_1"))
        private set
    var modelBytes by mutableStateOf(0L)
        private set
    var systemInfo by mutableStateOf("")
        private set
    var cacheBytes by mutableStateOf(0L)
        private set
    var clearedMessage by mutableStateOf<String?>(null)
        private set

    init {
        systemInfo = runCatching { WhisperJni.systemInfo() }.getOrDefault("native lib unavailable")
        val repo = ModelRepository(appContext, settings)
        viewModelScope.launch {
            state = settings.current()
            modelBytes = repo.totalModelBytes()
        }
        cacheBytes = cacheSize()
    }

    fun setThreads(v: Int) = viewModelScope.launch {
        settings.setThreads(v)
        state = state.copy(transcribeThreads = v)
    }

    fun setChunkSeconds(v: Int) = viewModelScope.launch {
        settings.setChunkSeconds(v)
        state = state.copy(chunkSeconds = v)
    }

    fun setLanguage(v: String) = viewModelScope.launch {
        settings.setDefaultLanguage(v)
        state = state.copy(defaultLanguage = v)
    }

    fun setMode(v: String) = viewModelScope.launch {
        settings.setDefaultMode(v)
        state = state.copy(defaultMode = v)
    }

    fun setTheme(v: String) = viewModelScope.launch {
        settings.setThemeMode(v)
        state = state.copy(themeMode = v)
    }

    fun setExportQuality(v: String) = viewModelScope.launch {
        settings.setExportQuality(v)
        state = state.copy(exportQuality = v)
    }

    fun setCaptionStyle(v: String) = viewModelScope.launch {
        settings.setCaptionStyle(v)
        state = state.copy(captionStyle = v)
    }

    fun setCaptionLanguage(v: String) = viewModelScope.launch {
        settings.setCaptionLanguage(v)
        state = state.copy(captionLanguage = v)
    }

    /** Only the app's own cache: working files for renders, nothing the user made. */
    fun clearCache() = viewModelScope.launch {
        val before = cacheBytes
        appContext.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        cacheBytes = cacheSize()
        clearedMessage = "Freed ${TimeFormat.humanBytes(before - cacheBytes)}."
    }

    private fun cacheSize(): Long {
        fun size(f: java.io.File): Long =
            if (f.isDirectory) (f.listFiles()?.sumOf { size(it) } ?: 0L) else f.length()
        return size(appContext.cacheDir)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel { SettingsViewModel(Graph.settings, context.applicationContext) }
    val s = vm.state
    var showInternet by remember { mutableStateOf(false) }
    val version = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: ""
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.xl)
    ) {
        Spacer(Modifier.height(Spacing.md))
        Text(
            "Settings",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            "Everything runs on this phone. No account, no upload.",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = Slate500
        )

        SettingsGroup("Appearance") {
            Text("Theme", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf("system" to "System", "dark" to "Dark", "light" to "Light").forEach { (id, label) ->
                    FilterChip(
                        selected = s.themeMode == id,
                        onClick = { vm.setTheme(id) },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Dark is the theme Momo was drawn for. Light is there for people who keep their phone bright all day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsGroup("Performance") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("CPU threads", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    "${s.transcribeThreads}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Slider(
                value = s.transcribeThreads.toFloat(),
                onValueChange = { vm.setThreads(it.toInt()) },
                valueRange = 1f..8f,
                steps = 6
            )
            Text(
                "More threads finish sooner but heat the phone and drain the battery.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(Spacing.lg))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Piece length", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    "${s.chunkSeconds} s",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(30, 45, 60).forEach { secs ->
                    FilterChip(
                        selected = s.chunkSeconds == secs,
                        onClick = { vm.setChunkSeconds(secs) },
                        shape = MaterialTheme.shapes.small,
                        label = { Text("$secs s") }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Shorter pieces start producing captions sooner. The best balance differs per phone, so try each on one real file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsGroup("Defaults") {
            Text("Spoken language", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                listOf("auto" to "Auto", "ko" to "Korean", "zh" to "Mandarin", "th" to "Thai", "ja" to "Japanese", "en" to "English").forEach { (code, label) ->
                    FilterChip(
                        selected = s.defaultLanguage == code,
                        onClick = { vm.setLanguage(code) },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Text("Output mode", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                listOf("translate" to "English translation", "transcribe" to "Original transcript").forEach { (id, label) ->
                    FilterChip(
                        selected = s.defaultMode == id,
                        onClick = { vm.setMode(id) },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Text("Export quality", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                listOf(
                    "source" to "Same as source",
                    "high" to "High",
                    "balanced" to "Balanced",
                    "small" to "Small"
                ).forEach { (id, label) ->
                    FilterChip(
                        selected = s.exportQuality == id,
                        onClick = { vm.setExportQuality(id) },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "The export screen starts on this. You can change it for one file without changing this.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(Spacing.lg))
            Text("Caption language", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                // Only the languages the app can actually produce, so the setting
                // cannot promise a translation that has no model behind it.
                com.momosubtitle.core.translation.TranslationModels.captionLanguages().forEach { lang ->
                    FilterChip(
                        selected = s.captionLanguage == lang.code,
                        onClick = { vm.setCaptionLanguage(lang.code) },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(lang.label) }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "What the captions are written in. Import still lets you change it for one file, and that choice becomes the new default.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(Spacing.lg))
            Text("Caption style", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                listOf(
                    "clean" to "Clean",
                    "social" to "Social",
                    "boxed" to "Boxed"
                ).forEach { (id, label) ->
                    FilterChip(
                        selected = s.captionStyle == id,
                        onClick = { vm.setCaptionStyle(id) },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Clean is white text in a soft box. Social is bigger and uppercase with no box. Boxed is smaller text in a solid box for busy footage. The editor still lets every detail move.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsGroup("Storage") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Models on this phone", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(TimeFormat.humanBytes(vm.modelBytes), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Working files (extracted audio, pieces) live in app-private storage and go away with the project. You choose where exports go every time.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.lg))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Temporary files", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(TimeFormat.humanBytes(vm.cacheBytes), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(Spacing.sm))
            androidx.compose.material3.OutlinedButton(
                onClick = { vm.clearCache() },
                shape = MaterialTheme.shapes.small
            ) { Text("Clear temporary files") }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                vm.clearedMessage
                    ?: "Renders and extracted audio in progress live here. Clearing them never touches your videos, your projects or your exported files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsGroup("About") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Momo Subtitle", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(version, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "All speech recognition and translation run locally. No account, no API keys, no subscription. The internet is used only to download model weights.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsGroup("Privacy") {
            // The promise stays on screen: no account, no server, nothing uploaded.
            // The two paragraphs that explain the internet are behind one door,
            // because they are a detail, not the promise.
            Text(
                "Momo has no account and no server. Your videos, audio, captions and projects stay in this phone's storage and are never uploaded. There is no analytics, no crash reporting and no advertising.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Permissions Momo asks for: notifications, so an export or a transcription can show its progress while you are in another app. Files are read only when you pick one.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.sm))
            TextButton(
                onClick = { showInternet = !showInternet },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
            ) {
                Text(
                    if (showInternet) "How Momo uses the internet  −" else "How Momo uses the internet  +",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (showInternet) {
                Text(
                    "The internet is used for one thing: downloading the speech and translation models the first time you need them. Those downloads come from the model hosts, which see the request the same way any download does. After that Momo works offline.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    "If your phone has Google Play services, the first translation attempt uses Google ML Kit on the device. Nothing is sent to Google for it, but the ML Kit library is Google's software and covered by Google's ML Kit terms.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SettingsGroup("Licences") {
            Text(
                "Momo is built on other people's work, under these licences:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.sm))
            listOf(
                "whisper.cpp — MIT",
                "OpenAI Whisper model weights — MIT",
                "ONNX Runtime — MIT",
                "M2M100 (facebook/m2m100_418M) — MIT",
                "OPUS-MT (Helsinki-NLP) — Apache 2.0",
                "AndroidX Media3 — Apache 2.0",
                "Google ML Kit — Google's ML Kit terms"
            ).forEach { line ->
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "The full texts ship with the app in its open source repository, and the fonts inside the app are used under the SIL Open Font License.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(Spacing.huge))
        Spacer(Modifier.height(Spacing.xxl))
    }
}

/** A titled group of settings in its own card, under a mono label. */
@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(Spacing.xxl))
    Text(
        title,
        style = MaterialTheme.typography.labelMedium,
        color = Slate500,
        modifier = Modifier.padding(start = Spacing.xs, bottom = Spacing.sm)
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) { content() }
    }
}
