package io.github.fate_grand_automata.scripts.locations

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import javax.inject.Inject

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
     *       Expected to be a wide center region covering the dialog body, e.g. Region(0, 600, 800, 400).xFromCenter()
     */
    val teapotDialogRegion: Region = Region(0, 0, 100, 100) // TODO: placeholder — replace

    /**
     * Tap location for the "Use" button on the Teapot dialog.
     * TODO: measure from a 1440p reference screenshot. The Use button is typically on the right side of the dialog.
     */
    val teapotUseClick: Location = Location(0, 0) // TODO: placeholder — replace

    /**
     * Tap location for the "Cancel/Skip" button on the Teapot dialog.
     * TODO: measure from a 1440p reference screenshot. The Cancel button is typically on the left side of the dialog.
     */
    val teapotCancelClick: Location = Location(0, 0) // TODO: placeholder — replace

    // --- Storm Pod dialog ---

    /**
     * Region to search for the storm_pod_dialog.png template.
     * TODO: measure from a 1440p reference screenshot of the Storm Pod AP-restore dialog.
     *       Expected to be a wide center region covering the dialog body.
     */
    val stormPodDialogRegion: Region = Region(0, 0, 100, 100) // TODO: placeholder — replace

    /**
     * Tap location for the "Use" button on the Storm Pod dialog.
     * TODO: measure from a 1440p reference screenshot. The Use button is typically on the right side of the dialog.
     */
    val stormPodUseClick: Location = Location(0, 0) // TODO: placeholder — replace

    /**
     * Tap location for the "Cancel/Skip" button on the Storm Pod dialog.
     * TODO: measure from a 1440p reference screenshot. The Cancel button is typically on the left side of the dialog.
     */
    val stormPodCancelClick: Location = Location(0, 0) // TODO: placeholder — replace
}
