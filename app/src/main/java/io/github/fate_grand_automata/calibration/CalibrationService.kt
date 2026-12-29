package io.github.fate_grand_automata.calibration

// Option B calibration stubs. estimateNpGaugePercent() and detectEnemyClass() return null
// until NP gauge coordinates are captured per docs/TODO-EX.md calibration checklist.

import android.content.Context
import android.graphics.Rect
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.scripts.enums.EnemyClass
import io.github.fate_grand_automata.scripts.models.FieldSlot
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reference NP gauge regions at 720p.
 * These are the scan strips for servant slots A, B, C on a 1280×720 screen.
 */
private val REF_NP_GAUGE_A = Rect(90, 622, 230, 640)
private val REF_NP_GAUGE_B = Rect(300, 622, 440, 640)
private val REF_NP_GAUGE_C = Rect(510, 622, 650, 640)

/** Reference 720p width used for scaling. */
private const val REF_WIDTH = 1280f
private const val REF_HEIGHT = 720f

/** Reference enemy tap regions at 720p (centre of each of the three enemy slots). */
private val REF_ENEMY_1 = Rect(100, 170, 300, 310)
private val REF_ENEMY_2 = Rect(490, 170, 690, 310)
private val REF_ENEMY_3 = Rect(880, 170, 1080, 310)

@Singleton
class CalibrationService
@Inject
constructor(@param:ApplicationContext private val context: Context) {
    /**
     * Returns true when a [CalibrationData] file exists and can be parsed successfully.
     */
    fun isCalibrated(): Boolean = CalibrationData.load(context) != null

    /**
     * Loads the saved [CalibrationData], or null when not yet calibrated.
     */
    fun loadCalibration(): CalibrationData? = CalibrationData.load(context)

    /**
     * Scales NP gauge and enemy regions from 720p reference coordinates to the actual
     * [deviceWidth]×[deviceHeight] screen and saves the result.
     *
     * The returned [CalibrationData] carries the current wall-clock timestamp in
     * [CalibrationData.calibratedAt].
     *
     * // TODO: implement real auto-detection
     * Currently the regions are derived purely by arithmetic scaling from the 720p
     * reference rectangles; real auto-detection would scan the live screen to locate
     * the NP gauge bar and enemy portraits and refine these rectangles accordingly.
     */
    fun runCalibration(deviceWidth: Int, deviceHeight: Int): CalibrationData {
        Timber.d("CalibrationService: running calibration for ${deviceWidth}x$deviceHeight")

        val scaleX = deviceWidth / REF_WIDTH
        val scaleY = deviceHeight / REF_HEIGHT

        fun Rect.scale(): Rect = Rect(
            (left * scaleX).toInt(),
            (top * scaleY).toInt(),
            (right * scaleX).toInt(),
            (bottom * scaleY).toInt(),
        )

        val data = CalibrationData(
            deviceWidth = deviceWidth,
            deviceHeight = deviceHeight,
            scaleX = scaleX,
            scaleY = scaleY,
            npGaugeRegionA = REF_NP_GAUGE_A.scale(),
            npGaugeRegionB = REF_NP_GAUGE_B.scale(),
            npGaugeRegionC = REF_NP_GAUGE_C.scale(),
            enemyRegion1 = REF_ENEMY_1.scale(),
            enemyRegion2 = REF_ENEMY_2.scale(),
            enemyRegion3 = REF_ENEMY_3.scale(),
            calibratedAt = System.currentTimeMillis(),
        )

        data.save(context)
        return data
    }

    /**
     * Estimates the NP gauge fill percentage (0–100) for the given screen [region].
     * Returns null when no reading could be made.
     *
     * // TODO: implement real gauge reading
     * A real implementation would take a screenshot crop of [region], scan the pixel
     * columns for the NP bar colour, and return the fill fraction as a percentage.
     */
    fun estimateNpGaugePercent(region: Rect): Int? = null

    /**
     * Detects the enemy class visible in [region] ("Saber", "Archer", etc.).
     * Returns null when detection is not yet implemented.
     *
     * // TODO: implement real class detection
     * A real implementation would compare a screenshot crop of [region] against the
     * class-icon atlas from FGO-game-data or run OCR/template matching.
     */
    fun detectEnemyClass(region: Rect): String? = null

    /**
     * Detects the enemy class for the given [slot] (A/B/C) using the reference 720p class-icon
     * regions above each enemy portrait.
     *
     * Template-based detection for CalibrationService is not applicable: this service runs
     * in the app layer without access to the script-scope image-matching pipeline. Real detection
     * is performed by [io.github.fate_grand_automata.scripts.modules.EnemyClassDetector], which
     * is injected into [io.github.fate_grand_automata.scripts.modules.Battle] and called once
     * per turn when EX features are enabled.
     *
     * Returns null always from this method (keeps the API contract; actual result comes from
     * EnemyClassDetector via Battle.performBattle).
     *
     * @see io.github.fate_grand_automata.scripts.modules.EnemyClassDetector.detectEnemyClass
     */
    fun detectEnemyClass(slot: FieldSlot): EnemyClass? {
        // Real detection is in EnemyClassDetector (scripts module, ScriptScope).
        // CalibrationService has no access to the screenshot/template pipeline.
        return try {
            null
        } catch (e: Exception) {
            Timber.w(e, "CalibrationService.detectEnemyClass(slot) unexpected exception")
            null
        }
    }

    /**
     * Deletes the saved [CalibrationData] file so [isCalibrated] returns false afterwards.
     */
    fun resetCalibration() {
        CalibrationData.delete(context)
    }
}
