package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.enums.SupportSelectionModeEnum
import io.github.fate_grand_automata.scripts.prefs.ISupportPreferences
import io.github.fate_grand_automata.scripts.supportSelection.ManualSupportSelection
import io.github.fate_grand_automata.scripts.supportSelection.PreferredSupportSelection
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class Support @Inject constructor(
    private val decider: SupportModeDecider,
    private val loop: SupportSelectionLoop,
    private val supportPrefs: ISupportPreferences,
    private val preferredSupportSelection: PreferredSupportSelection,
) {
    companion object {
        const val SUPPORT_REGION_TOOL_SIMILARITY = 0.75
    }

    fun selectSupport(selectionMode: SupportSelectionModeEnum = supportPrefs.selectionMode) {
        val provider = decider.decide(selectionMode)

        if (!loop.select(provider)) {
            // If MLB was required, mlbFallback is enabled, and we used the preferred provider,
            // retry once without the MLB filter before falling back to the configured fallback.
            if (supportPrefs.mlb && supportPrefs.mlbFallback && provider === preferredSupportSelection) {
                preferredSupportSelection.mlbFallbackMode = true
                try {
                    // preferMinNpLevel is intentionally enforced during the MLB fallback retry — both filters apply.
                    if (loop.select(provider)) return
                } finally {
                    preferredSupportSelection.mlbFallbackMode = false
                }
            }

            val fallback = decider.decide(supportPrefs.fallbackTo)

            if (!loop.select(fallback)) {
                // give up
                ManualSupportSelection.select()
            }
        }
    }
}
