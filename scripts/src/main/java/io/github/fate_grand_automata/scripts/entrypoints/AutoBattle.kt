package io.github.fate_grand_automata.scripts.entrypoints

import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.Images
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.enums.MaterialEnum
import io.github.fate_grand_automata.scripts.locations.isPlaceholder
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.TurnRecord
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.modules.Battle
import io.github.fate_grand_automata.scripts.modules.CEDropsTracker
import io.github.fate_grand_automata.scripts.modules.ConnectionRetry
import io.github.fate_grand_automata.scripts.modules.DebugCapture
import io.github.fate_grand_automata.scripts.modules.MaterialsTracker
import io.github.fate_grand_automata.scripts.modules.PartySelection
import io.github.fate_grand_automata.scripts.modules.RaidDetector
import io.github.fate_grand_automata.scripts.modules.Refill
import io.github.fate_grand_automata.scripts.modules.ScreenshotDrops
import io.github.fate_grand_automata.scripts.modules.ServantTracker
import io.github.fate_grand_automata.scripts.modules.Support
import io.github.fate_grand_automata.scripts.modules.Withdraw
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.EntryPoint
import io.github.lib_automata.ExitManager
import io.github.lib_automata.Match
import io.github.lib_automata.ScriptAbortException
import io.github.lib_automata.dagger.ScriptScope
import java.io.IOException
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Checks if Support Selection menu is up
 */
fun IFgoAutomataApi.isInSupport(): Boolean =
    locations.support.screenCheckRegion.exists(images[Images.SupportScreen], similarity = 0.85)

fun IFgoAutomataApi.isInventoryFull() = images[Images.InventoryFull] in locations.inventoryFullRegion

/**
 * Script for starting quests, selecting the support and doing battles.
 */
