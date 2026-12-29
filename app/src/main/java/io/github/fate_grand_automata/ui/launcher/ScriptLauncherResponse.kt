package io.github.fate_grand_automata.ui.launcher

sealed class ScriptLauncherResponse {
    data object Cancel : ScriptLauncherResponse()
    data class FP(val limit: Int?) : ScriptLauncherResponse()
    data class Lottery(val giftBox: GiftBox?) : ScriptLauncherResponse()

    data class GiftBox(val maxGoldEmberStackSize: Int, val maxGoldEmberTotalCount: Int) : ScriptLauncherResponse()

    data class CEBomb(val targetRarity: Int) : ScriptLauncherResponse()
    data object SupportImageMaker : ScriptLauncherResponse()
    data object Battle : ScriptLauncherResponse()

    data object ServantEnhancement : ScriptLauncherResponse()

    /**
     * Starts the skill upgrade with the levels chosen in the launcher.
     *
     * @param targetLevels one per skill, in skill order
     */
    data class Skill(val targetLevels: List<Int>) : ScriptLauncherResponse()

    /**
     * Starts the append skill upgrade with the unlock/level settings from the launcher.
     *
     * @param shouldUnlock size 5, index 0 = append 1
     * @param upgradeTargets size 5, 0 means do not upgrade
     */
    data class AppendUpgrade(val shouldUnlock: List<Boolean>, val upgradeTargets: List<Int>) : ScriptLauncherResponse()

    /**
     * Starts grailing the selected servant to the configured target level.
     */
    data class Grail(val targetLevel: Int, val servantRarity: Int) : ScriptLauncherResponse()
}

class ScriptLauncherResponseBuilder(val canBuild: () -> Boolean, val build: () -> ScriptLauncherResponse)
