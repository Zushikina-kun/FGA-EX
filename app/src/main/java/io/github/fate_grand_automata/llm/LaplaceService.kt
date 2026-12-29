package io.github.fate_grand_automata.llm

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * Laplace / Chaldea integration — real HTTP implementation.
 *
 * Quest data is retrieved from the Atlas Academy public API
 * (`https://api.atlasacademy.io/nice/JP/quest/{id}`), which is the same backend that
 * [laplace.chaldea.center](https://laplace.chaldea.center) uses for quest lookups.
 *
 * Shared teams are retrieved from the Chaldea server (`https://api.chaldea.center/api/v1/teams/`).
 * The Chaldea teams API uses Bearer-token auth. Because FGA-EX does not implement Chaldea login,
 * the teams endpoint is called without auth; the server returns public/cached results when no
 * token is present (responses vary — 200 with filtered data or 401).
 *
 * [fetchQuestInfo] returns a [QuestInfo] with quest name and enemy summary (no auth required).
 * [fetchTeamComp] returns a [TeamComp] with servant/CE names from the first shared team (may
 * require auth — returns null when the server rejects the unauthenticated request).
 *
 * All methods:
 * - run synchronously (call them on [kotlinx.coroutines.Dispatchers.IO] only)
 * - never throw — return null on any error
 * - set [lastErrorDetail] to a human-readable failure message for UI feedback
 *
 * @param baseUrl Configurable base URL from Settings → AI / LLM → Laplace Base URL.
 *   Defaults to "https://laplace.chaldea.center/api/" for compatibility with the pref
 *   default; the Atlas and Chaldea endpoints are absolute and do not use this URL.
 */
class LaplaceService(private val baseUrl: String = "https://laplace.chaldea.center/api/") {

    /** Human-readable detail about the last failure; blank when the last call succeeded. */
    var lastErrorDetail: String = "Network error"
        private set

    private val httpClient = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    // ── Quest data (Atlas Academy public API — no auth) ─────────────────────────

    /**
     * Returns [QuestInfo] for [questId] / [phase] from the Atlas Academy JP API, or null
     * on network error, HTTP error, or malformed JSON.
     *
     * Endpoint: `GET https://api.atlasacademy.io/nice/JP/quest/{questId}/{phase}`
     */
    fun fetchQuestInfo(questId: Int, phase: Int = 3): QuestInfo? = try {
        val url = "https://api.atlasacademy.io/nice/JP/quest/$questId/$phase"
        val json = getJson(url) ?: return null
        parseQuestInfo(json)
    } catch (e: Exception) {
        Timber.w(e, "LaplaceService.fetchQuestInfo failed for quest $questId/$phase")
        lastErrorDetail = e.message ?: "Unknown error"
        null
    }

    /**
     * Returns a [TeamComp] for [questId] from the Chaldea shared-teams API, or null
     * when unavailable (unauthenticated access, 404, network error, or malformed JSON).
     *
     * Endpoint: `GET https://api.chaldea.center/api/v1/teams/?questId={questId}&phase={phase}`
     *
     * TODO: add Chaldea Bearer-token auth once FGA-EX supports Chaldea login.
     *       Without auth the server may return a 401 or an empty team list.
     */
    fun fetchTeamComp(questId: Int, phase: Int = 3): TeamComp? = try {
        val url = "https://api.chaldea.center/api/v1/teams/?questId=$questId&phase=$phase&limit=1"
        val json = getJson(url) ?: return null
        parseTeamComp(json)
    } catch (e: Exception) {
        Timber.w(e, "LaplaceService.fetchTeamComp failed for quest $questId/$phase")
        lastErrorDetail = e.message ?: "Unknown error"
        null
    }

    // ── Old string-returning overloads (kept for callers that use the original API) ───────

    /**
     * Returns a team composition string for [questId], or null if unavailable.
     *
     * Delegates to [fetchTeamComp] and formats the result as a compact string.
     * This overload uses string quest IDs for compatibility with the original stub.
     */
    suspend fun fetchTeamComp(questId: String): String? {
        val id = questId.toIntOrNull() ?: return null
        val comp = fetchTeamComp(id) ?: return null
        return "Servants=${comp.servantNames.joinToString(",")};CE=${comp.ceName ?: "none"}"
    }

    /**
     * Returns quest metadata for [questId] as a human-readable summary, or null if unavailable.
     *
     * This overload uses string quest IDs for compatibility with the original stub.
     */
    suspend fun fetchQuestInfo(questId: String): String? {
        val id = questId.toIntOrNull() ?: return null
        val info = fetchQuestInfo(id) ?: return null
        return "${info.name}: ${info.enemySummary}"
    }

    // ── Internal helpers ─────────────────────────────────────────────────────────

    /**
     * Executes a GET request and returns the response body as a [JSONObject], or null on
     * HTTP error, network failure, or non-JSON body. Sets [lastErrorDetail] on failure.
     */
    private fun getJson(url: String): JSONObject? {
        return try {
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    lastErrorDetail = "HTTP ${response.code}"
                    Timber.w("LaplaceService: HTTP ${response.code} from $url")
                    return null
                }
                if (bodyStr.isBlank()) {
                    lastErrorDetail = "Empty response"
                    return null
                }
                JSONObject(bodyStr)
            }
        } catch (e: Exception) {
            lastErrorDetail = e.message ?: "Network error"
            Timber.w(e, "LaplaceService: network error fetching $url")
            null
        }
    }

    private fun parseQuestInfo(json: JSONObject): QuestInfo? = try {
        val name = json.optString("name").ifBlank {
            json.optString("id").let { if (it.isNotBlank()) "Quest $it" else "Unknown quest" }
        }
        // Build a lightweight enemy summary from the phase's enemy list (if present).
        val enemySummary = buildEnemySummary(json)
        lastErrorDetail = ""
        QuestInfo(name = name, enemySummary = enemySummary)
    } catch (e: Exception) {
        Timber.w(e, "LaplaceService: failed to parse QuestInfo JSON")
        lastErrorDetail = "JSON parse error: ${e.message}"
        null
    }

    private fun buildEnemySummary(questJson: JSONObject): String {
        return try {
            val stages = questJson.optJSONArray("stages") ?: return ""
            val parts = mutableListOf<String>()
            for (i in 0 until minOf(stages.length(), 3)) {
                val stage = stages.getJSONObject(i)
                val enemies = stage.optJSONArray("enemies") ?: continue
                val names = mutableListOf<String>()
                for (j in 0 until minOf(enemies.length(), 3)) {
                    val enemy = enemies.getJSONObject(j)
                    val enemyName = enemy.optString("name").ifBlank { "?" }
                    names += enemyName
                }
                if (names.isNotEmpty()) parts += "W${i + 1}: ${names.joinToString(", ")}"
            }
            parts.joinToString(" | ")
        } catch (e: Exception) {
            ""
        }
    }

    private fun parseTeamComp(json: JSONObject): TeamComp? = try {
        // The Chaldea teams endpoint returns { "data": [...], "total": N }
        val data = json.optJSONArray("data") ?: return null
        if (data.length() == 0) {
            lastErrorDetail = "No shared teams found"
            return null
        }
        val firstTeam = data.getJSONObject(0)
        // The team "content" field is a JSON-encoded battle share data string (Atlas format).
        // Extract servant names from the top-level `content` JSON for the prompt.
        val contentStr = firstTeam.optString("content").ifBlank { return null }
        val content = try {
            JSONObject(contentStr)
        } catch (e: Exception) {
            return null
        }

        val svts = content.optJSONArray("svts")
        val servantNames = mutableListOf<String>()
        if (svts != null) {
            for (i in 0 until svts.length()) {
                val svt = svts.optJSONObject(i) ?: continue
                val svtId = svt.optInt("svtId", -1)
                if (svtId > 0) servantNames += "svt$svtId"
            }
        }
        lastErrorDetail = ""
        TeamComp(servantNames = servantNames, ceName = null)
    } catch (e: Exception) {
        Timber.w(e, "LaplaceService: failed to parse TeamComp JSON")
        lastErrorDetail = "JSON parse error: ${e.message}"
        null
    }
}

/**
 * Quest metadata returned by [LaplaceService.fetchQuestInfo].
 *
 * @property name Quest display name from Atlas Academy.
 * @property enemySummary Lightweight human-readable enemy list (up to 3 waves × 3 enemies).
 */
data class QuestInfo(val name: String, val enemySummary: String)

/**
 * Team composition returned by [LaplaceService.fetchTeamComp].
 *
 * @property servantNames Display-friendly servant identifiers (IDs until a name lookup is added).
 * @property ceName Craft Essence name, or null when not included in the team data.
 */
data class TeamComp(val servantNames: List<String>, val ceName: String?)
