package io.github.fate_grand_automata.ui.github_backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.util.GitHubBackupService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class DiffAction {
    Upload,
    Download,
    DeleteLocal,
    DeleteRemote,
    Ignore,
}

data class DiffEntry(
    val configId: String,
    val localExists: Boolean,
    val remoteExists: Boolean,
    val remoteSha: String,
    val action: DiffAction,
)

@HiltViewModel
class GitHubSyncViewModel @Inject constructor(
    val prefsCore: PrefsCore,
    private val prefs: IPreferences,
    private val gitHubBackupService: GitHubBackupService,
) : ViewModel() {

    private val _connectionStatus = MutableStateFlow<String?>(null)
    val connectionStatus: StateFlow<String?> = _connectionStatus

    private val _diffList = MutableStateFlow<List<DiffEntry>>(emptyList())
    val diffList: StateFlow<List<DiffEntry>> = _diffList

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy

    fun saveCredentials(account: String, repo: String, token: String) {
        // Token is never logged
        prefsCore.githubBackupAccount.set(account)
        prefsCore.githubBackupRepo.set(repo)
        prefsCore.githubBackupToken.set(token)
    }

    fun testConnection() {
        viewModelScope.launch {
            _isBusy.value = true
            val result = withContext(Dispatchers.IO) {
                gitHubBackupService.testConnection()
            }
            _connectionStatus.value = when (result) {
                GitHubBackupService.ConnectionResult.Connected -> "Connected ✓"
                GitHubBackupService.ConnectionResult.TokenError -> "Authentication error — check token"
                GitHubBackupService.ConnectionResult.NotFound -> "Repository not found"
                is GitHubBackupService.ConnectionResult.NetworkError -> "Network error: ${result.message}"
            }
            _isBusy.value = false
        }
    }

    fun checkForChanges() {
        viewModelScope.launch {
            _isBusy.value = true
            val diff = withContext(Dispatchers.IO) {
                val localIds = prefs.battleConfigs.map { it.id }.toSet()
                val remoteEntries = gitHubBackupService.listRemoteConfigs()
                val remoteMap = remoteEntries.associateBy { it.name }
                val allIds = localIds + remoteMap.keys

                allIds.map { id ->
                    val localExists = id in localIds
                    val remoteEntry = remoteMap[id]
                    val remoteExists = remoteEntry != null
                    val defaultAction = when {
                        localExists && !remoteExists -> DiffAction.Upload
                        !localExists && remoteExists -> DiffAction.Download
                        else -> DiffAction.Ignore
                    }
                    DiffEntry(
                        configId = id,
                        localExists = localExists,
                        remoteExists = remoteExists,
                        remoteSha = remoteEntry?.sha ?: "",
                        action = defaultAction,
                    )
                }.sortedBy { it.configId }
            }
            _diffList.value = diff
            _isBusy.value = false
        }
    }

    fun applyChanges(selections: Map<String, DiffAction>) {
        viewModelScope.launch {
            _isBusy.value = true
            withContext(Dispatchers.IO) {
                for ((configId, action) in selections) {
                    when (action) {
                        DiffAction.Upload -> {
                            val config = prefs.forBattleConfig(configId)
                            val json = io.github.fate_grand_automata.prefs.BattleConfigFile
                                .encode(config.export())
                                .toByteArray(Charsets.UTF_8)
                            val existing = _diffList.value
                                .firstOrNull { it.configId == configId }
                                ?.remoteSha
                                ?.takeIf { it.isNotEmpty() }
                            gitHubBackupService.uploadConfig(configId, json, existing)
                        }

                        DiffAction.Download -> {
                            val bytes = gitHubBackupService.downloadConfig(configId) ?: continue
                            val json = bytes.toString(Charsets.UTF_8)
                            try {
                                val imported = io.github.fate_grand_automata.prefs.BattleConfigFile.decode(json)
                                prefs.addBattleConfig(configId).import(imported)
                            } catch (e: Exception) {
                                // skip malformed entries
                            }
                        }

                        DiffAction.DeleteRemote -> {
                            val sha = _diffList.value
                                .firstOrNull { it.configId == configId }?.remoteSha ?: continue
                            gitHubBackupService.deleteRemoteConfig(configId, sha)
                        }

                        DiffAction.DeleteLocal -> {
                            prefs.removeBattleConfig(configId)
                        }

                        DiffAction.Ignore -> { /* no-op */ }
                    }
                }
                prefsCore.githubBackupLastSync.set(System.currentTimeMillis())
            }
            checkForChanges()
            _isBusy.value = false
        }
    }

    fun updateDiffAction(configId: String, action: DiffAction) {
        _diffList.value = _diffList.value.map { entry ->
            if (entry.configId == configId) entry.copy(action = action) else entry
        }
    }
}
