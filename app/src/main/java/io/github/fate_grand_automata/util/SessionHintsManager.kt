package io.github.fate_grand_automata.util

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.scripts.ISessionHints
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes post-run improvement hints to `filesDir/knowledge/` as JSON arrays of strings, max 10
 * entries per store. Hints are scoped per battle config: a non-null [configId] addresses
 * `session_hints_<id>.json`, so advice collected for one config is never injected into the
 * prompts of another, and switching the selected config implicitly switches stores. A null
 * [configId] addresses the shared legacy `session_hints.json`. Duplicate hints are skipped on
 * write. Provides [readHints] so [FgoKnowledgeBase] can inject the most recent hints for a
 * config into the AI prompt. All operations are fire-and-forget and must never throw.
 */
@Singleton
class SessionHintsManager @Inject constructor(@ApplicationContext private val context: Context) : ISessionHints {

    companion object {
        private const val MAX_HINTS = 10
        private const val HINTS_FILE = "session_hints.json"
        private const val HINTS_DIR = "knowledge"
        private const val HINTS_FILE_PREFIX = "session_hints_"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun hintsFile(configId: String?): File {
        val dir = File(context.filesDir, HINTS_DIR)
        val name = if (configId.isNullOrBlank()) {
            HINTS_FILE
        } else {
            val safeId = configId.replace(Regex("""[^A-Za-z0-9_-]"""), "_")
            "$HINTS_FILE_PREFIX$safeId.json"
        }
        return File(dir, name)
    }

    override fun recordHint(hint: String, configId: String?) {
        scope.launch {
            try {
                writeHint(hint, configId)
            } catch (e: Exception) {
                Timber.w(e, "SessionHintsManager: failed to record hint")
            }
        }
    }

    private fun writeHint(hint: String, configId: String?) {
        val file = hintsFile(configId)
        file.parentFile?.mkdirs()
        val existing = readAll(file)
        // Dedupe: the same wave-pattern hint recurs every run that matches it; appending it
        // again would fill the 10-entry cap with copies of one line.
        if (existing.contains(hint)) return
        val updated = (existing + hint).takeLast(MAX_HINTS)
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun readAll(file: File): List<String> = try {
        if (!file.exists()) {
            emptyList()
        } else {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        }
    } catch (e: Exception) {
        emptyList()
    }

    /**
     * Returns up to 5 of the most recent hints for [configId]'s store (the shared legacy
     * store when null), or an empty list when none are available.
     */
    fun readHints(configId: String? = null): List<String> = try {
        readAll(hintsFile(configId)).takeLast(5)
    } catch (e: Exception) {
        Timber.w(e, "SessionHintsManager: failed to read hints")
        emptyList()
    }
}
