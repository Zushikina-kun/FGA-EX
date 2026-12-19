package io.github.fate_grand_automata.ui.settings

import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.BattleConfigFile
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Backs up every battle config to a secret GitHub Gist and restores them back, over OkHttp.
 *
 * A config is one `SharedPreferences` file (`BattleConfigCore`'s maker prefs), so the faithful
 * unit of transfer is exactly what the `.fga` file export already moves:
 * [IBattleConfig.export][io.github.fate_grand_automata.scripts.prefs.IBattleConfig.export]'s
 * raw pref map, encoded by [BattleConfigFile.encode]. All configs go into one gist file,
 * `fga-ex-configs.json`, as a JSON object mapping config id to that config's encoded map.
 *
 * Backup POSTs a new gist the first time (capturing the returned id into
 * [PrefsCore.githubGistId]) and PATCHes the same gist afterwards. Restore GETs the gist,
 * re-registers each id with [IPreferences.addBattleConfig], pushes the decoded map back through
 * [IBattleConfig.import][io.github.fate_grand_automata.scripts.prefs.IBattleConfig.import] and
 * then drops the [IPreferences.forBattleConfig] caches with
 * [IPreferences.clearBattleConfigCaches], so every reader rebuilds its config objects from the
 * just-written SharedPreferences.
 */
@HiltViewModel
class GistBackupViewModel @Inject constructor(private val prefsCore: PrefsCore, private val prefs: IPreferences) :
    ViewModel() {
    sealed class BackupState {
        data object Idle : BackupState()

        data object Working : BackupState()

        data class Success(val count: Int) : BackupState()

        data class Error(val message: String) : BackupState()
    }

    sealed class RestoreState {
        data object Idle : RestoreState()

        data object Working : RestoreState()

        data class Success(val count: Int) : RestoreState()

        data class Error(val message: String) : RestoreState()
    }

    private val _backupState = MutableStateFlow<BackupState>(BackupState.Idle)
    val backupState: StateFlow<BackupState> = _backupState

    private val _restoreState = MutableStateFlow<RestoreState>(RestoreState.Idle)
    val restoreState: StateFlow<RestoreState> = _restoreState

    private val httpClient =
        OkHttpClient.Builder()
            .callTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()

    private val toastContext get() = prefsCore.context.applicationContext

    fun backup() {
        val token = prefsCore.githubPatToken.get().trim()
        if (token.isBlank()) return

        viewModelScope.launch {
            _backupState.value = BackupState.Working
            try {
                val count = withContext(Dispatchers.IO) { upload(token) }

                prefsCore.lastBackupTimestamp.set(System.currentTimeMillis())
                _backupState.value = BackupState.Success(count)
                Toast.makeText(
                    toastContext,
                    toastContext.getString(R.string.p_backup_success, count),
                    Toast.LENGTH_SHORT,
                )
                    .show()
            } catch (e: Exception) {
                _backupState.value = backupError(e)
            }
        }
    }

    fun restore() {
        val token = prefsCore.githubPatToken.get().trim()
        if (token.isBlank()) return

        viewModelScope.launch {
            _restoreState.value = RestoreState.Working
            try {
                val count = withContext(Dispatchers.IO) { fetchAndApply(token) }

                _restoreState.value = RestoreState.Success(count)
                Toast.makeText(
                    toastContext,
                    toastContext.getString(R.string.p_restore_success, count),
                    Toast.LENGTH_SHORT,
                )
                    .show()
            } catch (e: Exception) {
                _restoreState.value = restoreError(e)
            }
        }
    }

    private fun backupError(e: Exception): BackupState.Error {
        Timber.e(e, "Gist backup failed")
        val message = e.message ?: e.toString()
        Toast.makeText(toastContext, toastContext.getString(R.string.p_backup_error, message), Toast.LENGTH_SHORT)
            .show()
        return BackupState.Error(message)
    }

    private fun restoreError(e: Exception): RestoreState.Error {
        Timber.e(e, "Gist restore failed")
        val message = e.message ?: e.toString()
        Toast.makeText(toastContext, toastContext.getString(R.string.p_restore_error, message), Toast.LENGTH_SHORT)
            .show()
        return RestoreState.Error(message)
    }

    /** Uploads all configs, storing the id of a newly created gist. Returns the config count. */
    private fun upload(token: String): Int {
        val configs = prefs.battleConfigs

        val payload = JSONObject()
        configs.forEach { config ->
            payload.put(config.id, JSONObject(BattleConfigFile.encode(config.export())))
        }

        val gistId = prefsCore.githubGistId.get().trim()

        val body = JSONObject()
            .put("description", GIST_DESCRIPTION)
            .put("public", false)
            .put(
                "files",
                JSONObject().put(
                    GIST_FILE,
                    JSONObject().put("content", payload.toString()),
                ),
            )

        // First run creates the gist and keeps its id; every later run updates that same gist.
        val (url, method) =
            if (gistId.isBlank()) GIST_API to "POST" else "$GIST_API/$gistId" to "PATCH"

        val response = request(method, url, token, body.toString())

        if (gistId.isBlank()) {
            prefsCore.githubGistId.set(response.getString("id"))
        }

        return configs.size
    }

    /** Fetches the gist and writes each config back through the battle-config pref APIs. */
    private fun fetchAndApply(token: String): Int {
        val gistId = prefsCore.githubGistId.get().trim()
        if (gistId.isBlank()) error("No Gist ID saved yet")

        val gist = request("GET", "$GIST_API/$gistId", token, null)
        val content = gist
            .getJSONObject("files")
            .getJSONObject(GIST_FILE)
            .getString("content")

        val payload = JSONObject(content)

        var count = 0
        val ids = payload.keys()
        while (ids.hasNext()) {
            val id = ids.next()

            // addBattleConfig is idempotent for an id that is already listed, and registers
            // a restored one, so both cases end with a config to import into.
            prefs.addBattleConfig(id)
                .import(BattleConfigFile.decode(payload.getJSONObject(id).toString()))
            ++count
        }

        prefs.clearBattleConfigCaches()

        return count
    }

    private fun request(method: String, url: String, token: String, body: String?): JSONObject {
        val mediaType = "application/json".toMediaType()

        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")

        when (method) {
            "POST" -> builder.post(requireNotNull(body).toRequestBody(mediaType))
            "PATCH" -> builder.patch(requireNotNull(body).toRequestBody(mediaType))
            else -> builder.get()
        }

        httpClient.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) error("HTTP ${response.code}: ${text.take(200)}")
            return JSONObject(text)
        }
    }

    private companion object {
        const val GIST_API = "https://api.github.com/gists"
        const val GIST_FILE = "fga-ex-configs.json"
        const val GIST_DESCRIPTION = "FGA-EX battle configs backup"
    }
}
