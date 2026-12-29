package io.github.fate_grand_automata.scripts.locations

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Locations on the Palingenesis (Grail) Enhancement screen.
 * All coordinate properties are TODO placeholders — measure from a 1440p device screenshot
 * before shipping (see docs/agents/coordinates.md).
 */
@ScriptScope
class GrailLocations @Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) :
    IScriptAreaTransforms by scriptAreaTransforms {

    /**
     * Tap this to initiate one grail enhancement.
     * TODO: Measure at 1440p — the main "Palingenesis" enhance button on the grail screen.
     */
    val grailEnhanceClick: Location = TODO("Measure at 1440p")

    /**
     * OK button in the "Execute grail?" confirmation dialog.
     * TODO: Measure at 1440p — the button that confirms one grail execution.
     */
    val grailConfirmOkRegion: Region = TODO("Measure at 1440p")

    /**
     * OCR region for the servant's current level cap (e.g. "90", "92").
     * TODO: Measure at 1440p — the number showing the servant's current max level.
     */
    val currentLevelCapRegion: Region = TODO("Measure at 1440p")

    /**
     * "Not enough Holy Grails" error dialog region.
     * TODO: Measure at 1440p — region containing the insufficient grails error.
     */
    val insufficientGrailsRegion: Region = TODO("Measure at 1440p")

    /**
     * "Not enough Servant Coins" error dialog region.
     * TODO: Measure at 1440p — region containing the insufficient coins error (for grails above lv 100).
     */
    val insufficientCoinsRegion: Region = TODO("Measure at 1440p")
}
