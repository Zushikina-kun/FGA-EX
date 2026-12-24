package io.github.fate_grand_automata.scripts

import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.TeamSlot
import kotlin.time.Duration

sealed class ScriptNotify {
    data object CEGet : ScriptNotify()
    data object CEDropped : ScriptNotify()
    class WaitForAPRegen(val minutes: Int = 1) : ScriptNotify()
    data object CreatingBlueApples : ScriptNotify()
    class FailedToDetermineCards(
        val cards: List<CommandCard.Face>,
        val unknownCardTypes: Boolean,
        val unknownServants: Boolean,
    ) : ScriptNotify()
    class SupportListUpdatingIn(val time: Duration) : ScriptNotify()
    class BetweenRuns(val refills: Int, val runs: Int, val ceDrops: Int) : ScriptNotify()
    data object BondLevelUp : ScriptNotify()
    data class ManualRecoveryNeeded(val description: String) : ScriptNotify()

    /** AI Auto Mode planner yielded null [consecutiveTurns] turns in a row — warn the user. */
    class AiPlannerUnavailable(val consecutiveTurns: Int) : ScriptNotify()

    /** Spam V2 AI planner yielded null [streak] turns in a row — warn the user. */
    class SpamV2PlannerUnavailable(val streak: Int) : ScriptNotify()

    /** EX Features is on but no LLM key is configured — AI will not run. */
    data object ExFeaturesNoLlmKey : ScriptNotify()
}

sealed class ScriptLog {
    object DefaultSupportBounds : ScriptLog()
    object DefaultMasterOffset : ScriptLog()
    class CurrentParty(val party: Int?) : ScriptLog()
    class MaxSkills(val needMaxedSkills: List<Boolean>, val isSkillMaxed: List<Boolean>) : ScriptLog()

    class ClickingNPs(val nps: Iterable<CommandCard.NP>) : ScriptLog()
    class ClickingCards(val cards: Iterable<CommandCard.Face>) : ScriptLog()
    class NPsGroupedByFaceCards(val groups: Map<CommandCard.NP, List<CommandCard.Face>>) : ScriptLog()
    class SupportFaceCardGroup(val group: List<CommandCard.Face>) : ScriptLog()
    class FaceCardGroups(val groups: List<List<CommandCard.Face>>) : ScriptLog()
    class ServantEnteredSlot(val servant: TeamSlot, val slot: FieldSlot) : ScriptLog()

    class CardsBelongToServant(
        val cards: Iterable<CommandCard.Face>,
        val servant: TeamSlot,
        val isSupport: Boolean = false,
    ) : ScriptLog()

    /**
     * A failure the script recovered from on its own — the run continues instead of stopping.
     * Logged at warning level so it stays visible in logcat for release builds too.
     */
    class AutoRecovered(val reason: String) : ScriptLog()

    /**
     * No NP card type matched in the Servant details dialog.
     *
     * @param scores Best match score per type, 0 when the template couldn't be matched at all.
     * @param minSimilarity The score a type needs to be detected.
     */
    class NpCardTypeNotDetected(
        val servant: TeamSlot,
        val scores: Map<CardTypeEnum, Double>,
        val minSimilarity: Double,
    ) : ScriptLog()

    /**
     * Summary emitted after all card taps in a turn are complete.
     *
     * @param npCount Number of NPs tapped this turn.
     * @param faceCardCount Number of face cards tapped this turn.
     */
    class TurnComplete(val npCount: Int, val faceCardCount: Int) : ScriptLog()

    /**
     * NP gauge readings taken at the start of an EX-on turn.
     * Logged to logcat so coordinate accuracy can be verified per device.
     * A null value means the region was unreadable (servant not deployed,
     * region outside screen bounds, or coordinates need adjustment).
     *
     * To verify: open logcat, filter by tag "FGA-EX", look for "NP gauge:" lines.
     * Values should range 0–100 and climb as gauges charge each wave.
     * If all three are null every turn, the coordinates need recalibration.
     */
    class NpGaugeReading(val gauges: Map<String, Int?>) : ScriptLog()
}

interface IScriptMessages {
    fun notify(action: ScriptNotify)

    fun log(item: ScriptLog)
}
