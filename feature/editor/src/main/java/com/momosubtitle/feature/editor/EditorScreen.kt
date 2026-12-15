package com.momosubtitle.feature.editor

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.momosubtitle.core.common.Graph
import com.momosubtitle.core.common.TimeFormat
import com.momosubtitle.core.database.SegmentEntity
import com.momosubtitle.core.render.CaptionRenderer
import com.momosubtitle.core.render.CaptionStyleStore
import com.momosubtitle.core.render.CaptionTypefaces
import com.momosubtitle.core.render.CaptionStyle
import com.momosubtitle.core.ui.CaptionAmber
import com.momosubtitle.core.ui.EmptyStateView
import com.momosubtitle.core.ui.IndigoPrimary
import com.momosubtitle.core.ui.MonoSmall
import com.momosubtitle.core.ui.Motion
import com.momosubtitle.core.ui.Slate500
import com.momosubtitle.core.ui.Spacing
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Subtitle Studio: the video plays with the caption drawn exactly the way the
 * export draws it, and the line being spoken is the one you edit — while it
 * plays. Tapping a line moves the video there; it does not open a dialog.
 *
 * Every change is written straight to the database, and the undo stack lives in
 * [EditHistory], so leaving the screen and coming back does not lose it.
 */
/**
 * The player's duration as state, and the player's own lifetime: on dispose the
 * listener is removed first and the player released second, in that order, from
 * one effect.
 *
 * Split out of [EditorScreen] so a JVM test can drive the listener lifetime
 * without a PlayerView. The crash this exists to prevent was a listener writing
 * Compose state into a composition that was being disposed, and reproducing that
 * needs a player that reports a state change when it is released - not a surface.
 * Releasing the player in onDispose is what fired the callback, and the listener
 * used to outlive the screen.
 */
@Composable
fun TrackPlayerDuration(player: Player): Long {
    var durationMs by remember { mutableStateOf(0L) }
    LaunchedEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val d = runCatching { player.duration }.getOrDefault(0L)
                if (d > 0) durationMs = d
            }
        }
        player.addListener(listener)
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            // Order matters, and it is the whole point of this being one effect
            // instead of two: the listener goes first, the player second.
            // Releasing a player that still has our listener fires it into a
            // composition that is being disposed, which is the teardown crash. With
            // the release in its own DisposableEffect it ran first and the listener
            // was still attached - measured, not assumed.
            player.removeListener(listener)
            player.release()
        }
    }
    return durationMs
}

