package io.github.fate_grand_automata.prefs.core

class GrailPrefsCore(maker: PrefMaker) {
    /** Rarity of the servant being grailed (1–5; EX counts as 5). Default 5. */
    val servantRarity = maker.int("grail_servant_rarity", default = 5)

    /**
     * Target grail level. Valid range: naturalMax+2 to MAX_GRAIL_LEVEL (step 2).
     * Default: 100 (a common first grail target, reached from lv 90 by one grail for a 5★ servant).
     */
    val grailTargetLevel = maker.int("grail_target_level", default = 100)
}
