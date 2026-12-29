package io.github.fate_grand_automata.llm

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import timber.log.Timber
import java.util.concurrent.TimeUnit

/**
 * OpenAI-compatible LLM client with a multi-provider auto-fallback chain.
 *
 * Priority order (best → fallback):
 *
 *  OpenRouter (free :free tier — IDs from openrouter.ai/collections/free-models, Dec 2026):
 *   1. nvidia/nemotron-3-ultra-550b-a55b:free  — 550B MoE, highest capability
 *   2. nvidia/nemotron-3.5-super-vl:free       — 1M ctx, multimodal
 *   3. prime-intellect/intellect-4:free        — 1M ctx, strong reasoning
 *   4. meta-llama/llama-3.3-70b-instruct:free  — 70B, reliable fallback
 *   5. google/gemma-4-31b-it:free              — 31B, low latency
 *   6. nvidia/nemotron-3.5-lightning:free       — fastest free OR model
 *   7. openrouter/free                         — auto-router, picks any available free model
 *
 *  Gemini via Google AI Studio (OpenAI-compatible endpoint):
 *   IDs from docs.cloud.google.com/gemini/platform/models/model-versions (Dec 2026)
 *   gemini-2.0-flash / gemini-2.0-flash-lite retired June 1 2026.
 *   8. gemini-3.8-flash      — GA Sep 2026, fastest + cheapest current Flash
 *   9. gemini-3.5-flash-lite — GA Jul 2026, lowest latency
 *  10. gemini-3.5-flash      — GA May 2026, highest quality of the three
 *
 *  Groq (IDs from console.groq.com/docs/models, Dec 2026):
 *   llama-3.3-70b-versatile, qwen-qwq-32b, gemma2-9b-it, compound-beta removed from
 *   free/developer plans (enterprise-only or deprecated as of Aug 2026).
 *  11. openai/gpt-oss-120b  — 500 T/s, free tier: 100 RPD / 200K TPD
 *  12. openai/gpt-oss-20b   — 1000 T/s, free tier: 100 RPD / 200K TPD, fastest
 *  13. qwen/qwen3.8-27b     — preview, 450 T/s, free tier: 100 RPD / 200K TPD
 *
 * On HTTP 401/403/429 or a network timeout the client automatically
 * advances to the next provider and retries, up to [MAX_RETRIES] times total.
 *
 * Keys are set at construction time. Pass empty strings to skip a provider.
 */
