package app.stikai.audio

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stikai.R
import app.stikai.sticker.CropMode
import app.stikai.sticker.Framing
import kotlinx.coroutines.launch

/** Wiring: engine, maker state, shared sticker actions and system pickers -> [AudioMakerContent]. */
@Composable
fun AudioMakerScreen(
    engine: StickerEngine,
    maker: AudioMakerState,
    actions: SoundActions,
    snackbar: SnackbarHostState,
    names: app.stikai.settings.StickerNames,
    onEditNames: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val engineState by engine.state.collectAsStateWithLifecycle()
    val recent by engine.recentChats.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var sendSheet by remember { mutableStateOf(false) }
    var linkBusy by remember { mutableStateOf(false) }
    var linkError by remember { mutableStateOf<String?>(null) }
    // The keep-alive notification during linking needs this permission on Android 13+ (linking works without it).
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    val pickVisual = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) maker.setVisual(uri)
    }
    // GIF and audio come from the document picker; the result goes to the picture or the sound by its type.
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val mime = app.stikai.sticker.MimeSniffer.mime(context, uri)
        if (mime.startsWith("audio/") || mime == "application/ogg") maker.setAudio(uri) else maker.setVisual(uri)
    }
    val result = maker.result

    AudioMakerContent(
        ui = maker.ui(),
        engineState = engineState,
        progress = maker.progress,
        link = LinkUi(busy = linkBusy, error = linkError),
        quickChats = (listOf(SelfChat) + recent.filter { it.id != SelfChat.id }).take(3),
        sending = result != null && actions.sendingId == result.id,
        snackbar = snackbar,
        names = names,
        onEditNames = onEditNames,
        onBack = onBack,
        onPair = { phone ->
            if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            scope.launch {
                linkBusy = true; linkError = null
                try { engine.pair(phone) } catch (e: Exception) { linkError = e.message ?: e.toString() }
                linkBusy = false
            }
        },
        onCancelPairing = { scope.launch { engine.cancelPairing() } },
        onLogout = { scope.launch { engine.logout() } },
        onTab = maker::selectTab,
        onPickVisual = {
            when (maker.tab) {
                VisualKind.Video -> pickVisual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                VisualKind.Image -> pickVisual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                VisualKind.Gif -> pickFile.launch("image/gif")
            }
        },
        onPickAudio = { pickFile.launch("audio/*") },
        onRemoveAudio = { maker.setAudio(null) },
        onRangeChange = maker::changeRange,
        onFraming = maker::changeFraming,
        onCreate = maker::create,
        onQuickSend = { c -> result?.let { actions.send(it, c) } },
        onMoreChats = { sendSheet = true },
        onExport = { result?.let { actions.export(it) } },
        onMakeAnother = maker::reset,
        modifier = modifier,
    )

    if (sendSheet && result != null) {
        SendSheet(engine, onPick = { c -> sendSheet = false; actions.send(result, c) }, onDismiss = { sendSheet = false })
    }
}