@ScriptScope
class AutoBattle @Inject constructor(
    exitManager: ExitManager,
    api: IFgoAutomataApi,
    private val state: BattleState,
    private val battle: Battle,
    private val support: Support,
    private val withdraw: Withdraw,
    private val partySelection: PartySelection,
    private val screenshotDrops: ScreenshotDrops,
    private val connectionRetry: ConnectionRetry,
    private val refill: Refill,
    private val matTracker: MaterialsTracker,
    private val ceDropsTracker: CEDropsTracker,
    private val servantTracker: ServantTracker,
    private val debugCapture: DebugCapture,
    private val raidDetector: RaidDetector,
) : EntryPoint(exitManager),
    IFgoAutomataApi by api {
    sealed class ExitReason(val cause: Exception? = null) {
        data object Abort : ExitReason()
        class Unexpected(cause: Exception) : ExitReason(cause)
        data object CEGet : ExitReason()
        class LimitCEs(val count: Int) : ExitReason()
        data object FirstClearRewards : ExitReason()
        class LimitMaterials(val count: Int) : ExitReason()
        data object WithdrawDisabled : ExitReason()
        data object APRanOut : ExitReason()
        data object InventoryFull : ExitReason()
        class LimitRuns(val count: Int) : ExitReason()
        data object SupportSelectionManual : ExitReason()
        data object SupportSelectionPreferredNotSet : ExitReason()
        class SkillCommandParseError(cause: Exception) : ExitReason(cause)
        class CardPriorityParseError(val msg: String) : ExitReason()
        data object Paused : ExitReason()
        data object StopAfterThisRun : ExitReason()
        data object OutOfCommandSpells : ExitReason()
        data object StopOnBondLevelUp : ExitReason()
        data object RaidEndedByCommunity : ExitReason()
    }

    internal class BattleExitException(val reason: ExitReason) : Exception(reason.cause)

    class ExitException(val reason: ExitReason, val state: ExitState) : Exception(reason.cause)

    private var isContinuing = false

    // for tracking whether the story skip button could be visible in the current screen
    private var storySkipPossible = true

    // for tracking whether to check for servant death and wave transition animations
    private var isInBattle = false

    private var canScreenshotBondCE = false

    private var isQuestClose = false

    // Stuck-screen watchdog: consecutive main-loop iterations in which no known screen
    // matched, i.e. the game sits on a screen FGA has no handler for (e.g. idling after
    // NP taps with no face cards following). Reset to 0 whenever a screen matches.
    private var stuckCounter = 0

    // Index of the screen that last matched the loop's detector map. Only assigned when a
    // screen matches; a change in this value means the run advanced to a different screen,
    // which also counts as progress for the watchdog.
    private var lastScreenHash = 0

    // Consecutive stuck-recovery attempts that did not free the screen either. Reset together
    // with stuckCounter whenever a known screen matches again. Only when this reaches
    // STUCK_RECOVERY_NOTIFY_THRESHOLD does the watchdog escalate to the blocking dialog.
    private var stuckRecoveryFailures = 0

    private companion object {
        /** Consecutive failed stuck-recovery attempts after which the blocking dialog appears. */
        const val STUCK_RECOVERY_NOTIFY_THRESHOLD = 3
    }

    override fun script(): Nothing {
        try {
            loop()
        } catch (e: BattleExitException) {
            throw ExitException(e.reason, makeExitState())
        } catch (_: ScriptAbortException) {
            throw ExitException(ExitReason.Abort, makeExitState())
        } catch (e: Exception) {
            val reason = ExitReason.Unexpected(e)

            throw ExitException(reason, makeExitState())
        } finally {
            // Release a debug-capture screenshot left pending by a turn that never reached its
            // save point, so exiting the script cannot leak its native image.
            debugCapture.discardPending()

            // Layer 4: persist hints for this run immediately at true end-of-run, so a user
            // who exits after a single run does not lose the recorded patterns.
            battle.savePendingHints()

            refill.autoDecrement()
            matTracker.autoDecrement()
            ceDropsTracker.autoDecrement()

            val perServerConfigPref = prefs.selectedServerConfigPref

            // Auto-decrement runs
            if (perServerConfigPref.shouldLimitRuns) {
                perServerConfigPref.limitRuns -= state.runs

                // Turn off run limit when done
                if (perServerConfigPref.limitRuns <= 0) {
                    perServerConfigPref.limitRuns = 1
                    perServerConfigPref.shouldLimitRuns = false
                }
            }

            servantTracker.close()
            state.close()
        }
    }

    override fun pausedStatus() = ExitException(ExitReason.Paused, makeExitState())

    class ExitState(
        val timesRan: Int,
        val runLimit: Int?,
        val timesRefilled: Int,
        val refillLimit: Int,
        val ceDropCount: Int,
        val materials: Map<MaterialEnum, Int>,
        val withdrawCount: Int,
        val totalTime: Duration,
        val averageTimePerRun: Duration,
        val minTurnsPerRun: Int,
        val maxTurnsPerRun: Int,
        val averageTurnsPerRun: Double,
        val currentWave: Int,
        val currentTurn: Int,
        val skillCommand: String,
        val configId: String = "",
        val turnRecords: List<TurnRecord> = emptyList(),
    )

    private fun makeExitState(): ExitState = ExitState(
        timesRan = state.runs,
        runLimit = if (prefs.selectedServerConfigPref.shouldLimitRuns) {
            prefs.selectedServerConfigPref.limitRuns
        } else {
            null
        },
        timesRefilled = refill.timesRefilled,
        refillLimit = prefs.selectedServerConfigPref.currentAppleCount,
        ceDropCount = ceDropsTracker.count,
        materials = matTracker.farmed,
        withdrawCount = withdraw.count,
        totalTime = state.totalBattleTime,
        averageTimePerRun = state.averageTimePerRun,
        minTurnsPerRun = state.minTurnsPerRun,
        maxTurnsPerRun = state.maxTurnsPerRun,
        averageTurnsPerRun = state.averageTurnsPerRun,
        currentWave = state.stage,
        currentTurn = state.turn,
        skillCommand = prefs.selectedBattleConfig.skillCommand,
        configId = prefs.selectedBattleConfig.id,
        turnRecords = battle.turnRecords.toList(),
    )

    private fun loop(): Nothing {
        // a map of validators and associated actions
        // if the validator function evaluates to true, the associated action function is called
        val screens: Map<() -> Boolean, () -> Unit> = mapOf(
            { connectionRetry.needsToRetry() } to { connectionRetry.retry() },
            { battle.isIdle() } to {
                storySkipPossible = false
                isInBattle = true
                battle.performBattle()
            },
            { isInQuestConfirmationScreen() } to { dismissQuestConfirmation() },
            { isInMenu() } to { menu() },
            { isStartingNp() } to { skipNp() },
            { isInBondScreen() } to { handleBondScreen() },
            { isInResult() } to { result() },
            { raidDetector.isEndOfRaidRewardScreen() } to { handleEndOfRaidReward() },
            { isInDropsScreen() } to { dropScreen() },
            { isInQuestRewardScreen() } to { questReward() },
            { isInSupport() } to { support() },
            { isRepeatScreen() } to { repeatQuest() },
            { isInOrdealCallOutOfPodsScreen() } to { ordealCallOutOfPods() },
            { isInInterludeEndScreen() } to { locations.interludeCloseClick.click() },
            { isTeapotScreen() } to { handleTeapot() },
            { isStormPodScreen() } to { handleStormPod() },
            { withdraw.needsToWithdraw() } to { withdraw.withdraw() },
            { needsToStorySkip() } to { skipStory() },
            { isFriendRequestScreen() } to { skipFriendRequestScreen() },
            { isBond10CEReward() } to { bond10CEReward() },
            { isCeRewardDetails() } to { ceRewardDetails() },
            { isDeathAnimation() } to { locations.battle.battleSafeMiddleOfScreenClick.click() },
            { isRankUp() } to { locations.middleOfScreenClick.click() },
            { isBetweenWaves() } to { locations.battle.battleSafeMiddleOfScreenClick.click() },
        )

        // Loop through SCREENS until a Validator returns true
        while (true) {
            // Index of the matched entry — lets the watchdog tell "the same screen keeps
            // matching" apart from "a new screen came up" (stuckCounter / lastScreenHash).
            val matched = useSameSnapIn {
                screens.entries
                    .asSequence()
                    .mapIndexed { index, entry -> index to entry }
                    .firstOrNull { (_, entry) -> entry.key() }
            }

            if (matched != null) {
                matched.second.value.invoke()

                // Progress: a known screen matched this iteration, so the run is moving.
                stuckCounter = 0
                stuckRecoveryFailures = 0
                lastScreenHash = matched.first
            } else if (prefs.enableStuckDetection) {
                // No known screen matched — count it and fire recovery once the
                // configured threshold of consecutive unmatched iterations is reached.
                stuckCounter++

                if (stuckCounter >= prefs.stuckDetectionThreshold) {
                    attemptStuckRecovery(screens)
                }
            }

            0.5.seconds.wait()
        }
    }

    /**
     * Stuck-screen watchdog recovery. Attempted after [IPreferences.stuckDetectionThreshold]
     * consecutive main-loop iterations matched no known screen. Tries, in order:
     * 1. a single safe-center tap (sometimes unsticks a frozen UI layer),
     * 2. a 2s wait followed by a screen re-check,
     * 3. an Attack-button tap, in case the game waits on attack input,
     * 4. when still stuck: a logged warning — the counter restarts and the loop keeps
     *    trying, so transient freezes heal themselves. Only after
     *    [STUCK_RECOVERY_NOTIFY_THRESHOLD] consecutive failed recovery attempts does a
     *    [ScriptNotify.ManualRecoveryNeeded] notification ask the user to intervene.
     *
     * The counters restart after the notification so the watchdog keeps watching rather
     * than spamming recovery taps every iteration.
     */
    private fun attemptStuckRecovery(screens: Map<() -> Boolean, () -> Unit>) {
        val threshold = prefs.stuckDetectionThreshold

        locations.battle.battleSafeMiddleOfScreenClick.click()

        2.seconds.wait()

        if (anyScreenMatched(screens)) {
            stuckCounter = 0
            stuckRecoveryFailures = 0
            return
        }

        locations.battle.attackClick.click()

        1.seconds.wait()

        if (anyScreenMatched(screens)) {
            stuckCounter = 0
            stuckRecoveryFailures = 0
            return
        }

        stuckCounter = 0
        stuckRecoveryFailures++

        if (stuckRecoveryFailures >= STUCK_RECOVERY_NOTIFY_THRESHOLD) {
            messages.notify(
                ScriptNotify.ManualRecoveryNeeded(
                    "App appears stuck — screen unchanged for $threshold consecutive checks " +
                        "and $stuckRecoveryFailures recovery attempts failed. Please intervene.",
                ),
            )

            stuckRecoveryFailures = 0
        } else {
            // Silent auto-recovery: the taps did not free the screen yet, but escalating to the
            // blocking dialog after a single failed attempt stops runs that would have recovered
            // on their own. Log it and let the loop keep trying.
            messages.log(
                ScriptLog.AutoRecovered(
                    "Stuck screen recovery attempt $stuckRecoveryFailures/" +
                        "$STUCK_RECOVERY_NOTIFY_THRESHOLD failed to free the screen " +
                        "after $threshold unmatched checks; continuing to retry",
                ),
            )
        }
    }

    /**
     * Fresh-snapshot check of whether any known screen is currently up. Only the validators
     * run here; the matched screen's action is left to the next loop iteration.
     */
    private fun anyScreenMatched(screens: Map<() -> Boolean, () -> Unit>) = useSameSnapIn {
        screens.keys.asSequence().any { it() }
    }

    /**
     *  Checks if in menu.png is on the screen, indicating that a quest can be chosen.
     */
    private fun isInMenu() = images[Images.Menu] in locations.menuScreenRegion

    /**
     * Handles the end-of-raid community reward screen.
     * This appears when the raid boss is defeated by the community while the player is still in battle.
     */
    private fun handleEndOfRaidReward() {
        try {
            locations.battle.raidEndRewardCloseRegion.click()
        } catch (e: Exception) {
            // ignore placeholder coord
        }
        2.seconds.wait()
        throw BattleExitException(ExitReason.RaidEndedByCommunity)
    }

    /**
     * Resets the battle state, clicks on the quest and refills the AP if needed.
     */
    private fun menu() {
        // In case the repeat loop breaks and we end up in menu (like withdrawing from quests)
        isContinuing = false

        if (isQuestClose) {
            // Ordeal Call
            isQuestClose = false
            throw BattleExitException(ExitReason.LimitRuns(state.runs))
        }

        battle.resetState()

        showRefillsAndRunsMessage()

        // Click uppermost quest
        locations.menuSelectQuestClick.click()

        afterSelectingQuest()
    }

    /**
     * Checks if the Quest Completed screen is up. This can be one of many screens:
     * - Bond point distribution
     * - Bond level up
     * - Master EXP gains
     * - Dropped materials
     * - Master Level or Mystic Codes level ups
     *
     * All screens need to be included in case of getting stuck in one of them because of lags or
     * too few clicks.
     */
    private fun isInResult(): Boolean {
        val cases = sequenceOf(
            images[Images.Result] to locations.resultScreenRegion,
            images[Images.MasterLevelUp] to locations.resultMasterLvlUpRegion,
            images[Images.MasterExp] to locations.resultMasterExpRegion,
        )

        return cases.any { (image, region) -> image in region }
    }

    private fun isInBondScreen() = images[Images.Bond] in locations.resultBondRegion

    private fun handleBondScreen() {
        canScreenshotBondCE = true

        if (prefs.screenshotBond) {
            screenshotDrops.screenshotBond()
            messages.notify(ScriptNotify.BondLevelUp)
            0.5.seconds.wait()
        }

        if (prefs.stopOnBondLevelUp) {
            // Count the current run before stopping
            state.nextRun()
            throw BattleExitException(ExitReason.StopOnBondLevelUp)
        }

        result()
    }

    private fun isBond10CEReward() =
        locations.resultCeRewardRegion.exists(images[Images.Bond10Reward], similarity = 0.75)

    /**
     * It seems like we need to click on CE (center of screen) to accept them
     */
    private fun bond10CEReward() {
        if (prefs.screenshotBond && canScreenshotBondCE) {
            screenshotDrops.screenshotBond()
            0.5.seconds.wait()
            canScreenshotBondCE = false
        }

        locations.scriptArea.center.click()
    }

    private fun isCeRewardDetails() = images[Images.CEDetails] in locations.resultCeRewardDetailsRegion

    private fun isDeathAnimation() = isInBattle && FieldSlot.list
        .map { locations.battle.servantPresentRegion(it) }
        .count { it.exists(images[Images.ServantExist], similarity = 0.70) } in 1..2

    private fun ceRewardDetails() {
        if (prefs.stopOnCEGet) {
            // Count the current run
            state.nextRun()

            throw BattleExitException(ExitReason.CEGet)
        } else {
            messages.notify(ScriptNotify.CEGet)
        }

        locations.resultCeRewardCloseClick.click()
    }

    /**
     * Clicks through the reward screens.
     */
    private fun result() {
        isInBattle = false
        locations.resultClick.click(
            times = if (prefs.screenshotBond) 5 else 15,
        )
        storySkipPossible = true
    }

    private fun isInDropsScreen() = images[Images.MatRewards] in locations.resultMatRewardsRegion

    private fun dropScreen() {
        canScreenshotBondCE = false

        ceDropsTracker.lookForCEDrops()
        matTracker.parseMaterials()
        screenshotDrops.screenshotDrops()

        locations.resultMatRewardsRegion.click()
    }

    private fun isInOrdealCallConfirmPodUseScreen(): Boolean =
        findImage(locations.ordealCallConfirmPodUseRegion, Images.StartQuest)

    private fun isInOrdealCallOutOfPodsScreen(): Boolean = findImage(locations.ordealCallOutOfPodsRegion, Images.Close)

    /**
     * Detects the quest/node confirmation dialog — the OK-or-Cancel popup that appears when
     * tapping certain quests (event nodes that consume items, story quests, etc.). Searches
     * the lower-center of the screen for the Ok template. KR servers additionally carry a
     * translated variant (ok-kr.png), so both are checked when the server is KR.
     */
    private var okKrAssetMissing = false

    private fun isInQuestConfirmationScreen(): Boolean {
        val region = locations.questConfirmationRegion
        if (images[Images.Ok] in region) return true
        if (prefs.gameServer is GameServer.Kr && !okKrAssetMissing) {
            try {
                if (images[Images.OkKR] in region) return true
            } catch (_: java.io.IOException) {
                okKrAssetMissing = true
            }
        }
        return false
    }

    /**
     * Clicks the OK button to accept the quest confirmation dialog.
     * Uses the same location as [isInQuestConfirmationScreen] to avoid a second snapshot.
     */
    private fun dismissQuestConfirmation() {
        locations.questConfirmationClick.click()
    }

    private fun ordealCallOutOfPods() {
        locations.ordealCallOutOfPodsClick.click()

        isQuestClose = true
        // Count the current run
        state.nextRun()
    }

    private fun findRepeatButton(): Match? {
        var match = locations.continueRegion.find(images[Images.Repeat])

        // for TranslateFGO where the Repeat button is in English
        if (match == null && prefs.gameServer is GameServer.Jp) {
            match = locations.continueRegion.find(images[Images.Repeat, GameServers.default])
        }
        return match
    }

    private fun isRepeatScreen() = findRepeatButton() != null

    private fun repeatQuest() {
        // Needed to show we don't need to enter the "StartQuest" function
        isContinuing = true
        storySkipPossible = false

        // Pressing Continue option after completing a quest, resetting the state as would occur in "Menu" function
        battle.resetState()

        val continueButtonRegion = findRepeatButton()?.region
            ?: return

        continueButtonRegion.click()

        showRefillsAndRunsMessage()

        // If Stamina is empty, follow same protocol as is in "Menu" function Auto refill.
        afterSelectingQuest()
    }

    private fun isFriendRequestScreen() = images[Images.SupportExtra] in locations.resultFriendRequestRegion

    private fun skipFriendRequestScreen() {
        // Friend request dialogue. Appears when non-friend support was selected this battle. Ofc it's defaulted not sending request.
        if (prefs.autoSendFriendRequest) {
            locations.resultFriendRequestAcceptClick.click()
        } else {
            locations.resultFriendRequestRejectClick.click()
        }
    }

    private fun isInInterludeEndScreen() = images[Images.Close] in locations.interludeEndScreenClose

    /**
     * Returns true when the Teapot AP-restore dialog is on screen.
     *
     * While teapot_dialog.png is absent from assets, ImageLoader.get() throws IOException on
     * first access. The catch returns false so the main loop skips this entry harmlessly
     * until real template images are provided. Remove the try/catch once the asset is committed.
     *
     * TODO: once teapot_dialog.png is committed, verify this detector against a real screenshot
     *       and remove the IOException guard.
     */
    private var teapotAssetMissing = false

    private fun isTeapotScreen(): Boolean {
        if (teapotAssetMissing) return false
        return try {
            images[Images.Teapot] in locations.consumable.teapotDialogRegion
        } catch (_: IOException) {
            teapotAssetMissing = true
            false
        }
    }

    /**
     * Returns true when the Storm Pod AP-restore dialog is on screen.
     *
     * Same IOException guard as isTeapotScreen(). Remove once storm_pod_dialog.png is committed.
     *
     * TODO: once storm_pod_dialog.png is committed, verify this detector and remove the guard.
     */
    private var stormPodAssetMissing = false

    private fun isStormPodScreen(): Boolean {
        if (stormPodAssetMissing) return false
        return try {
            images[Images.StormPod] in locations.consumable.stormPodDialogRegion
        } catch (_: IOException) {
            stormPodAssetMissing = true
            false
        }
    }

    /**
     * Handles the Teapot AP-restore dialog.
     * If autoUseTeapot is true, taps the Use button; otherwise taps Cancel.
     * The tap is gated on the Location.isPlaceholder() helper: while the click location
     * is still the (0, 0) placeholder, the tap is skipped with a log line so committing
     * teapot_dialog.png alone cannot send taps to the top-left corner of the game area.
     * TODO: replace placeholder coordinates in ConsumableLocations before committing teapot_dialog.png.
     */
    private fun handleTeapot() {
        val click = if (prefs.autoUseTeapot) {
            locations.consumable.teapotUseClick
        } else {
            locations.consumable.teapotCancelClick
        }
        if (click.isPlaceholder()) {
            messages.log(
                ScriptLog.AutoRecovered(
                    "Teapot dialog matched but its tap location is still the (0,0) " +
                        "placeholder; skipping the tap.",
                ),
            )
            return
        }
        click.click()
    }

    /**
     * Handles the Storm Pod AP-restore dialog.
     * If autoUseStormPod is true, taps the Use button; otherwise taps Cancel.
     * Gated on the same placeholder check as handleTeapot.
     * TODO: replace placeholder coordinates in ConsumableLocations before committing storm_pod_dialog.png.
     */
    private fun handleStormPod() {
        val click = if (prefs.autoUseStormPod) {
            locations.consumable.stormPodUseClick
        } else {
            locations.consumable.stormPodCancelClick
        }
        if (click.isPlaceholder()) {
            messages.log(
                ScriptLog.AutoRecovered(
                    "Storm Pod dialog matched but its tap location is still the (0,0) " +
                        "placeholder; skipping the tap.",
                ),
            )
            return
        }
        click.click()
    }

    /**
     * Checks if FGO is on the quest reward screen for Mana Prisms, SQ, ...
     */
    private fun isInQuestRewardScreen() = images[Images.QuestReward] in locations.resultQuestRewardRegion

    /**
     * Handles the quest rewards screen.
     */
    private fun questReward() {
        if (prefs.stopOnFirstClearRewards) {
            // Count the current run
            state.nextRun()

            throw BattleExitException(ExitReason.FirstClearRewards)
        }

        locations.resultClick.click()
    }

    // Selections Support option
    private fun support() {
        canScreenshotBondCE = false

        // Drop any support-override script left over from the previous run's selection before
        // this run's selection runs, so a run whose preferred support is NOT found executes
        // the normal preset command instead of a stale override tuned for a support that
        // isn't in the party this run. A fresh override is written below only when the
        // preferred support actually matches.
        prefs.pendingScriptOverride = null

        support.selectSupport()

        if (!isContinuing) {
            4.seconds.wait()
            startQuest()

            // Tap the screen to skip the battle intro animation (raid/quest cutscene).
            // Up to 5 taps over ~5 seconds; exits as soon as the battle screen appears.
            if (prefs.selectedBattleConfig.skipBattleIntro) {
                for (i in 0 until 5) {
                    1.seconds.wait()
                    locations.battle.battleSafeMiddleOfScreenClick.click()
                    if (locations.battle.screenCheckRegion.exists(images[Images.BattleScreen], 0.1.seconds)) {
                        break
                    }
                }
                // Event-driven wait: exits as soon as the battle screen appears (up to 10s).
                locations.battle.screenCheckRegion.exists(images[Images.BattleScreen], 10.seconds)
            } else {
                // Event-driven wait: exits as soon as the battle screen appears (up to 15s).
                locations.battle.screenCheckRegion.exists(images[Images.BattleScreen], 15.seconds)
            }
        }
    }

    /**
     * Checks if the SKIP button exists on the screen.
     */
    private fun needsToStorySkip() = prefs.storySkip && storySkipPossible &&
        locations.menuStorySkipRegion.exists(images[Images.StorySkip], similarity = 0.7)

    private fun skipStory() {
        locations.menuStorySkipClick.click()
        0.5.seconds.wait()
        locations.menuStorySkipYesClick.click()
    }

    /**
     * Checks if BetterFGO is running and an NP is starting.
     */
    private fun isStartingNp() = prefs.gameServer.betterFgo && locations.npStartedRegion.isWhite()

    /**
     * Black screen probably means we're between waves.
     */
    private fun isBetweenWaves() = isInBattle && locations.npStartedRegion.isBlack()

    /**
     * Taps in the center a few times to trigger NP skip in BetterFGO.
     */
    private fun skipNp() {
        if (prefs.tapDuringNpAnimation) {
            0.3.seconds.wait() // reduced from 0.6
            locations.battle.battleSafeMiddleOfScreenClick.click(10)
        } else {
            3.0.seconds.wait() // prevent busy-poll when tapping disabled
        }
    }

    private fun isRankUp() = images[Images.RankUp] in locations.rankUpRegion

    /**
     * Starts the quest after the support has already been selected. The following features are done optionally:
     * 1. The configured party is selected if it is set in the selected AutoSkill config
     * 2. The story is skipped if [IPreferences.storySkip] is activated
     */
    private fun startQuest() {
        partySelection.selectParty()

        locations.menuStartQuestClick.click()

        2.seconds.wait()

        storySkipPossible = true
    }

    /**
     * Will show a toast informing the user of number of runs and how many apples have been used so far.
     * Also shows CE drop count (if any have dropped).
     */
    private fun showRefillsAndRunsMessage() {
        if (state.runs < 1) return

        messages.notify(
            ScriptNotify.BetweenRuns(
                refills = refill.timesRefilled,
                runs = state.runs,
                ceDrops = ceDropsTracker.count,
            ),
        )
    }

    private fun afterSelectingQuest() {
        // delay so refill with copper is not disturbed
        2.5.seconds.wait()

        var closeScreen = false
        var inventoryFull = false
        var confirmPodUsage = false

        useSameSnapIn {
            closeScreen = isInOrdealCallOutOfPodsScreen()
            inventoryFull = isInventoryFull()
            confirmPodUsage = isInOrdealCallConfirmPodUseScreen()
        }

        when {
            closeScreen -> throw BattleExitException(ExitReason.LimitRuns(state.runs))
            inventoryFull -> throw BattleExitException(ExitReason.InventoryFull)
            confirmPodUsage -> locations.ordealCallConfirmPodUseRegion.center.click()
        }

        refill.refill()
    }
}
