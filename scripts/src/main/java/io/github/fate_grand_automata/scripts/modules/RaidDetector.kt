package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Detects whether the current battle is a raid battle and handles the end-of-raid reward screen.
 * All image checks are wrapped in try/catch — returns false/null on any error so placeholder
 * coordinates cannot crash the script.
 */
@ScriptScope
class RaidDetector @Inject constructor(api: IFgoAutomataApi) : IFgoAutomataApi by api {

    private var _isRaidMode = false

    /** True after [detect] has confirmed this is a raid battle. */
    val isRaidMode: Boolean get() = _isRaidMode

    /**
     * Called once at the start of each wave's battle phase.
     * Checks for the raid HP bar or raid banner image on the battle screen.
     * Wraps all image checks in try/catch — false on any error so placeholder
     * coordinates cannot crash the script.
     */
    fun detect() {
        if (!prefs.selectedBattleConfig.autoDetectRaidMode) {
            _isRaidMode = false
            return
        }
        _isRaidMode = try {
            useSameSnapIn {
                (
                    try {
                        images[Images.RaidHpBar] in locations.battle.raidHpBarRegion
                    } catch (e: Exception) {
                        false
                    }
                    ) || (
                    try {
                        images[Images.RaidBanner] in locations.battle.raidBannerRegion
                    } catch (e: Exception) {
                        false
                    }
                    )
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Returns true when the community has defeated the raid boss while the player
     * is still in battle. Wraps in try/catch — false on any error.
     */
    fun isEndOfRaidRewardScreen(): Boolean = try {
        images[Images.RaidEndReward] in locations.battle.raidEndRewardCloseRegion
    } catch (e: Exception) {
        false
    }
}
