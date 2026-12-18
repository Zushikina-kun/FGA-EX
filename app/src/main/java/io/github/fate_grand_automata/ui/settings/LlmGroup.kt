package io.github.fate_grand_automata.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.ui.res.stringResource
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.EditTextPreference

fun SettingsEntries.llmGroup(prefs: PrefsCore) {
    item {
        prefs.llmBaseUrl.EditTextPreference(
            title = stringResource(R.string.p_llm_base_url),
            icon = icon(Icons.Default.SmartToy),
        )
    }

    item {
        prefs.llmApiKey.EditTextPreference(
            title = stringResource(R.string.p_llm_api_key),
            icon = icon(Icons.Default.SmartToy),
        )
    }

    item {
        prefs.llmModelName.EditTextPreference(
            title = stringResource(R.string.p_llm_model_name),
            icon = icon(Icons.Default.SmartToy),
        )
    }
}
