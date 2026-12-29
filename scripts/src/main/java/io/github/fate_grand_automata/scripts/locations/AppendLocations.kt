package io.github.fate_grand_automata.scripts.locations

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Locations on the Append Skill Enhancement screen.
 * All coordinate properties are TODO placeholders — measure from a 1440p device screenshot
 * before shipping (see docs/agents/coordinates.md).
 */
@ScriptScope
class AppendLocations @Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) :
    IScriptAreaTransforms by scriptAreaTransforms {

    /**
     * Select append slot N (1–5). JP only for 4 and 5.
     * TODO: Measure at 1440p — spaced horizontally on the Append Enhancement screen.
     */
    fun appendLocation(appendNumber: Int): Location = TODO("Measure at 1440p")

    /**
     * The "Lv. N/10" label for append slot N — OCR target.
     * TODO: Measure at 1440p — same label format as skills but on the append screen.
     */
    fun appendLevelRegion(appendNumber: Int): Region = TODO("Measure at 1440p")

    /**
     * The region containing the coin unlock button on the Append Enhancement screen.
     * TODO: Measure at 1440p — the unlock button showing the Servant Coin cost.
     */
    val unlockButtonRegion: Region = TODO("Measure at 1440p")

    /**
     * The OK button inside the unlock confirmation dialog.
     * TODO: Measure at 1440p — appears after tapping the unlock button.
     */
    val unlockOkButtonRegion: Region = TODO("Measure at 1440p")

    /**
     * Insufficient Servant Coins warning region (above append icons).
     * TODO: Measure at 1440p — same layout pattern as skill QP warning.
     */
    val insufficientCoinsRegion: Region = TODO("Measure at 1440p")

    /**
     * Insufficient QP warning region.
     * TODO: Measure at 1440p — QP insufficient warning on the append screen.
     */
    val insufficientQpRegion: Region = TODO("Measure at 1440p")

    /**
     * Insufficient materials warning region.
     * TODO: Measure at 1440p — materials insufficient warning on the append screen.
     */
    val insufficientMaterialsRegion: Region = TODO("Measure at 1440p")

    /**
     * OK button for the level-up confirmation dialog.
     * TODO: Measure at 1440p — the confirmation dialog OK button for a level-up enhancement.
     */
    val confirmationDialogRegion: Region = TODO("Measure at 1440p")
}
