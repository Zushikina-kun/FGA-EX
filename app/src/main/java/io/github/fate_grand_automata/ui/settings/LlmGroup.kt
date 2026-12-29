package io.github.fate_grand_automata.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.res.stringResource
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.EditTextPreference
import io.github.fate_grand_automata.ui.prefs.Preference

fun SettingsEntries.llmGroup(prefs: PrefsCore, laplaceVm: LaplaceViewModel) {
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
        // "Fetch Team Comp" — entry point for the Chaldea/Laplace team-fetch feature.
        // Real fetch requires a quest ID; this is a placeholder until a quest-ID input
        // flow is implemented.
        Preference(
            title = stringResource(R.string.p_laplace_fetch_team),
            icon = icon(Icons.Default.Link),
            summary = "Requires quest ID — select a quest in a battle config to populate",
            enabled = false,
        )
    }

    item {
        // "Test connection" — calls fetchQuestInfo with a known JP quest ID on IO thread
        // and shows a Toast with the result.
        val testState = laplaceVm.testState.collectAsState().value
        val summary = when (testState) {
            is LaplaceViewModel.TestState.Idle ->
                stringResource(R.string.p_laplace_test_connection)

            is LaplaceViewModel.TestState.Working ->
                stringResource(R.string.p_laplace_test_connection) + "…"

            is LaplaceViewModel.TestState.Success ->
                stringResource(R.string.p_laplace_test_success, testState.questName)

            is LaplaceViewModel.TestState.Failure ->
                stringResource(R.string.p_laplace_test_failed, testState.detail)
        }
        Preference(
            title = stringResource(R.string.p_laplace_test_connection),
            icon = icon(Icons.Default.Link),
            summary = summary,
            enabled = testState !is LaplaceViewModel.TestState.Working,
            onClick = { laplaceVm.testConnection() },
        )
    }
}