/** Stateless, previewable content. Flow: tab → choose → (sound) → square preview + trim → create → hear → send. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AudioMakerContent(
    ui: AudioMakerUi,
    engineState: EngineState,
    progress: String?,
    link: LinkUi,
    quickChats: List<WaChat>,
    sending: Boolean,
    snackbar: SnackbarHostState,
    names: app.stikai.settings.StickerNames,
    onEditNames: () -> Unit,
    onBack: () -> Unit,
    onPair: (String) -> Unit,
    onCancelPairing: () -> Unit,
    onLogout: () -> Unit,
    onTab: (VisualKind) -> Unit,
    onPickVisual: () -> Unit,
    onPickAudio: () -> Unit,
    onRemoveAudio: () -> Unit,
    onRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onFraming: (Framing) -> Unit,
    onCreate: () -> Unit,
    onQuickSend: (WaChat) -> Unit,
    onMoreChats: () -> Unit,
    onExport: () -> Unit,
    onMakeAnother: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val linked = engineState is EngineState.Linked
    var playing by remember(ui.visual, ui.audio) { mutableStateOf(false) }
    var moreOptions by remember { mutableStateOf(false) }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.audio_maker_title)) },
                navigationIcon = { TextButton(onClick = onBack) { Text(stringResource(R.string.action_back)) } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // The link card shows when there is a sticker to send, not before the user made anything.
            if (!linked && ui.result != null) LinkCard(engineState, link, onPair, onCancelPairing)

            ui.result?.let { r ->
                // ---- Done: the sticker is saved in the library.
                ResultCard(r, quickChats, linked, sending, onQuickSend, onMoreChats, onExport, onMakeAnother)
                return@Column
            }

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                VisualKind.entries.forEachIndexed { i, k ->
                    SegmentedButton(
                        selected = ui.tab == k, onClick = { onTab(k) },
                        shape = SegmentedButtonDefaults.itemShape(i, VisualKind.entries.size),
                    ) { Text(stringResource(k.labelRes)) }
                }
            }

            Step(1, stringResource(ui.tab.chooseStepRes))
            FileCard(
                title = ui.visual?.name,
                subtitle = ui.visual?.let {
                    when {
                        it.durationMs > 0 -> fmt(it.durationMs.toFloat())
                        ui.tab == VisualKind.Video -> stringResource(R.string.audio_maker_video_unreadable)
                        else -> stringResource(R.string.audio_maker_picture)
                    }
                },
                emptyText = stringResource(ui.tab.selectPromptRes),
                onClick = onPickVisual,
            )

            if (ui.visual != null) {
                if (ui.tab == VisualKind.Video) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (ui.audio == null) stringResource(R.string.audio_maker_sound_video_own)
                            else stringResource(R.string.audio_maker_sound_custom, ui.audio.name),
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                        )
                        if (ui.audio == null) TextButton(onClick = onPickAudio) { Text(stringResource(R.string.audio_maker_use_other_sound)) }
                        else TextButton(onClick = onRemoveAudio) { Text(stringResource(R.string.audio_maker_use_video_sound)) }
                    }
                } else {
                    Step(2, stringResource(R.string.audio_maker_step_sound))
                    FileCard(
                        title = ui.audio?.name,
                        subtitle = ui.audio?.let { fmt(it.durationMs.toFloat()) },
                        emptyText = stringResource(R.string.audio_maker_select_audio),
                        onClick = onPickAudio,
                    )
                }

                // ---- Square preview with interactive crop overlay.
                ClipPreview(
                    kind = ui.tab, visual = ui.visual, audio = ui.audio, range = ui.range, framing = ui.framing,
                    playing = playing, onFinished = { playing = false }, onFraming = onFraming,
                )
                FramingToggle(ui.framing, ui.visual.aspectRatio(ui.tab), onFraming)
            }

            if (ui.timedMs > 0) {
                RangeSlider(
                    value = ui.range,
                    onValueChange = { r ->
                        playing = false
                        onRangeChange(r.start..minOf(r.endInclusive, r.start + AudioMakerState.MAX_LEN_MS))
                    },
                    valueRange = 0f..ui.timedMs.toFloat(),
                )
                val len = ui.range.endInclusive - ui.range.start
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { playing = !playing }) {
                        Text(stringResource(if (playing) R.string.clip_stop else R.string.clip_play_part))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text("${fmt(ui.range.start)} → ${fmt(ui.range.endInclusive)}", Modifier.weight(1f))
                    AssistChip(onClick = {}, label = { Text(fmt(len)) })
                }
                Text(
                    stringResource(
                        if (len > AudioMakerState.GOOD_LEN_MS) R.string.audio_maker_trim_hint_long
                        else R.string.audio_maker_trim_hint_short,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (names.publisher.isNotBlank()) stringResource(R.string.audio_maker_sticker_info_with_publisher, names.packName, names.publisher)
                    else stringResource(R.string.audio_maker_sticker_info_no_publisher, names.packName),
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onEditNames) { Text(stringResource(R.string.action_edit)) }
            }
            Button(onClick = onCreate, enabled = ui.canCreate, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (ui.busy) R.string.audio_maker_creating else R.string.audio_maker_create))
            }
            if (ui.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(progress ?: stringResource(R.string.status_working), style = MaterialTheme.typography.bodySmall)
            }
            ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            TextButton(onClick = { moreOptions = !moreOptions }) {
                Text(stringResource(if (moreOptions) R.string.audio_maker_more_options_open else R.string.audio_maker_more_options_closed))
            }
            if (moreOptions && engineState is EngineState.Linked) {
                Text(stringResource(R.string.audio_maker_linked_to, engineState.phone), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onLogout) { Text(stringResource(R.string.audio_maker_unlink)) }
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ResultCard(
    r: SavedSound,
    quickChats: List<WaChat>,
    linked: Boolean,
    sending: Boolean,
    onQuickSend: (WaChat) -> Unit,
    onMoreChats: () -> Unit,
    onExport: () -> Unit,
    onMakeAnother: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.result_created), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            SoundStickerTile(r, Modifier.size(200.dp))
            Text(
                stringResource(R.string.result_summary, r.seconds, (r.webpBytes + r.oggBytes) / 1024),
                style = MaterialTheme.typography.bodySmall,
            )
            if (sending) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(stringResource(R.string.send_to), style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                quickChats.forEach { c ->
                    FilledTonalButton(onClick = { onQuickSend(c) }, enabled = linked && !sending) {
                        Text(if (c.id == "self") stringResource(R.string.chat_me) else c.title, maxLines = 1)
                    }
                }
                OutlinedButton(onClick = onMoreChats, enabled = linked && !sending) { Text(stringResource(R.string.result_other_chat)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onExport) { Text(stringResource(R.string.action_export)) }
                Button(onClick = onMakeAnother) { Text(stringResource(R.string.result_make_another)) }
            }
        }
    }
}

/** Crop mode selector: Whole, Free and common aspect ratios. Shared with the sticker-pack editor. */
@Composable
fun FramingToggle(framing: Framing, aspectRatio: Float, onFraming: (Framing) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CropMode.entries.forEach { mode ->
            FilterChip(
                selected = framing.mode == mode,
                onClick = { if (mode != framing.mode) onFraming(framing.withMode(mode, aspectRatio)) },
                label = { Text(stringResource(mode.labelRes)) },
            )
        }
    }
}