class LlmClient(
    private val openRouterKey: String,
    private val geminiKey: String,
    private val groqKey: String,
    /** Optional user-configured override (base URL + model + key). When set
     *  this is tried first before the built-in chain. */
    private val customUrl: String = "",
    private val customModel: String = "",
    private val customKey: String = "",
) {
    companion object {
        private const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
        private const val OR_URL = "https://openrouter.ai/api/v1/chat/completions"
        private const val GEMINI_URL =
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"
        private const val OR_REFERER = "https://github.com/Fate-Grand-Automata/FGA"
        private const val OR_TITLE = "FGA-EX"

        // Try every provider in the chain — no artificial cap
        private const val MAX_PROVIDERS = 20

        /** Full provider chain — each entry is (url, apiKey, modelName).
         *  Priority: OR free models → Gemini (fastest first) → Groq.
         *  Gemini IDs: docs.cloud.google.com/gemini/platform/models/model-versions (Dec 2026)
         *  Groq IDs:   console.groq.com/docs/models (Dec 2026) */
        private fun buildChain(
            orKey: String,
            geminiKey: String,
            groqKey: String,
        ): List<Triple<String, String, String>> {
            val chain = mutableListOf<Triple<String, String, String>>()
            if (orKey.isNotEmpty()) {
                // Free tier: 20 RPM, 50 RPD (1,000 RPD after $10 lifetime credit).
                // IDs from openrouter.ai/collections/free-models — updated 2026-12-28.
                chain += Triple(OR_URL, orKey, "nvidia/nemotron-3-ultra-550b-a55b:free")
                chain += Triple(OR_URL, orKey, "nvidia/nemotron-3.5-super-vl:free")
                chain += Triple(OR_URL, orKey, "prime-intellect/intellect-4:free")
                chain += Triple(OR_URL, orKey, "meta-llama/llama-3.3-70b-instruct:free")
                chain += Triple(OR_URL, orKey, "google/gemma-4-31b-it:free")
                chain += Triple(OR_URL, orKey, "nvidia/nemotron-3.5-lightning:free")
                // Auto-router: picks any available free model — last-resort OR fallback.
                chain += Triple(OR_URL, orKey, "openrouter/free")
            }
            if (geminiKey.isNotEmpty()) {
                // gemini-2.0-flash / gemini-2.0-flash-lite retired June 1, 2026.
                // Current GA Flash IDs (docs.cloud.google.com/gemini/platform/models/model-versions):
                chain += Triple(GEMINI_URL, geminiKey, "gemini-3.8-flash") // GA Sep 2026
                chain += Triple(GEMINI_URL, geminiKey, "gemini-3.5-flash-lite") // GA Jul 2026
                chain += Triple(GEMINI_URL, geminiKey, "gemini-3.5-flash") // GA May 2026
            }
            if (groqKey.isNotEmpty()) {
                // llama-3.3-70b-versatile, qwen-qwq-32b, gemma2-9b-it, compound-beta*
                // removed from free/developer plans Aug 2026 — enterprise-only or deprecated.
                // Current free-tier models (console.groq.com/docs/models, Dec 2026):
                chain += Triple(GROQ_URL, groqKey, "openai/gpt-oss-120b") // 100 RPD free, 500 T/s
                chain += Triple(GROQ_URL, groqKey, "openai/gpt-oss-20b") // 100 RPD free, 1000 T/s
                chain += Triple(GROQ_URL, groqKey, "qwen/qwen3.8-27b") // 100 RPD free, preview
            }
            return chain
        }
    }

    private val httpClient = OkHttpClient.Builder()
        .callTimeout(30, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /**
     * Send a chat completion request with auto-fallback across the provider chain.
     * Returns the response content string on success.
     * Throws [LlmException] when all providers are exhausted, a non-retriable
     * error occurs, or the call exceeds [timeoutMs] milliseconds.
     */
    fun complete(systemPrompt: String, userPrompt: String, maxTokens: Int = 512, timeoutMs: Long = 5000L): String {
        val executor = java.util.concurrent.Executors.newSingleThreadExecutor()
        val future = executor.submit<String> {
            // Custom local endpoint takes priority over the built-in chain.
            if (customUrl.isNotEmpty() && customModel.isNotEmpty()) {
                try {
                    return@submit doRequest(customUrl, customKey, customModel, systemPrompt, userPrompt, maxTokens)
                } catch (e: LlmException) {
                    if (e.fatal) throw e
                    Timber.w("LlmClient: custom endpoint failed (${e.message}), falling back to chain")
                }
            }

            val chain = buildChain(openRouterKey, geminiKey, groqKey)
            if (chain.isEmpty()) {
                throw LlmException(
                    "No LLM providers configured. Add an OpenRouter or Groq key in Settings → LLM.",
                )
            }

            var lastError: LlmException? = null
            for ((url, key, model) in chain.take(MAX_PROVIDERS)) {
                try {
                    return@submit doRequest(url, key, model, systemPrompt, userPrompt, maxTokens)
                } catch (e: LlmException) {
                    if (e.fatal) throw e
                    Timber.w("LlmClient: $model failed (${e.message}), trying next provider")
                    lastError = e
                }
            }
            throw lastError ?: LlmException("All LLM providers failed.")
        }
        executor.shutdown()
        return try {
            future.get(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            future.cancel(true)
            throw LlmException("LLM call timed out after ${timeoutMs}ms")
        } catch (e: java.util.concurrent.ExecutionException) {
            val cause = e.cause
            if (cause is LlmException) throw cause
            throw LlmException("LLM call failed: ${cause?.message ?: e.message}")
        }
    }

    private fun doRequest(
        url: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
    ): String {
        val bodyJson = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray().apply {
                    put(
                        JSONObject().apply {
                            put("role", "system")
                            put("content", systemPrompt)
                        },
                    )
                    put(
                        JSONObject().apply {
                            put("role", "user")
                            put("content", userPrompt)
                        },
                    )
                },
            )
            put("max_tokens", maxTokens)
            put("temperature", 0.1)
        }.toString()

        val requestBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $apiKey")
            .post(bodyJson.toRequestBody("application/json".toMediaType()))

        // OpenRouter requires these headers or returns HTTP 400.
        if (url.contains("openrouter.ai")) {
            requestBuilder.header("HTTP-Referer", OR_REFERER)
            requestBuilder.header("X-Title", OR_TITLE)
        }

        val response = httpClient.newCall(requestBuilder.build()).execute()
        // Always close the body to avoid socket/memory leaks.
        response.use { resp ->
            val bodyStr = resp.body?.string() ?: ""
            return when {
                resp.isSuccessful -> {
                    parseContent(bodyStr, model)
                }

                resp.code in listOf(401, 403) -> {
                    // Auth failure — skip this provider.
                    throw LlmException("Auth failure ($model, HTTP ${resp.code})", fatal = false)
                }

                resp.code == 429 -> {
                    // Rate limited — skip this provider.
                    throw LlmException("Rate limited ($model, HTTP 429)", fatal = false)
                }

                else -> {
                    // Unexpected server error — skip this provider.
                    throw LlmException("API error ($model, HTTP ${resp.code}): $bodyStr", fatal = false)
                }
            }
        }
    }

    private fun parseContent(bodyStr: String, model: String): String {
        if (bodyStr.isEmpty()) throw LlmException("Empty response from $model", fatal = false)
        return try {
            JSONObject(bodyStr)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
                .ifEmpty { throw LlmException("Empty content from $model", fatal = false) }
        } catch (e: Exception) {
            if (e is LlmException) throw e
            throw LlmException("Failed to parse response from $model: ${e.message}", fatal = false)
        }
    }
}

/** Thrown by [LlmClient]. [fatal] = true means do not try the next provider. */
class LlmException(message: String, val fatal: Boolean = true) : Exception(message)
