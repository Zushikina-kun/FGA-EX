package io.github.fate_grand_automata.di.script

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import io.github.fate_grand_automata.scripts.ISessionContext
import io.github.fate_grand_automata.scripts.entrypoints.AutoBattle
import io.github.fate_grand_automata.scripts.entrypoints.AutoCEBomb
import io.github.fate_grand_automata.scripts.entrypoints.AutoDetect
import io.github.fate_grand_automata.scripts.entrypoints.AutoFriendGacha
import io.github.fate_grand_automata.scripts.entrypoints.AutoGiftBox
import io.github.fate_grand_automata.scripts.entrypoints.AutoGrail
import io.github.fate_grand_automata.scripts.entrypoints.AutoLevelAppend
import io.github.fate_grand_automata.scripts.entrypoints.AutoLottery
import io.github.fate_grand_automata.scripts.entrypoints.AutoServantLevel
import io.github.fate_grand_automata.scripts.entrypoints.AutoSkillUpgrade
import io.github.fate_grand_automata.scripts.entrypoints.SupportImageMaker
import io.github.fate_grand_automata.scripts.models.AppendUpgradeState
import io.github.fate_grand_automata.scripts.models.SkillUpgradeState
import io.github.lib_automata.OcrService
import io.github.lib_automata.ScreenshotManager

@EntryPoint
@InstallIn(ScriptComponent::class)
interface ScriptEntryPoint {
    fun battle(): AutoBattle
    fun fp(): AutoFriendGacha
    fun giftBox(): AutoGiftBox
    fun lottery(): AutoLottery
    fun supportImageMaker(): SupportImageMaker
    fun ceBomb(): AutoCEBomb

    fun servantLevel(): AutoServantLevel

    fun skill(): AutoSkillUpgrade

    fun appendUpgrade(): AutoLevelAppend

    fun grail(): AutoGrail

    fun autoDetect(): AutoDetect

    /** Shared by auto-detection, the skill launcher and [AutoSkillUpgrade] within one run. */
    fun skillUpgradeState(): SkillUpgradeState

    /** Shared by auto-detection, the append launcher and [AutoLevelAppend] within one run. */
    fun appendUpgradeState(): AppendUpgradeState

    /** Exposed so [ScriptComponent]'s OCR engine can be released when the run ends. */
    fun ocrService(): OcrService

    /** Exposed so [ScriptComponent]'s cached screenshot can be released when the run ends. */
    fun screenshotManager(): ScreenshotManager

    /** Exposed so [ScriptComponent]'s [ISessionContext] background coroutine can be cancelled when the run ends. */
    fun sessionContext(): ISessionContext
}
