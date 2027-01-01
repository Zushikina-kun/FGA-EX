package io.github.fate_grand_automata.scripts.prefs

interface ICEBombPreferences {
    val targetRarity: Int
    val fodderRarities: Set<Int>
    val skipAutoLock: Boolean
    val skipSortSetup: Boolean
    val skipFilterSetup: Boolean
}
