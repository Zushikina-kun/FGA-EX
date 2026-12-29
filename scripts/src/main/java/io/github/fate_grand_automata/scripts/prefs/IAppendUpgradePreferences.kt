package io.github.fate_grand_automata.scripts.prefs

interface IAppendUpgradePreferences {
    /** Size 5. Index 0 = append 1. */
    val shouldUnlock: List<Boolean>

    /** Size 5. 0 means do not upgrade. */
    val upgradeTarget: List<Int>
}
