package io.github.fate_grand_automata.scripts.locations

import io.github.fate_grand_automata.scripts.models.EnemyTarget
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.OrderChangeMember
import io.github.fate_grand_automata.scripts.models.ServantTarget
import io.github.fate_grand_automata.scripts.models.Skill
import io.github.fate_grand_automata.scripts.models.skill2
import io.github.fate_grand_automata.scripts.models.skill3
import io.github.lib_automata.Location
import io.github.lib_automata.Region
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class BattleScreenLocations @Inject constructor(
    scriptAreaTransforms: IScriptAreaTransforms,
    val master: MasterLocations,
) : IScriptAreaTransforms by scriptAreaTransforms {
    fun locate(orderChangeMember: OrderChangeMember) = when (orderChangeMember) {
        OrderChangeMember.Starting.A -> -1000
        OrderChangeMember.Starting.B -> -600
        OrderChangeMember.Starting.C -> -200
        OrderChangeMember.Sub.A -> 200
        OrderChangeMember.Sub.B -> 600
        OrderChangeMember.Sub.C -> 1000
    }.let { x -> Location(x, 700) }.xFromCenter()

    fun locate(servantTarget: ServantTarget) = when (servantTarget) {
        ServantTarget.A, ServantTarget.SpecialTarget.ChangeNp3OptionA -> -580
        ServantTarget.B, ServantTarget.SpecialTarget.ChangeNp3OptionB -> 0
        ServantTarget.C, ServantTarget.SpecialTarget.ChangeNp3OptionC -> 660
        ServantTarget.Left -> -290
        ServantTarget.Right -> 330
        ServantTarget.Transform -> null
        ServantTarget.Option1, ServantTarget.SpecialTarget.Choice2OptionA -> 0
        ServantTarget.Option2, ServantTarget.SpecialTarget.Choice2OptionB -> 470
        ServantTarget.SpecialTarget.Choice3OptionA -> -200
        ServantTarget.SpecialTarget.Choice3OptionB -> 300
        ServantTarget.SpecialTarget.Choice3OptionC -> 670
    }?.let { x -> Location(x, 880) }?.xFromCenter()

    /**
     * Skill icon row.
     *
     * Non-wide (16:9) devices keep upstream's absolute 1440p x values unchanged.
     *
     * Wide devices (wider than 18:9) use centre-relative offsets instead of the old fixed
     * `+108` shift of the absolute values: the game stretches the skill row horizontally
     * on wide screens, so a uniform shift cannot track the outer servants' icons and preset
     * taps landed on the neighbouring servant's skill icon (supports buffing themselves
     * instead of the DPS). Offsets below were measured from a battle screenshot on a Poco
     * X6 Pro (1601×720 game area, 3202-wide script space) as
     * `(image_x × 1601/1079 × 2) − 1601` per icon, mirroring the centre anchoring already
     * used by [locate] for [ServantTarget]. Y values are kept from the previous wide/normal
     * pair. Consumers that derive regions from these locations
     * ([servantPresentRegion], [servantChangeCheckRegion], [imageRegion]) follow automatically.
     */
    fun locate(skill: Skill.Servant): Location {
        val y = if (isWide) 1117 else 1158

        if (!isWide) {
            return Location(
                when (skill) {
                    Skill.Servant.A1 -> 148
                    Skill.Servant.A2 -> 324
                    Skill.Servant.A3 -> 500
                    Skill.Servant.B1 -> 784
                    Skill.Servant.B2 -> 960
                    Skill.Servant.B3 -> 1136
                    Skill.Servant.C1 -> 1418
                    Skill.Servant.C2 -> 1594
                    Skill.Servant.C3 -> 1770
                },
                y,
            )
        }

        return Location(
            when (skill) {
                Skill.Servant.A1 -> -1319
                Skill.Servant.A2 -> -1141
                Skill.Servant.A3 -> -963
                Skill.Servant.B1 -> -503
                Skill.Servant.B2 -> -325
                Skill.Servant.B3 -> -147
                Skill.Servant.C1 -> 328
                Skill.Servant.C2 -> 565
                Skill.Servant.C3 -> 743
            },
            y,
        ).xFromCenter()
    }

    fun locate(enemy: EnemyTarget) = when (enemy) {
        EnemyTarget.A -> 90
        EnemyTarget.B -> 570
        EnemyTarget.C -> 1050
    }.let { x -> Location(x + if (isWide) 183 else 0, 80) }

    fun dangerRegion(enemy: EnemyTarget) = when (enemy) {
        EnemyTarget.A -> Region(0, 0, 485, 220)
        EnemyTarget.B -> Region(485, 0, 482, 220)
        EnemyTarget.C -> Region(967, 0, 476, 220)
    } + Location(if (isWide) 150 else 0, 0)

    val screenCheckRegion =
        (
            if (isWide) {
                Region(-660, -210, 400, 175)
            } else {
                Region(-455, -181, 336, 116)
            }
            )
            .xFromRight()
            .yFromBottom()

    fun servantPresentRegion(slot: FieldSlot) = slot.skill3().let {
        val skill3Location = locate(it)

        Region(
            skill3Location.x + 35,
            skill3Location.y + 67,
            120,
            120,
        )
    }

    val attackClick =
        (
            if (isWide) {
                Location(-460, -230)
            } else {
                Location(-260, -240)
            }
            )
            .xFromRight()
            .yFromBottom()

    val skillOkClick = Location(400, 850).xFromCenter()
    val orderChangeOkClick = Location(0, 1260).xFromCenter()
    val extraInfoWindowCloseClick = Location(-300, 940).xFromRight()
    val skillUseRegion = Region(-210, 320, 420, 85).xFromCenter()

    /**
     * NP gauge regions — thin horizontal strips used for brightness-threshold
     * percentage estimation. The gauge fills left-to-right as a standard progress bar.
     *
     * Unity source (BattleNpGaugeSystemComponent.cs, reversed engineering):
     *   - NP gauge is a UIProgressBar[] slider system inside BattleServantHeadUpComponent
     *   - Lives in the bottom-left servant portrait HUD alongside the HP bar
     *   - Component name: BattleNextTDgaugeComponent (TD = Treasure Device = NP)
     *   - Gauge is ONLY visible in TAC/COMMAND mode (battle screen before Attack tap)
     *   - Hidden in ACTION mode (during animations) — read gauges before clickAttack()
     *   - Fills left-to-right; bright (lit) pixels = charge; dark pixels = empty
     *   - fullGauge sprite activates when nowparam >= maxparam (100%+)
     *
     * Screenshot coordinate space:
     *   - FGA crops screenshots to the game area (removes letterbox bars) before template
     *     matching. All coordinates here are in that 720p cropped game-area space, NOT raw
     *     screen pixels. Debug capture PNGs are also in this same space, so coordinates
     *     measured on a debug PNG map directly to these Region values.
     *
     * Current values (measured from one 2048×921 device at 1440p scale — UNVERIFIED):
     *   y ≈ 1295 (1440p), gauge center x ≈ -1054 / 0 / +1057 from screen center
     *   each gauge strip ≈ 300px wide, 10px tall at 1440p
     *
     * To calibrate for your device:
     *   1. Enable Settings → Advanced → Debug Capture
     *   2. Run one battle turn
     *   3. Open FGA folder → debug/ → open the .png file in an image editor
     *   4. Find the NP gauge bars in the bottom-left servant portrait area
     *   5. Read y-coordinate of the bar center and x-offsets for each of the 3 servants
     *   6. Update npGaugeRegionA/B/C below (all 3 share the same y)
     *   7. Confirm with the matching .json file — npGauges should show 0–100 not null
     */
    // NP gauge scan regions — centre-anchored via xFromCenter(), branched on isWide.
    // Wide (20:9, e.g. Poco X6 Pro, 1601×720 game area / 3202-wide script space) keeps the
    // Poco-calibrated offsets: servant portrait centres A≈185, B≈801, C≈1291 around centre
    // 1601 → 1440p offsets -1380 / -148 / +832 for a 300px strip.
    // Non-wide (16:9, 1280×720 game area / 2560-wide script space, centre 1280) uses the
    // upstream reference offsets -1004 / -2 / +1002, which keep all three strips on-screen
    // (the wide-only values resolve slot A to a negative x off the left edge there and every
    // gauge read silently returns null).
    val npGaugeRegionA = (
        if (isWide) {
            Region(-1380, 1295, 300, 10)
        } else {
            Region(-1004, 1295, 300, 10)
        }
        ).xFromCenter()
    val npGaugeRegionB = (
        if (isWide) {
            Region(-148, 1295, 300, 10)
        } else {
            Region(-2, 1295, 300, 10)
        }
        ).xFromCenter()
    val npGaugeRegionC = (
        if (isWide) {
            Region(832, 1295, 300, 10)
        } else {
            Region(1002, 1295, 300, 10)
        }
        ).xFromCenter()

    fun servantOpenDetailsClick(slot: FieldSlot) = Location(locate(slot.skill2()).x, 810)

    fun servantChangeCheckRegion(slot: FieldSlot) = slot.skill2().let {
        val x = locate(it).x

        Region(x + 20, 865, 40, 80)
    }

    fun servantChangeSupportCheckRegion(slot: FieldSlot) = slot.skill2().let {
        val x = locate(it).x

        Region(x + 25, 710, 300, 170)
    }

    fun imageRegion(skill: Skill.Servant) = Region(22, 28, 30, 30) + locate(skill)

    val servantDetailsInfoClick = Location(-660, 110).xFromCenter()

    val servantDetailsFaceCardRegion = Region(-685, 410, 110, 60).xFromCenter()

    /**
     * The corner of the NP card art that shows the NP's card type, in the same dialog as
     * [servantDetailsFaceCardRegion]. Both are part of the NP card image, so this one is placed
     * relative to the face card and follows it when the dialog layout changes.
     */
    val servantNpCardTypeRegion = Region(-50, 350, 100, 50) + servantDetailsFaceCardRegion.location

    /** Digits on the remaining-turns line of the banner covering the NP card art. */
    val servantNpChangeTurnsRegion = Region(29, 354, 28, 34) + servantDetailsFaceCardRegion.location

    val battleSafeMiddleOfScreenClick = Location(0, 550).xFromCenter()

    /**
     * HP bar regions — thin horizontal strips used for brightness-threshold HP-fill
     * percentage estimation. The HP bar fills left-to-right from full (left) to empty (right).
     *
     * TODO: These are placeholder coordinates measured at 720p from a rough layout estimate.
     *       Verify on a real device: enable Debug Capture, run a battle, open the PNG in an
     *       image editor, locate the HP bars above each enemy portrait, and update the Region
     *       values below. All three bars share the same y-offset; x positions correspond to
     *       enemies A (left), B (centre), C (right).
     *
     * Coordinate space: 720p cropped game area (same as template images, same as npGaugeRegion*).
     * At 720p the enemy HP bars are the small coloured bars visible above each enemy portrait
     * on the battle screen (not the servant HP bars). Approximate layout:
     *   y ≈ 155, bar height ≈ 15px, widths ≈ 190px each.
     */
    // Enemy HP bar regions — centre-anchored via xFromCenter(), branched on isWide.
    // Wide keeps the Poco X6 Pro offsets (-709 / -93 / +381 for a 190px strip); non-wide
    // (16:9, centre 1280) uses the upstream reference offsets -540 / -10 / +520 so all three
    // strips stay on-screen. The y value (155) remains an unverified 720p-scale number stored
    // in a 1440p field — see docs/TODO-EX.md before trusting enemyHpFills readings.
    val enemyHpBarRegionA = (
        if (isWide) {
            Region(-709, 155, 190, 15)
        } else {
            Region(-540, 155, 190, 15)
        }
        ).xFromCenter()
    val enemyHpBarRegionB = (
        if (isWide) {
            Region(-93, 155, 190, 15)
        } else {
            Region(-10, 155, 190, 15)
        }
        ).xFromCenter()
    val enemyHpBarRegionC = (
        if (isWide) {
            Region(381, 155, 190, 15)
        } else {
            Region(520, 155, 190, 15)
        }
        ).xFromCenter()

    /**
     * Class icon regions — small badges shown above each enemy portrait (above the HP bar).
     *
     * Coordinate space: 1440p game area, x anchored with [xFromCenter] so the region is
     * aspect-ratio-independent. Y runs from 0 at the top of the game area.
     *
     * Approximate layout measured from a standard 16:9 1440p device:
     *   - Each icon is roughly 60×60 px at 1440p.
     *   - Enemy A centre x ≈ -635 from screen centre, B ≈ 0, C ≈ +635.
     *   - Icon sits at y ≈ 50..110 (above the HP bar at y ≈ 310).
     *
     * TODO: verify coordinates against real device screenshot — enable Debug Capture,
     *       run one battle, open the PNG in an image editor, locate the class icons,
     *       and update the Region values below.
     */
    // Class icon regions — centre-anchored via xFromCenter(), branched on isWide like the
    // gauge and HP strips above: wide keeps the Poco X6 Pro offsets (-665 / -30 / +605),
    // non-wide (16:9, centre 1280) uses the reference offsets -540 / -10 / +520 so each
    // badge stays on-screen. y = 50 remains an unverified value in a 1440p field, and
    // detection also returns null until real class-icon templates are captured (the 1×1
    // placeholder PNGs were removed in v3094-ex.9.8).
    val enemyClassRegionA = (
        if (isWide) {
            Region(-665, 50, 60, 60)
        } else {
            Region(-540, 50, 60, 60)
        }
        ).xFromCenter()
    val enemyClassRegionB = (
        if (isWide) {
            Region(-30, 50, 60, 60)
        } else {
            Region(-10, 50, 60, 60)
        }
        ).xFromCenter()
    val enemyClassRegionC = (
        if (isWide) {
            Region(605, 50, 60, 60)
        } else {
            Region(520, 50, 60, 60)
        }
        ).xFromCenter()

    // Raid mode regions — measured from two 16:9 raid battle screenshots (1079×607 image).
    // Scale: image_px × (1280/1079) × 2 ≈ image_px × 2.374 for 1440p storage.

    // The raid shared HP / "Strikes Remaining" counter sits immediately below the enemy HP bar.
    // Screenshot 1 (King Santa Neco-Arc): "Remaining: 20,076,437" at y≈22-35 → 1440p y≈52-83
    // Screenshot 2 (Neco 108): "19,297,442 Strikes Remaining" at y≈19-33 → 1440p y≈45-78
    // Using the union: y=45, height=40 covers both. Spans full width of content area.
    val raidHpBarRegion: Region = Region(-570, 45, 1140, 40).xFromCenter()

    // Optional event raid banner area above the HP bars (not all raids have this).
    val raidBannerRegion: Region = Region(-640, 0, 1280, 45).xFromCenter()

    // The close/OK button on the community end-of-raid reward screen.
    // Uses the standard FGO OK button position, same as all other confirmation dialogs.
    val raidEndRewardCloseRegion: Region = Region(321, 1125, 170, 100).xFromCenter()
}
