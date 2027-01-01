package io.github.fate_grand_automata.scripts.locations

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import javax.inject.Inject

/**
 * Coordinates for the CE Bomb maker (CE Enhancement) screen.
 *
 * All values are at **1440p** with origin at the game-area top-left.
 * Use [IScriptAreaTransforms] helpers (xFromCenter, xFromRight, yFromBottom) for
 * aspect-ratio-independent placement.
 *
 * Every coordinate is marked TODO: calibrate — real device screenshots are needed to pin them.
 */
class CEBombLocations @Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) :
    IScriptAreaTransforms by scriptAreaTransforms {

    /**
     * Region to detect that the CE enhancement slot is empty (no CE selected).
     * TODO: calibrate with device screenshot
     */
    val ceEnhanceEmptySlotRegion: Region
        get() = Region(-200, 400, 400, 300).xFromCenter()

    /**
     * Region covering the full 4-row × 7-column CE grid on the selection screen.
     * TODO: calibrate with device screenshot
     */
    val ceGridRegion: Region
        get() = Region(-920, 300, 1840, 1100).xFromCenter()

    /**
     * Location of the CE cell at (row, col) in the 4×7 grid.
     * Row 0 is the top row; col 0 is the leftmost column.
     * TODO: calibrate with device screenshot
     */
    fun ceGridCellLocation(row: Int, col: Int): Location {
        // Approximate grid origin and step sizes — TODO: calibrate
        val gridLeft = -920 + 130 // left edge of first CE + half cell
        val gridTop = 300 + 145 // top edge of first row + half cell
        val stepX = 265
        val stepY = 270
        return Location(gridLeft + col * stepX, gridTop + row * stepY).xFromCenter()
    }

    /**
     * Location of the Sort button on the CE selection screen.
     * TODO: calibrate with device screenshot
     */
    val ceSortButtonLocation: Location
        get() = Location(-300, 200).xFromCenter() // TODO: calibrate

    /**
     * Location of the Filter button on the CE selection screen.
     * TODO: calibrate with device screenshot
     */
    val ceFilterButtonLocation: Location
        get() = Location(300, 200).xFromCenter() // TODO: calibrate

    /**
     * Location of the Auto Select (fodder) button on the CE enhancement material selection screen.
     * TODO: calibrate with device screenshot
     */
    val ceAutoSelectFodderLocation: Location
        get() = Location(0, 230).xFromCenter() // TODO: calibrate

    /**
     * Region of the auto-fill toggle on the CE enhancement material selection screen.
     * TODO: calibrate with device screenshot
     */
    val ceAutoFillToggleRegion: Region
        get() = Region(-150, 1180, 300, 90).xFromCenter() // TODO: calibrate

    /**
     * Location of the Enhance confirm button.
     * TODO: calibrate with device screenshot
     */
    val ceEnhanceConfirmLocation: Location
        get() = Location(300, 1300).xFromCenter() // TODO: calibrate

    /**
     * Location of the "Smart Sort" sort option in the sort dialog.
     * TODO: calibrate with device screenshot
     */
    val ceSortSmartSortLocation: Location
        get() = Location(-400, 500).xFromCenter() // TODO: calibrate

    /**
     * Location of the "Sort by Level" sort option in the sort dialog.
     * TODO: calibrate with device screenshot
     */
    val ceSortByLevelLocation: Location
        get() = Location(-400, 700).xFromCenter() // TODO: calibrate

    /**
     * Location of the rarity filter checkbox for the given star count (1–5).
     * TODO: calibrate with device screenshot
     */
    fun ceFilterRarityLocation(rarity: Int): Location {
        // Rarity filters are laid out in a horizontal row; TODO: calibrate x offsets
        val baseX = -600
        val stepX = 200
        return Location(baseX + (rarity - 1) * stepX, 400).xFromCenter() // TODO: calibrate
    }
}
