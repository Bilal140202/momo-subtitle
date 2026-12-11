package com.momosubtitle.feature.imports

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.storage.SafUtils
import com.momosubtitle.core.translation.TranslationMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val LANGUAGES = listOf(
    "auto" to "Auto detect",
    "ko" to "Korean",
    "zh" to "Mandarin",
    "th" to "Thai",
    "ja" to "Japanese",
    "en" to "English"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImportScreen(
    onStarted: (String) -> Unit,
    onBack: () -> Unit,
    incomingUri: String? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by Graph.settings.settings.collectAsState(initial = null)

    var mediaUri by remember { mutableStateOf<Uri?>(null) }
    var mediaName by remember { mutableStateOf<String?>(null) }
    var mediaSize by remember { mutableStateOf(-1L) }
    var mode by remember { mutableStateOf("translate") }
    var language by remember { mutableStateOf("auto") }
    var chunkSeconds by remember { mutableStateOf(30) }
    var modelId by remember(settings?.activeModelId) {
        mutableStateOf(settings?.activeModelId ?: "base-q5_1")
    }
    var error by remember { mutableStateOf<String?>(null) }
    var starting by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    var autoStart by remember { mutableStateOf(false) }

    val modelRepo = remember { ModelRepository(context, Graph.settings) }
    var installed by remember { mutableStateOf(modelRepo.installedModels()) }

    LaunchedEffect(Unit) { mode = settings?.defaultMode ?: "translate" }

    // The model download runs in a foreground service, so the file can appear
    // while this screen is open. Re-read the disk instead of trusting one snapshot.
    LaunchedEffect(Unit) {
        while (true) {
            val now = modelRepo.installedModels()
            if (now.map { it.id } != installed.map { it.id }) installed = now
            delay(2_000)
        }
    }

    fun startRun() {
        val uri = mediaUri ?: return
        starting = true
        error = null
        scope.launch {
            try {
                val runId = Graph.jobController.createAndStartRun(
                    ImportRequest(
                        mediaUri = uri.toString(),
                        displayName = mediaName ?: "media",
                        modelId = modelId,
                        mode = mode,
                        language = language,
                        chunkSeconds = chunkSeconds
                    )
                )
                // Hand the run to the foreground service so it keeps
                // running (with notification progress) in background.
                Graph.transcription.start(context, runId)
                starting = false
                onStarted(runId)
            } catch (t: Throwable) {
                starting = false
                error = t.message ?: "Failed to start"
            }
        }
    }

    // A file shared into the app from Gallery or another app: copy it into our
    // own storage first (a share grant is transient), then start by itself.
    LaunchedEffect(incomingUri) {
        val incoming = incomingUri ?: return@LaunchedEffect
        preparing = true
        val source = Uri.parse(incoming)
        val displayName = SafUtils.queryMeta(context, source)?.first
            ?: source.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "shared media"
        val target = withContext(Dispatchers.IO) {
            val file = Graph.paths.importedMedia(displayName)
            runCatching {
                context.contentResolver.openInputStream(source)?.use { input ->
                    file.outputStream().use { out -> input.copyTo(out) }
                } ?: error("Could not read the shared file")
            }.fold(
                onSuccess = { file },
                onFailure = { failure ->
                    error = failure.message ?: "Could not read the shared file"
                    null
                }
            )
        }
        if (target != null) {
            mediaUri = Uri.fromFile(target)
            mediaName = displayName
            mediaSize = target.length()
            autoStart = true
        }
        preparing = false
    }

    LaunchedEffect(autoStart, installed, mediaUri) {
        if (autoStart && installed.isNotEmpty() && mediaUri != null && !starting) {
            autoStart = false
            startRun()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            SafUtils.takePersistableRead(context, uri)
            val meta = SafUtils.queryMeta(context, uri)
            mediaUri = uri
            mediaName = meta?.first
            mediaSize = meta?.second ?: -1
        }
    }

    // Notification permission (API 33+): the run shows progress in the
    // notification bar while backgrounded; the FGS runs either way.
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Import media", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(12.dp))

        Surface(
            onClick = { picker.launch(arrayOf("audio/*", "video/*")) },
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Choose audio or video",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Long interviews work best — processing is chunked and resumable",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (mediaUri != null) {
            Card {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                RoundedCornerShape(12.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            mediaName ?: "media",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1
                        )
                        Text(
                            TimeFormat.humanBytes(mediaSize),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        SectionHeader("Output mode")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TranslationMode.entries.forEach { tm ->
                FilterChip(
                    selected = mode == tm.id,
                    enabled = tm.available,
                    onClick = { mode = tm.id },
                    label = { Text(if (tm.available) tm.label else "${tm.label} — later") }
                )
            }
        }
        Text(
            TranslationMode.byId(mode).note,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SectionHeader("Spoken language")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LANGUAGES.forEach { (code, label) ->
                FilterChip(
                    selected = language == code,
                    onClick = { language = code },
                    label = { Text(label) }
                )
            }
        }
        Text(
            "Mixed-language interviews should stay on Auto detect — language is re-detected per chunk.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SectionHeader("Chunk length")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(30, 45, 60).forEach { secs ->
                FilterChip(
                    selected = chunkSeconds == secs,
                    onClick = { chunkSeconds = secs },
                    label = { Text("$secs s") }
                )
            }
        }

        SectionHeader("Model")
        if (installed.isEmpty()) {
            Text(
                "No model installed yet — open the Models tab and download the Base multilingual Q5_1.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                installed.forEach { spec ->
                    FilterChip(
                        selected = modelId == spec.id,
                        onClick = { modelId = spec.id },
                        label = { Text(spec.displayName) }
                    )
                }
            }
        }

        error?.let {
            Spacer(Modifier.height(12.dp))
            Card {
                Text(
                    it,
                    Modifier.fillMaxWidth().padding(16.dp),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        if (installed.isEmpty() && mediaUri != null) {
            Button(
                enabled = !preparing,
                onClick = {
                    autoStart = true
                    Graph.modelDownload.start(context, "base-q5_1")
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Download the 57 MB model and start")
            }
            Text(
                "One tap. The model is downloaded once; everything after it runs offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
        }
        Button(
            enabled = mediaUri != null && installed.isNotEmpty() && !starting,
            onClick = { startRun() },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                when {
                    preparing -> "Preparing the file…"
                    starting -> "Starting…"
                    else -> "Start transcription"
                }
            )
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun SectionHeader(text: String) {
    Spacer(Modifier.height(20.dp))
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(8.dp))
}
