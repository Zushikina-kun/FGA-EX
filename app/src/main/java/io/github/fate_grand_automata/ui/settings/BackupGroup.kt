package io.github.fate_grand_automata.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.EditTextPreference
import io.github.fate_grand_automata.ui.prefs.Preference
import io.github.fate_grand_automata.ui.prefs.remember
import java.text.DateFormat
import java.util.Date

fun SettingsEntries.backupGroup(
    vm: SettingsViewModel,
    gistVm: GistBackupViewModel,
    onNavigateToGitHubBackup: () -> Unit = {
    },
) {
    item {
        // The summary lambda is not composable, so the hint is resolved outside of it.
        val patHint = stringResource(R.string.p_backup_github_pat_hint)

        vm.prefsCore.githubPatToken.EditTextPreference(
            title = stringResource(R.string.p_backup_github_pat),
            icon = icon(Icons.Default.Key),
            summary = { if (it.isBlank()) patHint else "••••••••" },
            password = true,
        )
    }

    item {
        // The summary lambda is not composable, so the hint is resolved outside of it.
        val gistIdHint = stringResource(R.string.p_backup_gist_id_hint)

        vm.prefsCore.githubGistId.EditTextPreference(
            title = stringResource(R.string.p_backup_gist_id),
            icon = icon(Icons.Default.Link),
            summary = { it.ifBlank { gistIdHint } },
        )
    }

    item {
        val pat by vm.prefsCore.githubPatToken.remember()
        // A local val, so the sealed-class branches can smart-cast to their payloads
        val backupState = gistVm.backupState.collectAsState().value

        val summary = when (backupState) {
            GistBackupViewModel.BackupState.Idle -> stringResource(R.string.p_backup_now_summary)

            GistBackupViewModel.BackupState.Working -> stringResource(R.string.p_backup_progress)

            is GistBackupViewModel.BackupState.Success ->
                stringResource(R.string.p_backup_success, backupState.count)

            is GistBackupViewModel.BackupState.Error ->
                stringResource(R.string.p_backup_error, backupState.message)
        }

        Preference(
            title = stringResource(R.string.p_backup_now),
            icon = icon(Icons.Default.CloudUpload),
            enabled = pat.isNotBlank() && backupState !is GistBackupViewModel.BackupState.Working,
            onClick = { gistVm.backup() },
            summary = summary,
        )
    }

    item {
        val pat by vm.prefsCore.githubPatToken.remember()
        val gistId by vm.prefsCore.githubGistId.remember()
        // A local val, so the sealed-class branches can smart-cast to their payloads
        val restoreState = gistVm.restoreState.collectAsState().value

        val summary = when (restoreState) {
            GistBackupViewModel.RestoreState.Idle -> stringResource(R.string.p_restore_now_summary)

            GistBackupViewModel.RestoreState.Working -> stringResource(R.string.p_restore_progress)

            is GistBackupViewModel.RestoreState.Success ->
                stringResource(R.string.p_restore_success, restoreState.count)

            is GistBackupViewModel.RestoreState.Error ->
                stringResource(R.string.p_restore_error, restoreState.message)
        }

        Preference(
            title = stringResource(R.string.p_restore_now),
            icon = icon(Icons.Default.CloudDownload),
            enabled = pat.isNotBlank() && gistId.isNotBlank() &&
                restoreState !is GistBackupViewModel.RestoreState.Working,
            onClick = { gistVm.restore() },
            summary = summary,
        )
    }

    item {
        val lastBackup by vm.prefsCore.lastBackupTimestamp.remember()

        Preference(
            title = stringResource(R.string.p_backup_last),
            summary = if (lastBackup > 0) {
                DateFormat.getDateTimeInstance().format(Date(lastBackup))
            } else {
                stringResource(R.string.p_backup_never)
            },
            icon = icon(Icons.Default.Schedule),
        )
    }

    item {
        Preference(
            title = "GitHub Repository Backup",
            summary = "Back up battle configs to a private GitHub repo and sync across devices",
            icon = icon(Icons.Default.CloudUpload),
            onClick = onNavigateToGitHubBackup,
        )
    }
}
