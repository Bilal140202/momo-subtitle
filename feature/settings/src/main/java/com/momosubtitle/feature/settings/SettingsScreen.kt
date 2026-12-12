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
    appContext: Context
) : ViewModel() {

    var state by mutableStateOf(MomoSettings(2, 30, "auto", "translate", "base-q5_1"))
        private set
    var modelBytes by mutableStateOf(0L)
        private set
    var systemInfo by mutableStateOf("")
        private set

    init {
        systemInfo = runCatching { WhisperJni.systemInfo() }.getOrDefault("native lib unavailable")
        val repo = ModelRepository(appContext, settings)
        viewModelScope.launch {
            state = settings.current()
            modelBytes = repo.totalModelBytes()
        }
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val vm: SettingsViewModel = viewModel { SettingsViewModel(Graph.settings, context.applicationContext) }
    val s = vm.state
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
                Text("Chunk length", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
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
                "Shorter chunks start producing captions sooner. The best balance differs per phone, so try each on one real file.",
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
        }

        SettingsGroup("Storage") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Models on this phone", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(TimeFormat.humanBytes(vm.modelBytes), style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Working files (extracted audio, chunks) live in app-private storage and go away with the project. You choose where exports go every time.",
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
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "Engine: whisper.cpp (MIT). Models: Whisper weights (MIT). See LICENSE for third-party notices.",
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
