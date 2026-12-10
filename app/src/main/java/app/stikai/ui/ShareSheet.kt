package app.stikai.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.stikai.R
import app.stikai.sticker.StickerPack

/** What was shared to the app. */
enum class SharedKind { Video, Gif, Image, Audio, Unsupported }

/** Where shared files go: an audio sticker, an existing pack, or a new pack. */
sealed interface ShareTarget {
    data object AudioSticker : ShareTarget
    data class Pack(val id: String) : ShareTarget
    data object NewPack : ShareTarget
}

/**
 * "Use this for…" sheet after another app shares files to Stikaí.
 * Videos and GIFs fit animated packs; images fit every pack (in an animated pack an image becomes a still
 * animation). Several files can only go into a pack.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareTargetSheet(
    kind: SharedKind,
    count: Int,
    packs: List<StickerPack>,
    onPick: (ShareTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    val fits = packs.filter { p -> kind == SharedKind.Image || p.animated }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val header = when (kind) {
                SharedKind.Video -> stringResource(R.string.share_use_video)
                SharedKind.Gif -> stringResource(R.string.share_use_gif)
                SharedKind.Image -> pluralStringResource(R.plurals.share_use_images, count, count)
                SharedKind.Audio -> stringResource(R.string.share_use_sound)
                SharedKind.Unsupported -> stringResource(R.string.share_use_file)
            }
            Text(header, style = MaterialTheme.typography.titleLarge)
            if (count == 1) {
                Option(
                    stringResource(R.string.home_audio_card_title),
                    stringResource(if (kind == SharedKind.Video) R.string.share_audio_sticker_video_desc else R.string.share_audio_sticker_other_desc),
                    highlight = true,
                ) { onPick(ShareTarget.AudioSticker) }
            }
            Text(stringResource(R.string.share_section_packs), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
            if (fits.isEmpty()) {
                Text(
                    stringResource(if (kind == SharedKind.Image) R.string.share_no_packs else R.string.share_no_animated_packs),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            fits.forEach { p ->
                val full = p.stickers.size >= StickerPack.MAX_STICKERS
                val metaRes = when {
                    p.animated && full -> R.string.share_pack_meta_animated_full
                    p.animated -> R.string.share_pack_meta_animated
                    full -> R.string.share_pack_meta_full
                    else -> R.string.share_pack_meta
                }
                Option(
                    stringResource(R.string.share_add_to_pack_named, p.name),
                    stringResource(metaRes, p.stickers.size, StickerPack.MAX_STICKERS),
                    enabled = !full,
                ) { onPick(ShareTarget.Pack(p.id)) }
            }
            Option(
                stringResource(if (kind == SharedKind.Image) R.string.share_new_pack else R.string.share_new_animated_pack),
                pluralStringResource(R.plurals.share_new_pack_desc, count),
            ) { onPick(ShareTarget.NewPack) }
            Spacer(Modifier.size(8.dp))
        }
    }
}

@Composable
private fun Option(title: String, subtitle: String, highlight: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
        colors = if (highlight) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
