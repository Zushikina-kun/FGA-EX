package io.github.fate_grand_automata.scripts.locations

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import javax.inject.Inject

/**
 * True while a click location is still the unmeasured `Location(0, 0)` placeholder.
 * Handlers gate their taps on this so committing a dialog template PNG does not
 * accidentally activate taps aimed at the top-left corner of the game area.
 */
fun Location.isPlaceholder(): Boolean = x == 0 && y == 0

/**
 * Locations for the mid-battle AP-restore dialogs (Teapot and Storm Pod).
 *
 * All coordinates are expressed at 1440p against the game area's top-left origin.
 * See docs/agents/coordinates.md before measuring or modifying any value.
 *
 * Every Location and Region below is a placeholder — replace with real values
 * measured from a 1440p reference screenshot following CONTRIBUTING.md.
 */
class ConsumableLocations @Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) :
    IScriptAreaTransforms by scriptAreaTransforms {

    // --- Teapot dialog ---

    /**
     * Region to search for the teapot_dialog.png template.
     * TODO: measure from a 1440p reference screenshot of the Teapot AP-restore dialog.
     *       The dialog appears in the centre of the screen. This placeholder covers a wide
     *       centre band; refine to the exact dialog bounds once a screenshot is available.
     */
    // TODO: placeholder — replace
    val teapotDialogRegion: Region = Region(0, 400, 1280, 640).xFromCenter()

    /**
     * Tap location for the "Use" button on the Teapot dialog.
     * TODO: measure from a 1440p reference screenshot. Use button is on the right side of the dialog.
     *       Replace before committing teapot_dialog.png.
     */
    val teapotUseClick: Location = Location(0, 0) // TODO: placeholder

    /**
     * Tap location for the "Cancel/Skip" button on the Teapot dialog.
     * TODO: measure from a 1440p reference screenshot. Cancel button is on the left side of the dialog.
     *       Replace before committing teapot_dialog.png.
     */
    val teapotCancelClick: Location = Location(0, 0) // TODO: placeholder

    // --- Storm Pod dialog ---

    /**
     * Region to search for the storm_pod_dialog.png template.
     * TODO: measure from a 1440p reference screenshot of the Storm Pod AP-restore dialog.
     *       The dialog appears in the centre of the screen. This placeholder covers a wide
     *       centre band; refine to the exact dialog bounds once a screenshot is available.
     */
    // TODO: placeholder — replace
    val stormPodDialogRegion: Region = Region(0, 400, 1280, 640).xFromCenter()

    /**
     * Tap location for the "Use" button on the Storm Pod dialog.
     * TODO: measure from a 1440p reference screenshot. Use button is on the right side of the dialog.
     *       Replace before committing storm_pod_dialog.png.
     */
    val stormPodUseClick: Location = Location(0, 0) // TODO: placeholder

    /**
     * Tap location for the "Cancel/Skip" button on the Storm Pod dialog.
     * TODO: measure from a 1440p reference screenshot. Cancel button is on the left side of the dialog.
     *       Replace before committing storm_pod_dialog.png.
     */
    val stormPodCancelClick: Location = Location(0, 0) // TODO: placeholder
}
