package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.lib_automata.Region
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

/**
 * Estimates enemy HP bar fill percentages for the three enemy slots (A, B, C) using
 * brightness-threshold pixel analysis of the HP bar regions above each enemy portrait.
 *
 * The HP bar fills left-to-right at full HP and depletes from the right as damage is dealt.
 * We crop a thin horizontal strip of the bar region, threshold it to isolate bright (lit)
 * pixels, then count lit vs total slices to estimate the remaining fill percentage.
 *
 * Coordinates are defined in [BattleScreenLocations.enemyHpBarRegionA/B/C] and are
 * currently placeholders — see the TODO comments in that file.
 *
 * Returns null for any slot where reading fails (e.g. no enemy in that slot, region outside
 * screen bounds, or any exception). The caller treats null as "unknown" and falls back to
 * the existing icon-based target selection. This class must NEVER throw.
 *
 * Mirrors the [NpGaugeTracker] pattern exactly.
 */
@ScriptScope
class EnemyHpTracker @Inject constructor(api: IFgoAutomataApi) : IFgoAutomataApi by api {

    companion object {
        /** Brightness threshold (0.0–1.0) above which a pixel is counted as "lit" (HP remaining). */
        private const val BRIGHTNESS_THRESHOLD = 0.5

        /** Number of horizontal slices used to estimate bar fill. */
        private const val SLICES = 20
    }

    /**
     * Returns estimated HP fill percentage (0–100) for the enemy in the given field slot,
     * or null if reading is not possible or fails for any reason.
     */
    fun readHp(slot: FieldSlot): Int? = try {
        val region: Region = when (slot) {
            FieldSlot.A -> locations.battle.enemyHpBarRegionA
            FieldSlot.B -> locations.battle.enemyHpBarRegionB
            FieldSlot.C -> locations.battle.enemyHpBarRegionC
            else -> return null
        }

        val strip = region.getPattern("ENEMY-HP-${slot.name}")

        strip.use { hp ->
            var litCount = 0
            val sliceWidth = region.width / SLICES.toDouble()

            for (i in 0 until SLICES) {
                val sliceX = (i * sliceWidth).toInt()
                val sliceRegion = Region(
                    sliceX,
                    0,
                    maxOf(1, sliceWidth.toInt()),
                    region.height,
                )
                val slicePattern = hp.crop(sliceRegion)
                val isLit = slicePattern.use { it.threshold(BRIGHTNESS_THRESHOLD) }.use { it.isWhite() }
                if (isLit) litCount++
            }

            (litCount * 100 / SLICES).coerceIn(0, 100)
        }
    } catch (e: Exception) {
        // Region outside screen, enemy not present, closed resource, bad read — not an error.
        null
    }

    /**
     * Reads all three enemy slots and returns a map of [FieldSlot] to fill percent.
     * Always returns all three keys; value is null when unreadable.
     */
    fun readAll(): Map<FieldSlot, Int?> = try {
        mapOf(
            FieldSlot.A to readHp(FieldSlot.A),
            FieldSlot.B to readHp(FieldSlot.B),
            FieldSlot.C to readHp(FieldSlot.C),
        )
    } catch (e: Exception) {
        // Should never reach here since readHp is already guarded, but belt-and-suspenders.
        mapOf(
            FieldSlot.A to null,
            FieldSlot.B to null,
            FieldSlot.C to null,
        )
    }
}
