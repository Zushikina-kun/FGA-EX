package io.github.fate_grand_automata.scripts.entrypoints

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.enums.ScriptModeEnum
import io.github.fate_grand_automata.scripts.modules.AutoAppendSetup
import io.github.fate_grand_automata.scripts.modules.AutoSkillSetup
import io.github.fate_grand_automata.scripts.modules.EnhancementScreen
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class AutoDetect @Inject constructor(
    api: IFgoAutomataApi,
    private val autoSkillSetup: AutoSkillSetup,
    private val autoAppendSetup: AutoAppendSetup,
    private val enhancementScreen: EnhancementScreen,
) : IFgoAutomataApi by api {
    fun get(): ScriptModeEnum {
        val mode = useSameSnapIn { detectMode() }

        if (mode == ScriptModeEnum.Skill) {
            autoSkillSetup.readSkillScreen()
        }

        if (mode == ScriptModeEnum.AppendUpgrade) {
            autoAppendSetup.readAppendScreen()
        }

        return mode
    }

    private fun detectMode(): ScriptModeEnum {
        val emberSearchRegion = locations.scriptArea.let {
            it.copy(width = it.width / 3)
        }

        return when {
            images[Images.FriendSummon] in locations.fp.summonCheck ||
                findImage(locations.fp.continueSummonRegion, Images.FPSummonContinue) ||
                images[Images.FriendSummon] in locations.fp.initialSummonCheck ->
                ScriptModeEnum.FP

            images[Images.LotteryBoxFinished] in locations.lottery.checkRegion ||
                images[Images.LotteryBoxFinished] in locations.lottery.finishedRegion ->
                ScriptModeEnum.Lottery

            listOf(images[Images.GoldXP], images[Images.SilverXP], images[Images.Gold5StarXP]) in emberSearchRegion ->
                ScriptModeEnum.PresentBox

            locations.support.confirmSetupButtonRegion.exists(
                images[Images.SupportConfirmSetupButton],
                similarity = 0.75,
            ) ->
                ScriptModeEnum.SupportImageMaker

            // Append check BEFORE skill check — both use enhancementBannerRegion
            images[Images.AppendMenuBanner] in locations.enhancementBannerRegion ->
                ScriptModeEnum.AppendUpgrade

            enhancementScreen.isSkillEnhancementMenu() ->
                ScriptModeEnum.Skill

            // Grail check before ServantLevel — both check enhancementBannerRegion
            locations.enhancementBannerRegion.exists(images[Images.ServantGrailBanner], similarity = 0.8) ->
                ScriptModeEnum.Grail

            mapOf(
                images[Images.ServantAutoSelect] to locations.servant.servantAutoSelectRegion,
                images[Images.ServantAutoSelectOff] to locations.servant.servantAutoSelectRegion,
                images[Images.ServantAscensionBanner] to locations.enhancementBannerRegion,
            ).exists() ->
                ScriptModeEnum.ServantLevel

            enhancementScreen.isNothingSelected() ->
                ScriptModeEnum.CEBomb

            else -> ScriptModeEnum.Battle
        }
    }
}
