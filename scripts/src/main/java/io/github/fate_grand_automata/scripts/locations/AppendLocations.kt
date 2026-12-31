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

    // Coordinates measured from a 16:9 device screenshot (1079×607 image → 1280×720 game area).
    // Stored at 1440p per coordinate system convention (see docs/agents/coordinates.md).
    // Scale factor: image_px × (1280/1079) × 2 = image_px × 2.374 for Y.
    // X expressed relative to center via xFromCenter(): offset = (img_x - 539.5) × 2.374.

    /**
     * Tap to select append slot N (1–5). JP only for slots 4 and 5.
     * Five icons in a row at y≈376 (1440p). X offsets from center:
     * slot 1≈-831, slot 2≈-451, slot 3≈-71, slot 4≈+311, slot 5≈+690
     * Measured from the Append Skill screen showing 5 locked append icons in a row.
     */
    fun appendLocation(appendNumber: Int): Location {
        val xOffsets = listOf(-831, -451, -71, 311, 690)
        val offset = xOffsets.getOrElse(appendNumber - 1) { xOffsets.last() }
        return Location(offset, 376).xFromCenter()
    }

    /**
     * OCR region for "Lv. N/10" label for append slot N.
     * Located below each append icon at y≈440 (1440p), 120px wide × 40px tall each.
     */
    fun appendLevelRegion(appendNumber: Int): Region {
        val xOffsets = listOf(-831, -451, -71, 311, 690)
        val cx = xOffsets.getOrElse(appendNumber - 1) { xOffsets.last() }
        return Region(cx - 60, 440, 120, 40).xFromCenter()
    }

    /**
     * The "Unlock" button at bottom-right of the Append Skill screen.
     * Measured from screenshot (slot 5 selected): Unlock pill center x≈1004, y≈557 (image).
     * 1440p xFromRight: (1079-1004)×2.374 ≈ 178px from right edge, y≈1322.
     */
    val unlockButtonRegion: Region = Region(-230, 1280, 200, 90).xFromRight()

    /**
     * OK button inside the unlock confirmation dialog (appears after tapping Unlock).
     * Confirmation dialogs in FGA-EN typically centre-screen, OK button bottom-right.
     * Estimated at 1440p centre-screen lower quadrant; refine from a confirmation screenshot.
     */
    val unlockOkButtonRegion: Region = Region(100, 1100, 300, 100).xFromCenter()

    /**
     * Insufficient Servant Coins warning region.
     * Warning text appears above the items panel (y≈490–540 image → 1440p y≈1163–1282).
     */
    val insufficientCoinsRegion: Region = Region(-600, 1160, 1200, 130).xFromCenter()

    /**
     * Insufficient QP warning region (same vertical band as coins warning).
     */
    val insufficientQpRegion: Region = Region(-600, 1160, 1200, 130).xFromCenter()

    /**
     * Insufficient materials warning region.
     */
    val insufficientMaterialsRegion: Region = Region(-600, 1160, 1200, 130).xFromCenter()

    /**
     * OK button for the level-up confirmation dialog after tapping Enhance.
     * Shares the same layout as skill-upgrade confirmation; estimated centre-screen.
     */
    val confirmationDialogRegion: Region = Region(100, 1100, 300, 100).xFromCenter()
}
