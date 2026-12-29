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

    // Coordinates measured from a 16:9 device screenshot (1079×607 image → 1280×720 game area).
    // Stored at 1440p per coordinate system convention (see docs/agents/coordinates.md).
    // Scale: image_px × (1280/1079) × 2 ≈ image_px × 2.374.
    // X offsets via xFromCenter(): (img_x - 539.5) × 2.374.

    /**
     * The "Enhance" button that initiates one Palingenesis grail.
     * Bottom-right of screen. Measured from Palingenesis screenshot: x≈1000, y≈555 (image).
     * 1440p: xFromRight ~300px from right edge, y≈1317.
     */
    val grailEnhanceClick: Location = Location(-300, 1317).xFromRight()

    /**
     * OK / confirm button in the "Execute Palingenesis?" confirmation dialog.
     * This dialog is centre-screen with OK on the right side.
     * Estimated at 1440p centre-lower area; refine from a confirmation dialog screenshot.
     */
    val grailConfirmOkRegion: Region = Region(50, 1050, 350, 120).xFromCenter()

    /**
     * OCR region for the servant's current level cap after grailing.
     * From Palingenesis screenshot: the "102" on the right of "Lv.100/100 → Lv.100/102".
     * Image coords: x≈615–700, y≈133–172 → 1440p: x offset +179 to +380, y≈316–408.
     */
    val currentLevelCapRegion: Region = Region(179, 316, 200, 92).xFromCenter()

    /**
     * "Not enough Holy Grails" error dialog region.
     * Appears in the items panel area, centre-lower screen.
     */
    val insufficientGrailsRegion: Region = Region(-600, 1050, 1200, 130).xFromCenter()

    /**
     * "Not enough Servant Coins" error dialog region (for grails above lv 100).
     */
    val insufficientCoinsRegion: Region = Region(-600, 1050, 1200, 130).xFromCenter()
}
