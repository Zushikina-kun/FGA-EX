package io.github.fate_grand_automata.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.pref_support.DownloadSupportImagesViewModel
import io.github.fate_grand_automata.ui.prefs.EditTextPreference
import io.github.fate_grand_automata.ui.prefs.Preference
import io.github.fate_grand_automata.ui.prefs.SwitchPreference
import io.github.fate_grand_automata.ui.prefs.remember

fun SettingsEntries.storageGroup(
    vm: SettingsViewModel,
    downloadVm: DownloadSupportImagesViewModel,
    onPickDirectory: () -> Unit,
    onPickBackupFolder: () -> Unit = {},
    onPickRestoreFile: () -> Unit = {},
) {
    item {
        val directoryName by vm.storageSummary

        Preference(
            title = stringResource(R.string.p_folder),
            summary = directoryName ?: "",
            icon = icon(R.drawable.ic_folder_edit),
            onClick = onPickDirectory,
        )
    }

    item {
        val extractSummary by vm.extractSummary
        val context = LocalContext.current

        Preference(
            title = stringResource(R.string.support_menu_extract_default_support_images),
            icon = icon(Icons.Default.Image),
            onClick = { vm.performSupportImageExtraction(context) },
            summary = extractSummary.ifEmpty {
                stringResource(R.string.support_menu_extract_default_support_images_summary)
            },
        )
    }

    item {
        // The summary lambda is not composable, so the hint is resolved outside of it.
        val urlHint = stringResource(R.string.p_download_support_images_url_hint)

        vm.prefsCore.supportImageDownloadUrl.EditTextPreference(
            title = stringResource(R.string.p_download_support_images_url_label),
            icon = icon(Icons.Default.Link),
            summary = { it.ifBlank { urlHint } },
        )
    }

    item {
        val downloadState by downloadVm.state.collectAsState()
        val url by vm.prefsCore.supportImageDownloadUrl.remember()

        val summary = when (val state = downloadState) {
            DownloadSupportImagesViewModel.DownloadState.Idle ->
                stringResource(R.string.p_download_support_images_summary)

            is DownloadSupportImagesViewModel.DownloadState.Downloading ->
                stringResource(R.string.p_download_support_images_progress, state.current)

            is DownloadSupportImagesViewModel.DownloadState.Success ->
                if (state.failed > 0) {
                    stringResource(R.string.p_download_support_images_partial, state.count, state.failed)
                } else {
                    stringResource(R.string.p_download_support_images_success, state.count)
                }

            is DownloadSupportImagesViewModel.DownloadState.Error ->
                stringResource(R.string.p_download_support_images_error, state.message)
        }

        Preference(
            title = stringResource(R.string.p_download_support_images),
            icon = icon(Icons.Default.FileDownload),
            enabled = url.isNotBlank() && downloadState !is DownloadSupportImagesViewModel.DownloadState.Downloading,
            onClick = { downloadVm.download() },
            summary = summary,
        )
    }

    // ── Auto Backup ───────────────────────────────────────────────────────────────────────────

    item {
        vm.prefsCore.autoBackupEnabled.SwitchPreference(
            title = stringResource(R.string.p_auto_backup),
            summary = stringResource(R.string.p_auto_backup_summary),
            icon = icon(Icons.Default.Backup),
        )
    }

    item {
        val enabled by vm.prefsCore.autoBackupEnabled.remember()
        AnimatedVisibility(enabled) {
            Column {
                Preference(
                    title = stringResource(R.string.p_auto_backup_folder),
                    summary = vm.prefsCore.autoBackupFolderUri.get().let { uri ->
                        if (uri.isBlank()) {
                            stringResource(R.string.p_auto_backup_folder_summary)
                        } else {
                            uri.substringAfterLast("%3A").substringAfterLast("/").ifBlank { uri.take(40) }
                        }
                    },
                    onClick = { onPickBackupFolder() },
                )

                val intervalOptions = mapOf(1 to "Daily", 2 to "Every 2 days", 3 to "Every 3 days", 7 to "Weekly")
                val interval by vm.prefsCore.autoBackupIntervalDays.remember()
                Preference(
                    title = stringResource(R.string.p_auto_backup_interval),
                    summary = intervalOptions[interval] ?: "$interval days",
                    onClick = {
                        val next = when (interval) {
                            1 -> 2
                            2 -> 3
                            3 -> 7
                            else -> 1
                        }
                        vm.prefsCore.autoBackupIntervalDays.set(next)
                    },
                )

                val lastRun = vm.prefsCore.autoBackupLastRun.get()
                val lastRunText = if (lastRun == 0L) {
                    stringResource(R.string.p_auto_backup_never)
                } else {
                    java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                        .format(java.util.Date(lastRun))
                }
                Preference(
                    title = stringResource(R.string.p_auto_backup_restore),
                    summary = stringResource(R.string.p_auto_backup_last_run, lastRunText),
                    onClick = { onPickRestoreFile() },
                )
            }
        }
    }
}
