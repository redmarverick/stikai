package app.stikai.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.stikai.BuildConfig
import app.stikai.R

/** Update check state for the settings screen and the home banner. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val update: AppUpdate) : UpdateState
    data class Failed(val reason: String) : UpdateState
}

/** Full-screen settings: sticker info, WhatsApp link, updates, about. Stateless except for the text being typed. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    names: StickerNames,
    linkedPhone: String?,
    update: UpdateState,
    onSaveNames: (StickerNames) -> Unit,
    onUnlink: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var pack by remember(names) { mutableStateOf(names.packName) }
    var publisher by remember(names) { mutableStateOf(names.publisher) }
    val changed = pack.trim() != names.packName || publisher.trim() != names.publisher
    val save = { if (changed) onSaveNames(StickerNames(pack, publisher)) }
    // Back (gesture or arrow) keeps the typed names.
    BackHandler { save(); onBack() }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = { save(); onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Section(stringResource(R.string.settings_section_sticker_info)) {
                Text(
                    stringResource(R.string.settings_sticker_info_desc),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(pack, { pack = it.take(128) }, label = { Text(stringResource(R.string.field_pack_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(publisher, { publisher = it.take(128) }, label = { Text(stringResource(R.string.settings_publisher_label)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Button(onClick = save, enabled = changed) { Text(stringResource(if (changed) R.string.action_save else R.string.status_saved)) }
            }

            Section(stringResource(R.string.brand_whatsapp)) {
                if (linkedPhone != null) {
                    Text(stringResource(R.string.settings_whatsapp_linked, linkedPhone), style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onUnlink) { Text(stringResource(R.string.settings_unlink), color = MaterialTheme.colorScheme.error) }
                } else {
                    Text(
                        stringResource(R.string.settings_whatsapp_unlinked),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (BuildConfig.GITHUB_REPO.isNotEmpty()) Section(stringResource(R.string.settings_section_updates)) {
                Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
                when (update) {
                    UpdateState.Checking -> Text(stringResource(R.string.settings_update_checking), style = MaterialTheme.typography.bodySmall)
                    UpdateState.UpToDate -> Text(stringResource(R.string.settings_update_up_to_date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    is UpdateState.Failed -> Text(stringResource(R.string.settings_update_failed, update.reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    is UpdateState.Available -> {
                        Text(stringResource(R.string.settings_update_available, update.update.version), style = MaterialTheme.typography.bodySmall)
                        Button(onClick = { onOpenUrl(update.update.downloadUrl) }) { Text(stringResource(R.string.settings_update_download, update.update.version)) }
                    }
                    UpdateState.Idle -> Unit
                }
                OutlinedButton(onClick = onCheckUpdate, enabled = update != UpdateState.Checking) { Text(stringResource(R.string.settings_update_check)) }
            }

            Section(stringResource(R.string.settings_section_about)) {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.settings_about_based_on), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { onOpenUrl("https://github.com/kishore280/audiosticker-wa") }) { Text(stringResource(R.string.settings_about_original_project)) }
                Text(
                    stringResource(R.string.settings_about_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
        }
    }
}
