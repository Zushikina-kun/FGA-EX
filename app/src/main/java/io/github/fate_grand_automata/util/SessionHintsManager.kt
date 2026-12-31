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
 * Writes post-run improvement hints to `filesDir/knowledge/session_hints.json` (a JSON array of
 * strings, max 10 entries). Provides [readHints] so [FgoKnowledgeBase] can inject the most
 * recent hints into the AI prompt. All operations are fire-and-forget and must never throw.
 */
@Singleton
class SessionHintsManager @Inject constructor(@ApplicationContext private val context: Context) : ISessionHints {

    companion object {
        private const val MAX_HINTS = 10
        private const val HINTS_FILE = "session_hints.json"
        private const val HINTS_DIR = "knowledge"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val hintsFile: File
        get() = File(File(context.filesDir, HINTS_DIR), HINTS_FILE)

    override fun recordHint(hint: String) {
        scope.launch {
            try {
                writeHint(hint)
            } catch (e: Exception) {
                Timber.w(e, "SessionHintsManager: failed to record hint")
            }
        }
    }

    private fun writeHint(hint: String) {
        val dir = File(context.filesDir, HINTS_DIR)
        dir.mkdirs()
        val file = hintsFile
        val existing = if (file.exists()) {
            try {
                val arr = JSONArray(file.readText(Charsets.UTF_8))
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
            } catch (e: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
        val updated = (existing + hint).takeLast(MAX_HINTS)
        val arr = JSONArray()
        updated.forEach { arr.put(it) }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }

    /** Returns up to 5 of the most recent hints, or an empty list when none are available. */
    fun readHints(): List<String> {
        return try {
            val file = hintsFile
            if (!file.exists()) return emptyList()
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length())
                .map { arr.optString(it) }
                .filter { it.isNotBlank() }
                .takeLast(5)
        } catch (e: Exception) {
            Timber.w(e, "SessionHintsManager: failed to read hints")
            emptyList()
        }
    }
}
