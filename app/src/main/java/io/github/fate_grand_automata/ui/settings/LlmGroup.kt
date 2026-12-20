package io.github.fate_grand_automata.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.ui.res.stringResource
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.EditTextPreference
import io.github.fate_grand_automata.ui.prefs.Preference

fun SettingsEntries.llmGroup(prefs: PrefsCore) {
    // ── Provider keys ──────────────────────────────────────────────────────
    item {
        prefs.llmOpenRouterKey.EditTextPreference(
            title = stringResource(R.string.p_llm_openrouter_key),
            icon = icon(Icons.Default.Key),
            summary = { it.ifBlank { "sk-or-v1-…" } },
        )
    }

    item {
        prefs.llmGeminiKey.EditTextPreference(
            title = stringResource(R.string.p_llm_gemini_key),
            icon = icon(Icons.Default.Key),
            summary = { it.ifBlank { "AQ.…" } },
        )
    }

    item {
        prefs.llmGroqKey.EditTextPreference(
            title = stringResource(R.string.p_llm_groq_key),
            icon = icon(Icons.Default.Key),
            summary = { it.ifBlank { "gsk_…" } },
        )
    }

    // ── Local LLM (Ollama / LM Studio / Jan) ───────────────────────────────
    item {
        prefs.llmCustomUrl.EditTextPreference(
            title = stringResource(R.string.p_llm_custom_url),
            icon = icon(Icons.Default.SmartToy),
            summary = { it.ifBlank { "http://192.168.1.x:11434/v1" } },
        )
    }

    item {
        prefs.llmCustomModel.EditTextPreference(
            title = stringResource(R.string.p_llm_custom_model),
            icon = icon(Icons.Default.SmartToy),
            summary = { it.ifBlank { "qwen3:7b" } },
        )
    }

    item {
        // The summary lambda is not composable, so the resource is resolved outside of it.
        val customKeyHint = stringResource(R.string.p_llm_custom_key_hint)

        prefs.llmCustomKey.EditTextPreference(
            title = stringResource(R.string.p_llm_custom_key),
            icon = icon(Icons.Default.Key),
            summary = { it.ifBlank { customKeyHint } },
        )
    }

    // ── Laplace / Chaldea integration ──────────────────────────────────────
    item {
        val laplaceHint = stringResource(R.string.p_laplace_url_hint)

        prefs.laplaceBaseUrl.EditTextPreference(
            title = stringResource(R.string.p_laplace_url),
            icon = icon(Icons.Default.Link),
            summary = { it.ifBlank { laplaceHint } },
        )
    }

    item {
        // Placeholder — full implementation requires Laplace API documentation.
        // See app/llm/LaplaceService.kt.
        Preference(
            title = stringResource(R.string.p_laplace_fetch_team),
            icon = icon(Icons.Default.Link),
            summary = "Not yet implemented",
            enabled = false,
        )
    }
}
