package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.enums.EnemyClass
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.lib_automata.Region
import io.github.lib_automata.dagger.ScriptScope
import java.io.IOException
import javax.inject.Inject

/**
 * Detects the enemy class icon visible above each enemy slot on the battle screen.
 *
 * Uses template matching ([Region.exists]) against the class-icon templates in
 * [app/src/main/assets/En/enemy_class_*.png]. Each template is a 720p PNG cut from a
 * real device screenshot; until real images are provided the [Images.EnemyClassX] entries
 * have placeholder filenames and [ImageLoader.get] throws [IOException] on first access.
 * The same [IOException] guard used by [AutoBattle.isTeapotScreen] is applied here so
 * detection silently returns null until the assets are added, with no impact on the
 * EX-off path (this class is only called when EX features are on).
 *
 * All detection is wrapped in try/catch — this method must never throw.
 *
 * EX-off: [detectEnemyClass] is NOT called; [Battle.performBattle] guards it on
 * [prefs.useExFeatures].
 */
@ScriptScope
class EnemyClassDetector @Inject constructor(api: IFgoAutomataApi) : IFgoAutomataApi by api {

    /** Asset-missing flags: set to true on the first IOException so we stop retrying. */
    private var anyAssetMissing = false

    /**
     * Returns the [EnemyClass] detected in the class-icon region above [slot], or null
     * when detection fails (asset missing, no match, region outside screen, any exception).
     */
    fun detectEnemyClass(slot: FieldSlot): EnemyClass? {
        if (anyAssetMissing) return null
        return try {
            val region: Region = when (slot) {
                FieldSlot.A -> locations.battle.enemyClassRegionA
                FieldSlot.B -> locations.battle.enemyClassRegionB
                FieldSlot.C -> locations.battle.enemyClassRegionC
            }
            detectInRegion(region)
        } catch (_: IOException) {
            anyAssetMissing = true
            null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Checks each class template in order and returns the first that exists in [region],
     * or null when none match.
     */
    private fun detectInRegion(region: Region): EnemyClass? {
        val candidates = listOf(
            EnemyClass.Saber to Images.EnemyClassSaber,
            EnemyClass.Archer to Images.EnemyClassArcher,
            EnemyClass.Lancer to Images.EnemyClassLancer,
            EnemyClass.Rider to Images.EnemyClassRider,
            EnemyClass.Caster to Images.EnemyClassCaster,
            EnemyClass.Assassin to Images.EnemyClassAssassin,
            EnemyClass.Berserker to Images.EnemyClassBerserker,
            EnemyClass.Ruler to Images.EnemyClassRuler,
            EnemyClass.Avenger to Images.EnemyClassAvenger,
            EnemyClass.MoonCancer to Images.EnemyClassMoonCancer,
            EnemyClass.AlterEgo to Images.EnemyClassAlterEgo,
            EnemyClass.Foreigner to Images.EnemyClassForeigner,
            EnemyClass.Pretender to Images.EnemyClassPretender,
            EnemyClass.Beast to Images.EnemyClassBeast,
        )
        for ((enemyClass, imageKey) in candidates) {
            if (region.exists(images[imageKey])) {
                return enemyClass
            }
        }
        return null
    }

    /**
     * Detects class for all three field slots and returns a map of slot to class (or null
     * when undetectable). Never throws.
     */
    fun detectAll(): Map<FieldSlot, EnemyClass?> = try {
        mapOf(
            FieldSlot.A to detectEnemyClass(FieldSlot.A),
            FieldSlot.B to detectEnemyClass(FieldSlot.B),
            FieldSlot.C to detectEnemyClass(FieldSlot.C),
        )
    } catch (_: Exception) {
        mapOf(
            FieldSlot.A to null,
            FieldSlot.B to null,
            FieldSlot.C to null,
        )
    }
}