private val CropMode.labelRes get() = when (this) {
    CropMode.Whole -> R.string.framing_whole
    CropMode.Free -> R.string.framing_free
    CropMode.Square -> R.string.framing_1_1
    CropMode.R4x3 -> R.string.framing_4_3
    CropMode.R3x4 -> R.string.framing_3_4
    CropMode.R16x9 -> R.string.framing_16_9
    CropMode.R9x16 -> R.string.framing_9_16
}

private val VisualKind.labelRes get() = when (this) {
    VisualKind.Video -> R.string.visual_kind_video
    VisualKind.Gif -> R.string.visual_kind_gif
    VisualKind.Image -> R.string.visual_kind_image
}
private val VisualKind.chooseStepRes get() = when (this) {
    VisualKind.Video -> R.string.audio_maker_step_video
    VisualKind.Gif -> R.string.audio_maker_step_gif
    VisualKind.Image -> R.string.audio_maker_step_image
}
private val VisualKind.selectPromptRes get() = when (this) {
    VisualKind.Video -> R.string.audio_maker_select_video
    VisualKind.Gif -> R.string.audio_maker_select_gif
    VisualKind.Image -> R.string.audio_maker_select_image
}

@Composable
private fun Step(n: Int, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Text("$n", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelMedium) }
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun FileCard(title: String?, subtitle: String?, emptyText: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title ?: emptyText, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            Text(stringResource(if (title == null) R.string.action_select else R.string.action_change), color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun fmt(ms: Float): String = stringResource(R.string.duration_seconds_decimal, ms / 1000f)
