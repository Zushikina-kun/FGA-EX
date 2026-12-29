package io.github.fate_grand_automata.scripts

import io.github.lib_automata.Region

/**
 * Supplies calibrated NP gauge scan regions in script space (1440p).
 *
 * When [calibratedRegion] returns a non-null [Region] for a slot, [NpGaugeTracker] uses
 * it in place of the hardcoded reference coordinates from [BattleScreenLocations]. When it
 * returns null the tracker falls back to the hardcoded coords.
 *
 * The interface lives in the pure-JVM `scripts` module; the Android-side implementation
 * in `app/di` reads [CalibrationData] and converts raw device-pixel rectangles to script
 * space using [Scale] and [GameAreaManager]. A no-op implementation (always null) is used
 * when calibration has not been run.
 */
interface INpGaugeCalibration {
    /**
     * Returns the calibrated scan region for the given slot index (0=A, 1=B, 2=C),
     * or null when calibration data is absent or the slot index is out of range.
     */
    fun calibratedRegion(slotIndex: Int): Region?
}

/** Default implementation: always returns null (use hardcoded fallback coords). */
object NoCalibration : INpGaugeCalibration {
    override fun calibratedRegion(slotIndex: Int): Region? = null
}
