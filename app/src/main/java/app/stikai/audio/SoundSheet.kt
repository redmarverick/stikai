package app.stikai.audio

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.stikai.R
import app.stikai.ui.AnimatedStickerImage
import java.text.DateFormat
import java.util.Date

/** Plays a sticker's sound. The MediaPlayer belongs to the composable that calls this, and is released with it. */
@Composable
fun rememberSoundPlayer(key: Any?): (java.io.File) -> Unit {
    var player by remember(key) { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(key) { onDispose { player?.release(); player = null } }
    return { f ->
        player?.release()
        player = try { MediaPlayer().apply { setDataSource(f.path); prepare(); start() } } catch (e: Exception) { null }
    }
}

/** Sticker with sound: animation plays, a tap plays the sound. */
@Composable
fun SoundStickerTile(item: SavedSound, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val play = rememberSoundPlayer(item.id)
    AnimatedStickerImage(
        item.webp, stringResource(R.string.cd_audio_sticker),
        modifier.clip(RoundedCornerShape(16.dp)).background(Color(0x22888888))
            .clickable { if (onClick != null) onClick() else play(item.ogg) },
    )
}

/** Details of a saved audio sticker: hear it, send it, export it, delete it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundSheet(
    item: SavedSound,
    sending: Boolean,
    linked: Boolean,
    onSend: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val play = rememberSoundPlayer(item.id)
    var confirmDelete by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AnimatedStickerImage(
                item.webp, stringResource(R.string.cd_audio_sticker),
                Modifier.size(220.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x22888888)).clickable { play(item.ogg) },
            )
            Text(stringResource(R.string.sound_sheet_tap_to_hear), style = MaterialTheme.typography.bodySmall)
            val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.createdAt))
            val kb = (item.webpBytes + item.oggBytes) / 1024
            Text(
                if (item.sentCount > 0) stringResource(R.string.sound_sheet_meta_sent, item.seconds, kb, date, item.sentCount)
                else stringResource(R.string.sound_sheet_meta, item.seconds, kb, date),
                style = MaterialTheme.typography.bodySmall,
            )
            Button(onClick = onSend, enabled = linked && !sending, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(
                        when {
                            sending -> R.string.sound_sheet_sending
                            linked -> R.string.action_send
                            else -> R.string.sound_sheet_link_to_send
                        },
                    ),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onExport) { Text(stringResource(R.string.sound_sheet_export)) }
                TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) }
            }
            Spacer(Modifier.size(8.dp))
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.sound_sheet_delete_title)) },
            text = { Text(stringResource(R.string.sound_sheet_delete_body)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
