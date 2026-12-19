package io.github.fate_grand_automata.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.Tabbed
import io.github.fate_grand_automata.ui.pref_support.DownloadSupportImagesViewModel
import io.github.fate_grand_automata.util.OpenDocTreePersistable
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    vm: SettingsViewModel = viewModel(),
    downloadVm: DownloadSupportImagesViewModel = viewModel(),
    gistBackupVm: GistBackupViewModel = viewModel(),
    navigateToFineTune: () -> Unit,
) {
    val pickDirectory = rememberLauncherForActivityResult(OpenDocTreePersistable()) {
        vm.pickedDirectory(it)
    }

    SettingsContent(
        vm = vm,
        downloadVm = downloadVm,
        gistBackupVm = gistBackupVm,
        goToFineTune = navigateToFineTune,
        pickDirectory = { pickDirectory.launch(Uri.EMPTY) },
    )
}

@Composable
private fun SettingsContent(
    vm: SettingsViewModel,
    downloadVm: DownloadSupportImagesViewModel,
    gistBackupVm: GistBackupViewModel,
    goToFineTune: () -> Unit,
    pickDirectory: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        Tabbed(
            items = SettingsTab.entries.toList(),
            heading = { Text(stringResource(it.stringRes)) },
            content = {
                Card(
                    modifier = Modifier
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                ) {
                    val listState = rememberLazyListState()
                    val entries = SettingsEntries()
                        .apply {
                            when (it) {
                                SettingsTab.Battle -> battleGroup(vm.prefsCore)
                                SettingsTab.Storage -> storageGroup(vm, downloadVm, onPickDirectory = pickDirectory)
                                SettingsTab.Backup -> backupGroup(vm, gistBackupVm)
                                SettingsTab.Advanced -> advancedGroup(vm.prefsCore, goToFineTune = goToFineTune)
                                SettingsTab.Llm -> llmGroup(vm.prefsCore)
                                SettingsTab.History -> historyGroup(vm)
                            }
                        }
                        .entries

                    Box {
                        SettingsGrid(
                            entries = entries,
                            state = listState,
                        )

                        ScrollDownButton(
                            listState = listState,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 12.dp),
                        )
                    }
                }
            },
            modifier = Modifier
                .weight(1f),
        )
    }
}

/**
 * Shows that the list continues below what fits on the screen, and scrolls down when tapped.
 */
@Composable
private fun ScrollDownButton(listState: LazyListState, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()

    AnimatedVisibility(
        visible = listState.canScrollForward,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    listState.animateScrollBy(listState.layoutInfo.viewportSize.height * 0.8f)
                }
            },
            modifier = Modifier
                .size(32.dp),
        ) {
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(R.string.scroll_down),
                modifier = Modifier
                    .size(20.dp),
            )
        }
    }
}

private enum class SettingsTab {
    Battle,
    Storage,
    Backup,
    Advanced,
    Llm,
    History,
    ;

    val stringRes
        get() = when (this) {
            Battle -> R.string.p_script_mode_battle
            Storage -> R.string.p_storage
            Backup -> R.string.p_backup_restore
            Advanced -> R.string.p_advanced
            Llm -> R.string.p_llm_settings
            History -> R.string.p_battle_history
        }
}
