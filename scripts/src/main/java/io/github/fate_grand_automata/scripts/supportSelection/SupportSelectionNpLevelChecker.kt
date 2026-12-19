package io.github.fate_grand_automata.scripts.supportSelection

import io.github.fate_grand_automata.scripts.prefs.ISupportPreferences
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Pure-JVM seam for NP-level-aware support selection.
 *
 * The NP1-NP5 badge templates and their screen region do not exist yet: neither
 * `Images` nor `SupportScreenLocations` carries anything for the NP badge, and adding
 * coordinates or templates requires a real-device capture per the process documented in
 * `docs/agents/coordinates.md` (tracked under the NP level templates entry in
 * `docs/TODO-EX.md`).
 */
@ScriptScope
class SupportSelectionNpLevelChecker @Inject constructor(private val supportPrefs: ISupportPreferences) {
    /**
     * NP level (1-5) of the servant shown in [bounds], or null when it could not be read.
     *
     * TODO: Match NP1-NP5 digit templates in the NP badge region of the support entry once
     *  they are captured at 720p following docs/agents/coordinates.md. Until then this
     *  returns null, so support selection behaves exactly as it did before the preference
     *  existed.
     */
    fun detectNpLevel(bounds: SupportBounds): Int? = null

    /**
     * Whether the support entry in [bounds] stays selectable given the detected NP level and
     * [ISupportPreferences.preferMinNpLevel]. Entries whose detected level is below the
     * preference are skipped; a null level never filters an entry out.
     */
    fun check(bounds: SupportBounds): Boolean = passesMinNpLevel(detectNpLevel(bounds), supportPrefs.preferMinNpLevel)

    companion object {
        fun passesMinNpLevel(npLevel: Int?, preferMinNpLevel: Int): Boolean =
            npLevel == null || npLevel >= preferMinNpLevel
    }
}
