package io.github.fate_grand_automata.scripts

object GrailLevelTable {
    /** Natural max level by rarity (★). Uses the standard rarity-based caps. */
    val naturalMax: Map<Int, Int> = mapOf(
        1 to 60,
        2 to 65,
        3 to 70,
        4 to 80,
        5 to 90,
    )

    /** Each grail raises the cap by 2 levels. */
    const val LEVELS_PER_GRAIL = 2

    /** Servant Coins cost per grail above level 100. */
    const val COINS_PER_GRAIL_ABOVE_100 = 30

    /**
     * Current maximum grail level.
     * TODO: Raise MAX_GRAIL_LEVEL if JP increases the cap beyond 120.
     * As of JP 9th anniversary the cap is 120. When raised, update this constant and
     * regenerate the cost preview in the UI.
     */
    const val MAX_GRAIL_LEVEL = 120

    fun grailsNeeded(fromLevel: Int, toLevel: Int): Int = (toLevel - fromLevel) / LEVELS_PER_GRAIL

    fun coinsNeeded(fromLevel: Int, toLevel: Int): Int {
        if (toLevel <= 100) return 0
        val coinFrom = maxOf(fromLevel, 100)
        return grailsNeeded(coinFrom, toLevel) * COINS_PER_GRAIL_ABOVE_100
    }
}
