package io.github.fate_grand_automata.prefs

import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.prefs.ICEBombPreferences

internal class CEBombPrefs(private val prefsCore: PrefsCore) : ICEBombPreferences {
    override val targetRarity: Int get() = prefsCore.ceBombTargetRarity.get()

    override val fodderRarities: Set<Int>
        get() {
            val raw = prefsCore.ceBombFodderRarities.get()
            // If nothing saved yet, default to rarities 1 and 2
            return if (raw.isEmpty()) {
                setOf(1, 2)
            } else {
                raw.mapNotNull { it.toIntOrNull() }.toSet()
            }
        }

    override val skipAutoLock: Boolean get() = prefsCore.ceBombSkipAutoLock.get()
    override val skipSortSetup: Boolean get() = prefsCore.ceBombSkipSortSetup.get()
    override val skipFilterSetup: Boolean get() = prefsCore.ceBombSkipFilterSetup.get()
}
