package com.momosubtitle.feature.imports

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.common.job.ImportRequest
import com.momosubtitle.core.models.ModelRepository
import com.momosubtitle.core.storage.SafUtils
import com.momosubtitle.core.ui.Slate500
import com.momosubtitle.core.ui.Spacing
import com.momosubtitle.core.translation.CaptionLanguages
import com.momosubtitle.core.translation.Translation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    var target by remember { mutableStateOf("en") }
    var language by remember { mutableStateOf("auto") }
    var withOriginal by remember { mutableStateOf(false) }
    var chunkSeconds by remember { mutableStateOf(30) }
    var modelId by remember(settings?.activeModelId) {
        mutableStateOf(settings?.activeModelId ?: "base-q5_1")
    }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var starting by remember { mutableStateOf(false) }
    var preparing by remember { mutableStateOf(false) }
    var autoStart by remember { mutableStateOf(false) }

    val modelRepo = remember { ModelRepository(context, Graph.settings) }
    var installed by remember { mutableStateOf(modelRepo.installedModels()) }

    // The caption language is a setting now. An older build stored a mode rather
    // than a language, so "transcribe" still means "keep the spoken language".
    LaunchedEffect(Unit) {
        val saved = when {
            settings?.defaultMode == "transcribe" -> CaptionLanguages.NONE
            !settings?.captionLanguage.isNullOrBlank() -> settings!!.captionLanguage
            else -> "en"
        }
        // The caption language is a saved setting, so it can come back on a phone
        // that cannot produce it: a different phone, or this one after Play
        // services went away, or a language whose offline model was never
        // published. Say so at the top and fall back to keeping the spoken line,
        // instead of transcribing for twenty minutes and finding out at the end.
        val reason = Translation.unsupportedReason(context, null, saved)
        if (reason != null) {
            target = CaptionLanguages.NONE
            notice = "${CaptionLanguages.label(saved)} captions are not available on this phone. $reason"
        } else {
            target = saved
        }
    }

    // The model download runs in a foreground service, so the file can appear
    // while this screen is open. Re-read the disk instead of trusting one snapshot.
    LaunchedEffect(Unit) {
        while (true) {
            val now = modelRepo.installedModels()
            if (now.map { it.id } != installed.map { it.id }) installed = now
            delay(2_000)
        }
    }

    // Notification permission (API 33+): the run shows progress in the
    // notification bar while backgrounded; the FGS runs either way. Asked when a
    // run actually starts, not when the screen opens — a permission dialog over
    // a screen nobody has touched yet is both rude and a reason to say no. It
    // also used to pop on API 33+ before the screen had drawn, which paused the
    // activity and left the screen blank until the dialog was answered.
    val notifPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    fun startRun() {
        val uri = mediaUri ?: return
        askForNotifications()
        starting = true
        error = null
        scope.launch {
            try {
                // What was picked here is what the next import starts on.
                Graph.settings.setCaptionLanguage(target)
                Graph.settings.setDefaultMode(
                    if (CaptionLanguages.needsTranslation(target)) "translate" else "transcribe"
                )
                val runId = Graph.jobController.createAndStartRun(
                    ImportRequest(
                        mediaUri = uri.toString(),
                        displayName = mediaName ?: "media",
                        modelId = modelId,
                        mode = if (CaptionLanguages.needsTranslation(target)) "translate" else "transcribe",
                        language = language,
                        chunkSeconds = chunkSeconds,
                        targetLanguage = target,
                        withOriginal = withOriginal && CaptionLanguages.needsTranslation(target)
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
        val copied = withContext(Dispatchers.IO) {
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
        if (copied != null) {
            mediaUri = Uri.fromFile(copied)
            mediaName = displayName
            mediaSize = copied.length()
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

    // A person who already has subtitles should not have to transcribe them
    // again. The file brings its timings with it, so the run is written as
    // finished and the Studio opens on their own cues.
    var importingSubtitles by remember { mutableStateOf(false) }
    val subtitlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val media = mediaUri ?: return@rememberLauncherForActivityResult
        importingSubtitles = true
        error = null
        scope.launch {
            val cues = SubtitleImport.readCues(context, uri).getOrElse { failure ->
                importingSubtitles = false
                // Say what is wrong with the file rather than importing nothing
                // and leaving the screen looking as if the tap missed.
                error = failure.message ?: "Could not read that subtitle file"
                return@launch
            }
            runCatching {
                SubtitleImport.import(
                    projectName = mediaName ?: "Subtitles",
                    mediaUri = media.toString(),
                    mediaName = mediaName ?: "media",
                    cues = cues
                )
            }.fold(
                onSuccess = { result ->
                    importingSubtitles = false
                    onStarted(result.runId)
                },
                onFailure = { failure ->
                    importingSubtitles = false
                    error = failure.message ?: "Could not import those subtitles"
                }
            )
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

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.xl)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column {
                Text(
                    "Import media",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Pick a file, choose how it comes out",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = Slate500
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))

        if (mediaUri == null) {
            val dash = MaterialTheme.colorScheme.outline
            Surface(
                onClick = { picker.launch(arrayOf("audio/*", "video/*")) },
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        drawRoundRect(
                            color = dash,
                            cornerRadius = CornerRadius(16.dp.toPx()),
                            style = Stroke(
                                width = 1.5.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f))
                            )
                        )
                    }
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 44.dp, horizontal = Spacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(64.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(Modifier.height(Spacing.lg))
                    Text("Choose audio or video", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Spacing.xs))
                    Text(
                        "Long interviews work best. Processing happens in pieces, so a run can resume.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .background(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                RoundedCornerShape(14.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(Spacing.md))
                    Column(Modifier.weight(1f)) {
                        Text(
                            mediaName ?: "media",
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            TimeFormat.humanBytes(mediaSize) + "  \u00b7  ready",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = Slate500
                        )
                    }
                    TextButton(onClick = { picker.launch(arrayOf("audio/*", "video/*")) }) {
                        Text("Change", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        if (mediaUri != null) {
            OptionGroup("Already have subtitles?") {
                Column {
                    Text(
                        "Bring a .srt file for this video and skip transcription. " +
                            "Its timings come with it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    OutlinedButton(
                        onClick = { subtitlePicker.launch(arrayOf("text/*", "application/x-subrip", "application/octet-stream")) },
                        enabled = !importingSubtitles && !starting,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("import-subtitles")
                    ) {
                        Text(
                            if (importingSubtitles) "Reading the file…" else "Use my own subtitles",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // What the picker may offer: the languages this phone's engine can produce,
        // narrowed to the ones it can produce from the language being spoken. A
        // phone without Play services runs the offline translator and still has no
        // model for every pair, so the engine list alone is not enough.
        val spokenSource = if (language == CaptionLanguages.AUTO) null else language
        val offeredTargets = remember(spokenSource, settings) {
            Translation.supportedTargets(context).filter {
                Translation.unsupportedReason(context, spokenSource, it.code) == null
            }
        }

        // Say what the language costs before it starts. Google's translator
        // brings its own models; the offline one downloads this direction once,
        // and a silent download on someone's data plan is how an app gets
        // uninstalled.
        val downloadBytes = remember(target, settings) {
            runCatching { Translation.downloadBytesFor(context, target) }.getOrDefault(0L)
        }
        if (downloadBytes > 0) {
            Text(
                "${CaptionLanguages.label(target)} captions need a one-time download of " +
                    "${TimeFormat.humanBytes(downloadBytes)} on this phone, because it has no " +
                    "Google Play services to translate with. On a slow connection that is a " +
                    "minute or two before the first captions appear.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = Spacing.xl, vertical = Spacing.xs)
                    .testTag("download-size-note")
            )
        }

        notice?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(horizontal = Spacing.xl, vertical = Spacing.xs)
                    .testTag("caption-language-unavailable")
            )
        }

        OptionGroup("Caption language") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                offeredTargets.forEach { lang ->
                    FilterChip(
                        selected = target == lang.code,
                        onClick = { target = lang.code; notice = null },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(lang.label) }
                    )
                }
            }
            GroupNote(
                when {
                    !CaptionLanguages.needsTranslation(target) ->
                        "Captions stay in the language being spoken. Nothing is translated."
                    else -> Translation.unsupportedReason(context, spokenSource, target)
                        ?: ("Every caption is written in this language. The first use of a language " +
                            "downloads its on-device model, about 30 MB.")
                }
            )
        }

        OptionGroup("Spoken language") {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                CaptionLanguages.spoken.forEach { lang ->
                    FilterChip(
                        selected = language == lang.code,
                        onClick = { language = lang.code },
                        shape = MaterialTheme.shapes.small,
                        label = { Text(lang.label) }
                    )
                }
            }
            GroupNote(
                if (language == "hinglish") {
                    "Hinglish runs on the accuracy model, because the default one writes Hindi in the wrong " +
                        "script. Captions are transliterated to Roman script, with English words left alone."
                } else {
                    "Mixed-language interviews should stay on Auto detect: the language is re-detected for each " +
                        "piece, and the accuracy model takes over when it detects Hindi."
                }
            )
        }

        if (CaptionLanguages.needsTranslation(target)) {
            OptionGroup("Spoken line above the caption") {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Also show what was said",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Every caption carries the spoken line above the translation, on screen, " +
                                "in exports and in the burned-in video.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(Spacing.md))
                    Switch(
                        checked = withOriginal,
                        onCheckedChange = { withOriginal = it }
                    )
                }
                GroupNote("No extra processing: the transcript is made anyway. Off by default.")
            }
        }

        OptionGroup("Piece length") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                listOf(30, 45, 60).forEach { secs ->
                    FilterChip(
                        selected = chunkSeconds == secs,
                        onClick = { chunkSeconds = secs },
                        shape = MaterialTheme.shapes.small,
                        label = { Text("$secs s") }
                    )
                }
            }
            GroupNote("Shorter pieces finish sooner but repeat more words at the seams.")
        }

        OptionGroup("Model") {
            if (installed.isEmpty()) {
                Text(
                    "No model installed yet. Open the Models tab and download Base multilingual Q5_1.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    installed.forEach { spec ->
                        FilterChip(
                            selected = modelId == spec.id,
                            onClick = { modelId = spec.id },
                            shape = MaterialTheme.shapes.small,
                            label = { Text(spec.displayName) }
                        )
                    }
                }
            }
        }

        error?.let {
            Spacer(Modifier.height(Spacing.xl))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    it,
                    Modifier.padding(Spacing.lg),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Spacer(Modifier.height(Spacing.huge))

        if (installed.isEmpty() && mediaUri != null) {
            Button(
                enabled = !preparing,
                onClick = {
                    autoStart = true
                    Graph.modelDownload.start(context, "base-q5_1")
                },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Download the 57 MB model and start", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(Spacing.sm))
            Text(
                "One tap. The model is downloaded once; everything after it runs offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.md))
        }

        Button(
            enabled = mediaUri != null && installed.isNotEmpty() && !starting,
            onClick = { startRun() },
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Text(
                when {
                    preparing -> "Preparing the file"
                    starting -> "Starting"
                    else -> "Start transcription"
                },
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.height(Spacing.huge))
        Spacer(Modifier.height(Spacing.xxl))
    }
}

/** A titled group of options in its own card, so the screen reads as a form. */
@Composable
private fun OptionGroup(label: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(Spacing.xxl))
    Text(
        label,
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
        Column(Modifier.padding(12.dp)) { content() }
    }
}

@Composable
private fun GroupNote(text: String) {
    Spacer(Modifier.height(Spacing.md))
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