@Composable
fun EditorScreen(runId: String, onBack: () -> Unit) {
    val db = Graph.database
    val segments by db.segmentDao().observeForRun(runId).collectAsState(initial = emptyList())
    val projects by db.projectDao().observeAll().collectAsState(initial = emptyList())
    val run by db.runDao().observe(runId).collectAsState(initial = null)
    val project = projects.firstOrNull { it.id == run?.projectId }
    val showSpoken = run?.withOriginal == true

    val ordered = remember(segments) { segments.sortedBy { it.startMs } }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var showExport by remember { mutableStateOf(false) }
    val exoPlayer = remember { ExoPlayer.Builder(context).build() }

    // The player's own duration, but only ever read where it is legal to read it.
    val playerDurationMs = TrackPlayerDuration(exoPlayer)

    // The preview takes the shape of the video it is showing. A 9:16 short in a
    // 16:9 box sits in the middle of the frame with black pillars either side,
    // which wastes most of the screen and tells a vertical-video user that the
    // app was not made for them. The caption overlay is drawn at the size of
    // this box, so tying the box to the video keeps the preview true: what the
    // overlay shows here is what the export burns into the file.
    // The shape comes from the file, not from a view. A player surface reports
    // the size of its container until it has something to show, and a layout
    // that trusts that number ends up with a box that is not the video's.
    var videoAspect by remember { mutableStateOf(0f) }
    LaunchedEffect(project?.mediaUri) {
        val mediaUri = project?.mediaUri ?: return@LaunchedEffect
        videoAspect = withContext(Dispatchers.IO) { mediaAspect(context, mediaUri) }
        android.util.Log.i("MomoPreview", "file mediaUri=$mediaUri aspect=$videoAspect")
    }
    val previewAspect = if (videoAspect > 0f) videoAspect else 16f / 9f
    val listState = rememberLazyListState()

    val styleStore = remember { CaptionStyleStore(context) }
    var style by remember { mutableStateOf(CaptionStyle.CLEAN) }
    var styleLoadedFor by remember { mutableStateOf<String?>(null) }
    var showStyle by remember { mutableStateOf(false) }
    val styleNow = rememberUpdatedState(style)

    // The style belongs to the project, so reopening the film finds it again.
    LaunchedEffect(project?.id) {
        val id = project?.id
        if (id != null && id != styleLoadedFor) {
            style = styleStore.load(id)
            styleLoadedFor = id
        }
    }
    fun applyStyle(next: CaptionStyle) {
        style = next
        styleStore.save(project?.id ?: styleLoadedFor, next)
    }

    val mediaUri = project?.mediaUri
    LaunchedEffect(mediaUri) {
        if (!mediaUri.isNullOrBlank()) {
            exoPlayer.setMediaItem(MediaItem.fromUri(mediaUri))
            exoPlayer.prepare()
        }
    }

    var positionMs by remember { mutableStateOf(0L) }
    var isPlaying by remember { mutableStateOf(false) }
    // Playback speed, so a line that goes by too fast can be caught and edited.
    var playbackSpeed by remember { mutableStateOf(1f) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = exoPlayer.currentPosition
            if (current != positionMs) positionMs = current
            if (isPlaying != exoPlayer.isPlaying) isPlaying = exoPlayer.isPlaying
            delay(100)
        }
    }

    val active = ordered.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs }

    // The line the editor is pointed at: the one under the playhead, unless the
    // field has focus — then it stays put so the playhead cannot move the text
    // out from under the fingers.
    var pinned by remember { mutableStateOf<SegmentEntity?>(null) }
    val target = pinned ?: active
    // A split needs the playhead strictly inside the line and at least two
    // words to share between the halves.
    // Merge is possible whenever the line has a line after it in playing order,
    // which is the same test the action itself makes.
    val canMerge = target?.let { line ->
        val index = ordered.indexOfFirst { it.id == line.id }
        index >= 0 && index < ordered.lastIndex
    } == true
    val canSplit = target?.let { line ->
        positionMs > line.startMs + SPLIT_GAP_MS &&
            positionMs < line.endMs - SPLIT_GAP_MS &&
            line.englishText.trim().count { it == ' ' } >= 1
    } == true
    var draft by remember { mutableStateOf("") }
    var sessionBefore by remember { mutableStateOf<SegmentEntity?>(null) }
    // The line the field is actually editing. The playhead moves under the field,
    // so [target] can become another line mid-sentence; without this the words
    // someone types land on whichever line the playhead drifted onto.
    var editingId by remember { mutableStateOf<Long?>(null) }
    var undoDepth by remember { mutableStateOf(EditHistory.depth(runId)) }

    // The field follows the line, and a line's words can change without its id
    // changing: a split keeps the first half's id while replacing its text, and
    // the field then went on showing the parent sentence. Typing into that field
    // would have rewritten both halves. So the effect keys on what the line
    // actually is, and it never overwrites words someone is in the middle of.
    var fieldFocused by remember { mutableStateOf(false) }
    LaunchedEffect(target?.id, target?.englishText, target?.startMs, target?.endMs) {
        if (!fieldFocused) draft = target?.englishText.orEmpty()
    }

    // Keep the line being edited in sight. Tapping a row, splitting it or
    // selecting it with the playhead can all leave it behind the card, and
    // editing something you cannot see while the row below it is fully visible
    // is its own kind of hidden control.
    LaunchedEffect(target?.id, target?.startMs) {
        val line = target ?: return@LaunchedEffect
        val index = ordered.indexOfFirst { it.id == line.id }
        if (index >= 0) listState.animateScrollToItem(index)
    }

    fun commitSession() {
        val before = sessionBefore ?: return
        if (draft == before.englishText) return
        EditHistory.pushText(runId, before.id, before.englishText)
        undoDepth = EditHistory.depth(runId)
    }

    fun addLineHere() {
        val start = positionMs
        val end = start + 2_000
        val nextSeq = (ordered.maxOfOrNull { it.seq } ?: -1) + 1
        val fresh = SegmentEntity(
            runId = runId,
            seq = nextSeq,
            startMs = start,
            endMs = end,
            englishText = "",
            originalText = null,
            sourceChunk = -1
        )
        scope.launch {
            db.segmentDao().insertAll(listOf(fresh))
            // Record the undo step as soon as the row exists, before the reorder
            // pass below: on a slow phone the reorder is the long part, and an
            // undo pressed in that window used to find nothing to undo.
            db.segmentDao().forRun(runId)
                .firstOrNull { it.startMs == start && it.endMs == end && it.englishText.isEmpty() }
                ?.let { EditHistory.pushInsert(runId, it) }
            undoDepth = EditHistory.depth(runId)
            // Keep the order the video plays in, not the order lines were added.
            // One transaction, so the list below sees one new state, not one per
            // line.
            db.segmentDao().renumber(runId)
        }
    }

    /**
     * Slide a line's times without touching its words.
     *
     * This is the edit people reach for most: the words are right, the line is
     * a beat late. Both edges move together, so the line keeps its length; the
     * shift stops at the start of the file and at the end of it rather than
     * pushing a line off the timeline. The step is a tenth of a second because
     * that is about the smallest difference a person can hear.
     */
    fun nudge(segment: SegmentEntity, deltaMs: Long) {
        val length = segment.endMs - segment.startMs
        // The project's own length, not the player's, which is only known once
        // the video is ready: a line nudged before that still stops at the end.
        val totalMs = ((project?.durationSec ?: 0.0) * 1000).toLong()
        val latestStart = if (totalMs > 0) (totalMs - length).coerceAtLeast(0L) else Long.MAX_VALUE
        val start = (segment.startMs + deltaMs).coerceIn(0L, latestStart)
        val end = start + length
        if (start == segment.startMs && end == segment.endMs) return
        EditHistory.pushTimes(runId, segment.id, segment.startMs, segment.endMs)
        undoDepth = EditHistory.depth(runId)
        // Keep the line pinned at its new times so a second tap nudges the same
        // line again instead of whatever the playhead has drifted onto.
        pinned = segment.copy(startMs = start, endMs = end)
        scope.launch {
            db.segmentDao().updateTimes(segment.id, start, end)
            db.segmentDao().renumber(runId)
        }
    }

    /**
     * Cut a line in two where the video is.
     *
     * This is the fix for the line that swallowed two sentences: the playhead is
     * the only place a person knows the break belongs, so the split happens
     * there and the words are shared out in the same proportion as the time.
     * Refused when the playhead is at either edge (nothing would be left on one
     * side) or when there is only one word to share.
     */
    fun splitAtPlayhead() {
        val segment = target ?: return
        val pos = positionMs
        val gap = SPLIT_GAP_MS
        if (pos <= segment.startMs + gap || pos >= segment.endMs - gap) return
        val words = segment.englishText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size < 2) return
        val span = (segment.endMs - segment.startMs).toDouble()

        // Where does each word boundary fall in time? The text is the only cue
        // there is - no word-level timings come out of the transcriber - so each
        // boundary is placed by how much of the line has been said by then,
        // measured in characters. Longer words take longer to say, and this way
        // the break lands between the two words nearest the playhead instead of
        // wherever a proportional slice happens to fall.
        val weights = words.map { it.length + 1 }
        val totalWeight = weights.sum().toDouble()
        var running = 0
        val boundaryTimes = ArrayList<Long>(words.size - 1)
        for (i in 0 until words.size - 1) {
            running += weights[i]
            boundaryTimes.add(segment.startMs + (span * (running / totalWeight)).toLong())
        }
        val usable = boundaryTimes.indices.filter {
            boundaryTimes[it] > segment.startMs + gap && boundaryTimes[it] < segment.endMs - gap
        }
        // A break after a comma or a full stop is where a person would have
        // written it, so a punctuation boundary near the playhead wins over a
        // boundary that is merely closest.
        val punctuated = usable.filter { i ->
            val last = words[i].lastOrNull()
            last != null && last in ".!?;:,—" && abs(boundaryTimes[i] - pos) <= PAUSE_WINDOW_MS
        }
        val chosen = (punctuated.ifEmpty { usable })
            .minByOrNull { abs(boundaryTimes[it] - pos) }

        // Fallback when the line has no boundary worth using: the proportional
        // cut, at the playhead itself.
        val take = chosen?.let { it + 1 }
            ?: (words.size * ((pos - segment.startMs) / span)).roundToInt().coerceIn(1, words.size - 1)
        val head = words.take(take).joinToString(" ")
        val tail = words.drop(take).joinToString(" ")
        val tailStart = chosen?.let { boundaryTimes[it] } ?: pos
        val tailEnd = segment.endMs
        pinned = null
        scope.launch {
            db.segmentDao().updateTimes(segment.id, segment.startMs, tailStart)
            db.segmentDao().updateEnglish(segment.id, head)
            db.segmentDao().insertAll(
                listOf(
                    SegmentEntity(
                        runId = runId,
                        seq = segment.seq + 1,
                        startMs = tailStart,
                        endMs = tailEnd,
                        englishText = tail,
                        originalText = null,
                        sourceChunk = segment.sourceChunk
                    )
                )
            )
            // The new row's id is only known after the insert, and undo needs it
            // to take that row away again, so it is looked up rather than guessed.
            db.segmentDao().forRun(runId)
                .firstOrNull { it.startMs == tailStart && it.endMs == tailEnd && it.englishText == tail }
                ?.let { EditHistory.pushSplit(runId, segment, it.id) }
            db.segmentDao().renumber(runId)
            undoDepth = EditHistory.depth(runId)
        }
    }

    /**
     * Join this line with the one after it.
     *
     * The cleanup after a split, and the fix for a line that was cut in two when
     * it should not have been: the merged line keeps this line's start and takes
     * the next line's end, so nothing moves on the timeline, and the words join
     * with a single space.
     */
    fun mergeWithNext() {
        val segment = target ?: return
        val index = ordered.indexOfFirst { it.id == segment.id }
        val next = ordered.getOrNull(index + 1) ?: return
        val mergedText = listOf(segment.englishText.trim(), next.englishText.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        EditHistory.pushMerge(runId, segment, next)
        undoDepth = EditHistory.depth(runId)
        pinned = segment.copy(endMs = next.endMs, englishText = mergedText)
        scope.launch {
            db.segmentDao().updateTimes(segment.id, segment.startMs, next.endMs)
            db.segmentDao().updateEnglish(segment.id, mergedText)
            db.segmentDao().deleteById(next.id)
            db.segmentDao().renumber(runId)
        }
    }

    fun deleteLine(segment: SegmentEntity) {
        EditHistory.pushDelete(runId, segment)
        undoDepth = EditHistory.depth(runId)
        pinned = null
        scope.launch { db.segmentDao().deleteById(segment.id) }
    }

    fun undo() {
        scope.launch {
            EditHistory.undo(runId, db.segmentDao())
            undoDepth = EditHistory.depth(runId)
            pinned = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Subtitle Studio",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    if (ordered.size == 1) "1 caption, edit it as it plays"
                    else "${ordered.size} captions, edit them as they play",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = Slate500
                )
            }
            TextButton(
                onClick = { showStyle = true },
                modifier = Modifier.testTag("style-open")
            ) {
                Text("Style", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(
                onClick = { showExport = true },
                enabled = ordered.isNotEmpty(),
                modifier = Modifier.testTag("export-open")
            ) {
                Text("Export", style = MaterialTheme.typography.labelLarge)
            }
            TextButton(
                onClick = { undo() },
                enabled = undoDepth > 0,
                modifier = Modifier.testTag("undo")
            ) {
                Text("Undo", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (project != null) {
            // The player and its transport, on their own. The editing card used
            // to live in here behind a scroll, which is how the nudge controls
            // and then the play button itself ended up below the fold: a finger
            // landed on whatever was drawn there and nothing happened. The card
            // is a fixed part of the screen now and this holds only the player,
            // so nothing needs scrolling and nothing can be clipped.
            Column(Modifier.fillMaxWidth()) {
            // ---- Player, with the caption drawn by the export's own renderer ----
            var boxWidth by remember { mutableStateOf(0) }
            var boxHeight by remember { mutableStateOf(0) }
            // Fit the video's rectangle inside the width available and half the
            // screen's height, so a tall short is not so tall that the caption
            // list below it disappears.
            val config = LocalConfiguration.current
            val widthLimit = config.screenWidthDp.dp - Spacing.xl * 2
            // Leave room for the transport row and a couple of caption lines: at
            // half the screen height a portrait preview pushed the play button
            // out of the frame entirely, and the preview is not the whole screen.
            // Enough for the preview, and no more: the card below it is fixed,
            // so a taller preview would push the transport row out of sight.
            val heightLimit = config.screenHeightDp.dp * 0.3f
            val previewWidth = if (widthLimit / previewAspect > heightLimit) {
                heightLimit * previewAspect
            } else {
                widthLimit
            }
            val previewHeight = previewWidth / previewAspect
            android.util.Log.i(
                "MomoPreview",
                "box width=$previewWidth height=$previewHeight aspect=$previewAspect " +
                    "widthLimit=$widthLimit heightLimit=$heightLimit"
            )
            Box(
                Modifier
                    .testTag("preview-box")
                    .width(previewWidth)
                    .height(previewHeight)
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .onSizeChanged {
                        boxWidth = it.width
                        boxHeight = it.height
                    }
                    // Drag the caption up or down on the frame itself. The offset
                    // is stored as a fraction of frame height, so a drag means the
                    // same thing on any video.
                    .pointerInput(boxHeight) {
                        var start = 0f
                        var travelled = 0f
                        detectDragGestures(
                            onDragStart = {
                                start = styleNow.value.offsetYFraction
                                travelled = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                travelled += amount.y
                                if (boxHeight > 1) {
                                    val next = (start + travelled / boxHeight)
                                        .coerceIn(-CaptionStyle.MAX_OFFSET, CaptionStyle.MAX_OFFSET)
                                    applyStyle(styleNow.value.copy(offsetYFraction = next, label = "Custom"))
                                }
                            }
                        )
                    }
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                val lines = active?.let { cue ->
                    val caption = cue.englishText.ifBlank { cue.originalText.orEmpty() }
                    if (showSpoken && cue.englishText.isNotBlank()) {
                        listOfNotNull(cue.originalText?.takeIf { it.isNotBlank() }, caption)
                    } else {
                        listOf(caption)
                    }
                }.orEmpty()

                val overlay = remember(lines, style, boxWidth, boxHeight) {
                    if (boxWidth > 1 && boxHeight > 1 && lines.any { it.isNotBlank() }) {
                        CaptionRenderer.render(
                            CaptionRenderer.displayText(lines, style),
                            style,
                            boxWidth,
                            boxHeight,
                            CaptionTypefaces.forStyle(context, style)
                        )
                    } else {
                        null
                    }
                }
                overlay?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize().testTag("caption-overlay")
                    )
                }
            }

            // ---- Transport ----
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(
                        onClick = {
                            // Pressing play closes an open line: losing focus is
                            // what commits the edit and records its undo step,
                            // and a user pressing play expects to be done typing.
                            focusManager.clearFocus()
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                        modifier = Modifier.testTag("play-pause")
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    // Read the player's duration off the main thread only. Asking
                    // ExoPlayer for it during a recomposition that landed on a
                    // background thread throws "Player is accessed on the wrong
                    // thread", which the studio smoothness test hit. The run row
                    // already carries the media length, so fall back to that.
                    val total = playerDurationMs
                    LinearProgressIndicator(
                        progress = {
                            if (total > 0) (positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
                        },
                        modifier = Modifier.fillMaxWidth().height(3.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row {
                        Text(
                            TimeFormat.clock(positionMs),
                            style = MonoSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("playhead")
                        )
                        Text(
                            "  /  " + TimeFormat.clock(total),
                            style = MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(Spacing.sm))
                PlaybackSpeedControl(
                    speed = playbackSpeed,
                    onSpeedChange = { chosen ->
                        playbackSpeed = chosen
                        exoPlayer.setPlaybackSpeed(chosen)
                    }
                )
                Spacer(Modifier.width(Spacing.sm))
                TextButton(onClick = { addLineHere() }, modifier = Modifier.testTag("add-line")) {
                    Text("Add line", style = MaterialTheme.typography.labelLarge)
                }
            }

            }

            // ---- The line being spoken, editable in place ----
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    1.dp,
                    if (pinned != null) IndigoPrimary.copy(alpha = 0.6f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xl)
            ) {
                Column(Modifier.padding(Spacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            target?.let {
                                "Editing ${TimeFormat.stamp(it.startMs)} → ${TimeFormat.stamp(it.endMs)}"
                            } ?: "Nothing under the playhead",
                            style = MonoSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (target != null) {
                            TextButton(onClick = { deleteLine(target) }) {
                                Text("Delete", color = CaptionAmber)
                            }
                        }
                    }
                    // A segmented stepper. Two loose words on the card read as
                    // a label showing the step size, not as something to press,
                    // while the chips just below clearly are pressable. This is
                    // the control people use on every line, so it gets a border,
                    // a fill and two halves that respond to a finger.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.padding(vertical = Spacing.sm)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StepperHalf(
                                label = "−0.1 s",
                                enabled = target != null,
                                tag = "nudge-earlier",
                                onClick = { target?.let { nudge(it, -100) } }
                            )
                            Box(
                                Modifier
                                    .width(1.dp)
                                    .height(28.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                            StepperHalf(
                                label = "+0.1 s",
                                enabled = target != null,
                                tag = "nudge-later",
                                onClick = { target?.let { nudge(it, 100) } }
                            )
                        }
                    }
                    TextButton(
                        onClick = { splitAtPlayhead() },
                        enabled = canSplit,
                        modifier = Modifier.testTag("split-line")
                    ) {
                        Text("Split here", style = MaterialTheme.typography.labelLarge)
                    }
                    TextButton(
                        onClick = { mergeWithNext() },
                        enabled = canMerge,
                        modifier = Modifier.testTag("merge-next")
                    ) {
                        Text("Merge", style = MaterialTheme.typography.labelLarge)
                    }
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            draft = it
                            (editingId ?: target?.id)?.let { id ->
                                scope.launch { db.segmentDao().updateEnglish(id, it) }
                            }
                        },
                        enabled = target != null,
                        placeholder = { Text("Type the line you hear") },
                        minLines = 2,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("active-caption-field")
                            .onFocusChanged { focus ->
                                fieldFocused = focus.isFocused
                                if (focus.isFocused) {
                                    // Snapshot the line the session is editing, always.
                                    // This used to happen only when no line was pinned
                                    // for nudging, so after a tap pinned a line the
                                    // words were saved with no undo step behind them:
                                    // the caption changed and undo had nothing to undo.
                                    if (sessionBefore == null) sessionBefore = target
                                    editingId = target?.id
                                    if (pinned == null) pinned = target
                                } else {
                                    commitSession()
                                    pinned = null
                                    sessionBefore = null
                                    editingId = null
                                }
                            },
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            focusedBorderColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CaptionStyle.PRESETS.forEach { preset ->
                            FilterChip(
                                selected = style.label == preset.label,
                                onClick = { applyStyle(preset) },
                                shape = MaterialTheme.shapes.small,
                                label = { Text(preset.label) }
                            )
                        }
                    }
                }
            }
        }

        if (ordered.isEmpty()) {
            EmptyStateView(
                icon = Icons.Filled.Edit,
                title = "No captions yet",
                subtitle = "Run the transcription first — every generated caption will appear here.",
                actionLabel = null,
                onAction = null
            )
            return@Column
        }

        // ---- Cue list: tapping moves the video there, nothing else ----
        LazyColumn(
            // weight, not fillMaxSize: the player and the editor card sit above
            // it, and a full-size list in a Column gets no room and composes
            // nothing.
            modifier = Modifier.fillMaxWidth().weight(1f),
            state = listState,
            contentPadding = PaddingValues(
                start = Spacing.xl,
                end = Spacing.xl,
                top = Spacing.sm,
                bottom = Spacing.huge
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            items(ordered, key = { it.id }) { segment ->
                val isActive = active?.id == segment.id
                val background by animateColorAsState(
                    targetValue = if (isActive) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    animationSpec = tween(Motion.normal),
                    label = "cue-background"
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = background,
                    border = BorderStroke(
                        1.dp,
                        if (isActive) IndigoPrimary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cue-row")
                        .clickable {
                            // Tapping a line points the editor at that line, not
                            // at whatever happens to be under the playhead a
                            // moment later. The seek moves the video; the pin
                            // keeps the field, the nudge buttons and Delete on
                            // the line the person actually touched.
                            //
                            // A tap also ends any typing session first. The field
                            // used to go on showing the previous line's words while
                            // the target moved to the tapped line, so the next
                            // keystroke rewrote a line whose text was not on screen.
                            // Committing here puts those words on the line they
                            // belong to, and clearing focus lets the field follow
                            // the tap.
                            if (sessionBefore != null) commitSession()
                            sessionBefore = null
                            editingId = null
                            fieldFocused = false
                            pinned = segment
                            exoPlayer.seekTo(segment.startMs)
                            focusManager.clearFocus()
                        }
                ) {
                    Row(Modifier.fillMaxWidth().padding(Spacing.md)) {
                        Column(Modifier.width(64.dp)) {
                            Text(
                                TimeFormat.tenths(segment.startMs),
                                style = MonoSmall,
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                TimeFormat.tenths(segment.endMs),
                                style = MonoSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                            )
                        }
                        Spacer(Modifier.width(Spacing.sm))
                        Column(Modifier.weight(1f)) {
                            // An empty cue is a real thing to have on screen: a line
                            // was added and not typed into yet. Saying so is better
                            // than a row of timecodes that looks like lost text.
                            val line = segment.englishText.ifBlank { segment.originalText.orEmpty() }
                            val empty = line.isBlank()
                            Text(
                                if (empty) "Empty line" else line,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (empty) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            val spoken = segment.originalText
                            if (showSpoken && segment.englishText.isNotBlank() &&
                                !spoken.isNullOrBlank() && spoken != segment.englishText
                            ) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    spoken,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Keep the line being spoken in view while it plays.
    LaunchedEffect(active?.id) {
        val index = ordered.indexOfFirst { it.id == active?.id }
        if (index >= 0) runCatching { listState.animateScrollToItem(index) }
    }


    if (showStyle) {
        EditorStyleSheet(
            style = style,
            onChange = { applyStyle(it) },
            onDismiss = { showStyle = false }
        )
    }

    if (showExport) {
        EditorExportSheet(
            mediaUri = project?.mediaUri ?: "",
            style = style,
            projectName = project?.name ?: "captions",
            cues = ordered.map { segment ->
                com.momosubtitle.core.subtitles.Cue(
                    startMs = segment.startMs,
                    endMs = segment.endMs,
                    lines = listOf(segment.englishText).filter { it.isNotBlank() },
                    originalText = segment.originalText
                )
            },
            onDismiss = { showExport = false }
        )
    }
}

/**
 * The video's own shape, read out of the file: width and height of the track,
 * with the rotation applied, so a portrait clip that is stored landscape still
 * reports the shape a person sees. Returns 0 when the file cannot be read.
 */
internal fun mediaAspect(context: Context, uriString: String): Float {
    val retriever = MediaMetadataRetriever()
    return try {
        val uri = Uri.parse(uriString)
        if (uri.scheme == null || uri.scheme == "file") {
            retriever.setDataSource(uri.path ?: uriString)
        } else {
            retriever.setDataSource(context, uri)
        }
        val w = retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            ?.toIntOrNull() ?: 0
        val h = retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            ?.toIntOrNull() ?: 0
        val rotation = retriever
            .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            ?.toIntOrNull() ?: 0
        val (width, height) = if (rotation % 180 == 90) h to w else w to h
        if (width > 0 && height > 0) width.toFloat() / height else 0f
    } catch (e: Exception) {
        0f
    } finally {
        runCatching { retriever.release() }
    }
}

/** One half of the nudge stepper: pressable, with a pressed state of its own. */
@Composable
private fun StepperHalf(label: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            }
        )
    }
}

/** How far from either edge of a line a split is still worth making. */
private const val SPLIT_GAP_MS = 150L

/** How near the playhead a punctuation break has to be to win. */
private const val PAUSE_WINDOW_MS = 600L
