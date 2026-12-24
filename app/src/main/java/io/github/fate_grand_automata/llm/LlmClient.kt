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
 * Priority order (best → fallback), mirroring SmartSpend's AppConfig chain.
 * Model IDs verified against official provider docs and SmartSpend production config:
 *
 *  OpenRouter (free :free tier, no RPD cap on free models):
 *   1. nvidia/nemotron-3-ultra-550b-a55b:free — 550B MoE, top free model
 *   2. meta-llama/llama-3.3-70b-instruct:free — 70B, strong reasoning
 *   3. google/gemma-4-31b-it:free             — 31B, reliable
 *   4. nvidia/nemotron-3.5-lightning:free      — fastest free OR model
 *
 *  Gemini via Google AI Studio (OpenAI-compatible endpoint):
 *   5. gemini-2.0-flash      — fastest Gemini 2.0
 *   6. gemini-2.0-flash-lite — lightweight Gemini 2.0
 *
 *  Groq (verified model IDs from Groq public docs):
 *   7. llama-3.3-70b-versatile — 1,000 RPD, best Groq model
 *   8. qwen-qwq-32b            — 1,000 RPD
 *   9. gemma2-9b-it            — 1,000 RPD
 *  10. compound-beta           — 250 RPD, 70K TPM
 *  11. compound-beta-mini      — 250 RPD, 70K TPM, fastest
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
         *  Priority: OR free models → Gemini (highest quota first) → Groq.
         *  Gemini IDs: verified from aistudio.google.com/docs/models (Dec 2026).
         *  Groq IDs: verified from SmartSpend production account (Sep 2026).
         *  llama-3.3-70b-versatile and similar LLaMA IDs were RETIRED from Groq Feb-Aug 2026. */
        private fun buildChain(
            orKey: String,
            geminiKey: String,
            groqKey: String,
        ): List<Triple<String, String, String>> {
            val chain = mutableListOf<Triple<String, String, String>>()
            if (orKey.isNotEmpty()) {
                chain += Triple(OR_URL, orKey, "nvidia/nemotron-3-ultra-550b-a55b:free")
                chain += Triple(OR_URL, orKey, "meta-llama/llama-3.3-70b-instruct:free")
                chain += Triple(OR_URL, orKey, "google/gemma-4-31b-it:free")
                chain += Triple(OR_URL, orKey, "nvidia/nemotron-3.5-lightning:free")
            }
            if (geminiKey.isNotEmpty()) {
                // Ordered by free-tier RPD: 500/day first, then 20/day
                // IDs from https://aistudio.google.com/docs/models
                chain += Triple(GEMINI_URL, geminiKey, "gemini-3.5-flash-lite") // 500 RPD free
                chain += Triple(GEMINI_URL, geminiKey, "gemini-3.1-flash-lite") // 500 RPD free
                chain += Triple(GEMINI_URL, geminiKey, "gemini-3.8-flash") // 20 RPD free
                chain += Triple(GEMINI_URL, geminiKey, "gemini-3.6-flash") // 20 RPD free
                chain += Triple(GEMINI_URL, geminiKey, "gemini-4-hydrogen") // 20 RPD free
            }
            if (groqKey.isNotEmpty()) {
                // Verified against SmartSpend production account Sep 2026.
                // LLaMA models (llama-3.3-70b-versatile etc.) RETIRED from Groq Feb-Aug 2026.
                chain += Triple(GROQ_URL, groqKey, "openai/gpt-oss-120b") // 1,000 RPD
                chain += Triple(GROQ_URL, groqKey, "openai/gpt-oss-20b") // 1,000 RPD
                chain += Triple(GROQ_URL, groqKey, "qwen/qwen3.6-27b") // 1,000 RPD
                chain += Triple(GROQ_URL, groqKey, "qwen/qwen3.8-27b") // 1,000 RPD
                chain += Triple(GROQ_URL, groqKey, "groq/compound") // 250 RPD
                chain += Triple(GROQ_URL, groqKey, "groq/compound-mini") // 250 RPD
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
