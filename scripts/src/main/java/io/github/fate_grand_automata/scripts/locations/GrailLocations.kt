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
     * OK button in the "Execute Palingenesis?" confirmation dialog.
     * FGO uses the same standard confirmation dialog layout everywhere — OK button
     * is at the same position as skill confirmations (SkillLocations.confirmationDialogRegion)
     * and servant level confirmations (ServantLevelLocations.finalConfirmRegion).
     * Measured from multiple existing well-tested references: Region(321, 1125, 170, 100).xFromCenter()
     */
    val grailConfirmOkRegion: Region = Region(321, 1125, 170, 100).xFromCenter()

    /**
     * OCR region for the servant's current level cap after grailing.
     * From Palingenesis screenshot: the "102" on the right of "Lv.100/100 → Lv.100/102".
     * Image coords: x≈615–700, y≈133–172 → 1440p: x offset +179 to +380, y≈316–408.
     */
    val currentLevelCapRegion: Region = Region(179, 316, 200, 92).xFromCenter()

    /**
     * The top-left "Back to Enhancement" button shared by every enhancement-family screen
     * (Skill Upgrade, Append, Ascension and Palingenesis) — the same button the ascension
     * flow returns through. Measured from the Palingenesis screenshot (1079×607 image):
     * button at x≈75, y≈30 → 1440p centre-relative offset ≈ -1102, y ≈ 71.
     */
    val backToEnhancementClick: Location = Location(-1102, 71).xFromCenter()

    /**
     * "Not enough Holy Grails" error dialog region.
     * Uses the same standard insufficient-items dialog as servant leveling.
     * Reference: ServantLevelLocations.emptyEmberOrQPDialogRegion = Region(-113, 1086, 224, 76)
     * Widened slightly for the longer grail error text.
     */
    val insufficientGrailsRegion: Region = Region(-200, 1070, 400, 100).xFromCenter()

    /**
     * "Not enough Servant Coins" error dialog region (for grails above lv 100).
     * Same standard dialog layout.
     */
    val insufficientCoinsRegion: Region = Region(-200, 1070, 400, 100).xFromCenter()
}
