package io.github.fate_grand_automata.util

import android.app.Service
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import dagger.hilt.android.scopes.ServiceScoped
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.di.service.ServiceCoroutineScope
import io.github.fate_grand_automata.runner.ScriptRunnerMessageBox
import io.github.fate_grand_automata.runner.ScriptRunnerNotification
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.ScriptNotify
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import kotlinx.coroutines.CoroutineScope
import timber.log.Timber
import javax.inject.Inject
import kotlin.time.DurationUnit

@ServiceScoped
class ScriptMessages @Inject constructor(
    service: Service,
    private val notification: ScriptRunnerNotification,
    private val prefs: IPreferences,
    private val messageBox: ScriptRunnerMessageBox,
    @param:ServiceCoroutineScope private val scope: CoroutineScope,
) : IScriptMessages {
    private val context: Context = service

    private val handler by lazy {
        Handler(Looper.getMainLooper())
    }

    fun toast(message: String) {
        if (message.isNotBlank()) {
            handler.post {
                Toast
                    .makeText(context, message, Toast.LENGTH_SHORT)
                    .show()
            }
        }
    }

    fun notify(message: String) = notification.message(message)

    override fun log(item: ScriptLog) = when (item) {
        ScriptLog.DefaultSupportBounds -> {
            Timber.d("Default Region being returned")
        }

        is ScriptLog.CurrentParty -> {
            Timber.d("Current Party: ${item.party}")
        }

        is ScriptLog.MaxSkills -> {
            Timber.d(
                // Detected skill levels as string for debugging
                item.isSkillMaxed
                    .zip(item.needMaxedSkills)
                    .joinToString("/") { (success, shouldBeMaxed) ->
                        when {
                            !shouldBeMaxed -> "x"
                            success -> "10"
                            else -> "f"
                        }
                    },
            )
        }

        ScriptLog.DefaultMasterOffset -> {
            Timber.d("Defaulting master offset")
        }

        is ScriptLog.ClickingNPs -> {
            val npList = item.nps.joinToString(", ")
            val count = item.nps.count()
            Timber.w("Clicking $count NP(s): [$npList]")
        }

        is ScriptLog.ClickingCards -> {
            val cardList = item.cards.joinToString(", ")
            val count = item.cards.count()
            Timber.w("Clicking $count face card(s): [$cardList]")
        }

        is ScriptLog.NPsGroupedByFaceCards -> {
            Timber.d("NPs grouped with Face-cards: ${item.groups}")
        }

        is ScriptLog.SupportFaceCardGroup -> {
            Timber.d("Support group: ${item.group}")
        }

        is ScriptLog.FaceCardGroups -> {
            Timber.d("Face-card groups: ${item.groups}")
        }

        is ScriptLog.ServantEnteredSlot -> {
            Timber.d("Servant: ${item.servant} in Slot: ${item.slot}")
        }

        is ScriptLog.CardsBelongToServant -> {
            val supportText = if (item.isSupport) "Support " else ""
            Timber.d("${item.cards} belong to ${supportText}${item.servant}")
        }

        // Warning level, so that it also shows up in release and CI builds
        is ScriptLog.AutoRecovered -> {
            Timber.w("Auto-recovered: ${item.reason}")
        }

        // Warning level, so that it also shows up in release and CI builds
        is ScriptLog.NpCardTypeNotDetected -> {
            val scores = item.scores.entries.joinToString { (type, score) -> "$type: %.2f".format(score) }
            Timber.w(
                "Could not detect the NP card type of ${item.servant} (needs %.2f). Scores: $scores".format(
                    item.minSimilarity,
                ),
            )
        }

        is ScriptLog.TurnComplete -> {
            Timber.w("Turn complete: ${item.npCount} NP(s) + ${item.faceCardCount} face card(s) tapped")
        }

        is ScriptLog.NpGaugeReading -> {
            // Warning level so it shows in release builds. Filter logcat by "FGA-EX" to find these.
            // Format: "NP gauge: A=75%, B=100%, C=null" — null means unreadable (wrong coords or servant not deployed).
            // If all three are null every turn, the gauge region coordinates need recalibration for your device.
            val reading = item.gauges.entries.joinToString(", ") { (slot, pct) ->
                "$slot=${if (pct != null) "$pct%" else "null"}"
            }
            Timber.w("NP gauge: $reading")
        }
    }

    override fun notify(action: ScriptNotify) = when (action) {
        ScriptNotify.CEDropped -> notify(context.getString(R.string.ce_dropped))

        ScriptNotify.CEGet -> notify(context.getString(R.string.ce_get))

        is ScriptNotify.FailedToDetermineCards -> {
            var msg = context.getString(R.string.failed_to_determine_card, action.cards)
            if (action.unknownCardTypes) {
                msg += "\n" + context.getString(R.string.unknown_card_type)
            }
            if (action.unknownServants) {
                msg += "\n" + context.getString(R.string.unknown_servant_card)
            }

            toast(msg)

            Timber.d(msg)
        }

        is ScriptNotify.SupportListUpdatingIn -> {
            toast(
                context.getString(R.string.support_list_updated_in, action.time.toString(DurationUnit.SECONDS, 0)),
            )
        }

        is ScriptNotify.WaitForAPRegen -> {
            toast(
                context.getString(R.string.wait_ap_regen_toast_message, action.minutes),
            )
        }

        ScriptNotify.CreatingBlueApples -> {
            toast(context.getString(R.string.creating_blue_apples_toast))
        }

        is ScriptNotify.BetweenRuns -> {
            val msg = makeRefillAndRunsMessage(
                timesRefilled = action.refills,
                timesRan = action.runs,
                ceDropCount = action.ceDrops,
            )

            toast(msg)
        }

        is ScriptNotify.BondLevelUp -> {
            notify(
                context.getString(R.string.bond_level_up),
            )
        }

        is ScriptNotify.AiPlannerUnavailable -> {
            toast(
                context.getString(R.string.ai_planner_unavailable, action.consecutiveTurns),
            )
        }

        is ScriptNotify.SpamV2PlannerUnavailable -> {
            toast(
                context.getString(R.string.spam_v2_planner_unavailable, action.streak),
            )
        }

        is ScriptNotify.ManualRecoveryNeeded -> {
            // Silent: show a non-blocking toast and let the script keep running.
            // A blocking dialog would halt the entire farming session waiting for
            // manual input, which is exactly what the user does not want.
            toast(action.description)
        }

        ScriptNotify.ExFeaturesNoLlmKey -> {
            toast(
                "EX Features is ON but no LLM key is configured — AI will not run. " +
                    "Add a key in Settings → AI / LLM or turn off EX Features.",
            )
        }
    }

    private fun makeRefillAndRunsMessage(timesRan: Int, timesRefilled: Int, ceDropCount: Int) = buildString {
        val perServerConfigPref = prefs.selectedServerConfigPref

        if (perServerConfigPref.shouldLimitRuns && perServerConfigPref.limitRuns > 0) {
            appendLine(
                context.getString(R.string.times_ran_out_of, timesRan, perServerConfigPref.limitRuns),
            )
        }

        if (ceDropCount > 0) {
            appendLine(
                context.getString(R.string.ces_dropped, ceDropCount),
            )
        }

        if (perServerConfigPref.resources.isNotEmpty()) {
            val refillRepetitions = perServerConfigPref.currentAppleCount
            if (refillRepetitions > 0) {
                appendLine(
                    context.getString(R.string.refills_used_out_of, timesRefilled, refillRepetitions),
                )
            }
        }
    }.trimEnd()
}
