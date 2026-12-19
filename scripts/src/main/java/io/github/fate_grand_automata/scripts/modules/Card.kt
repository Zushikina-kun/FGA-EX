package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.ICardPicker
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.SpamConfigPerTeamSlot
import io.github.fate_grand_automata.scripts.models.TeamSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.models.toFieldSlot
import io.github.fate_grand_automata.scripts.modules.attack.AttackPriorityHandler
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.lib_automata.dagger.ScriptScope
import javax.inject.Inject

@ScriptScope
class Card @Inject constructor(
    api: IFgoAutomataApi,
    private val servantTracker: ServantTracker,
    private val state: BattleState,
    private val spamConfig: SpamConfigPerTeamSlot,
    private val caster: Caster,
    private val parser: CardParser,
    private val priority: FaceCardPriority,
    private val battleConfig: IBattleConfig,
    private val aiCardPicker: ICardPicker,
) : IFgoAutomataApi by api {

    fun readCommandCards(): List<ParsedCard> = useSameSnapIn {
        parser.parse()
    }

    private val spamNps: Set<CommandCard.NP>
        get() =
            (FieldSlot.list.zip(CommandCard.NP.list))
                .mapNotNull { (servantSlot, np) ->
                    val teamSlot = servantTracker.deployed[servantSlot] ?: return@mapNotNull null
                    val npSpamConfig = spamConfig[teamSlot].np

                    if (caster.canSpam(npSpamConfig.spam) && (state.stage + 1) in npSpamConfig.waves) {
                        np
                    } else {
                        null
                    }
                }
                .toSet()

    private fun servantNpTypes(): Map<String, String> = servantTracker.deployed.entries.associate { (_, teamSlot) ->
        teamSlot.name to servantTracker.getNpCardType(teamSlot).name
    }

    private fun pickCards(cards: List<ParsedCard>, npUsage: NPUsage): List<CommandCard.Face> {
        fun <T> List<T>.inCurrentWave(default: T) = if (isNotEmpty()) {
            this[state.stage.coerceIn(indices)]
        } else {
            default
        }

        val cardsOrderedByPriority = run {
            // AI card picker: attempt, fall back to existing priority on null or any error
            if (battleConfig.useAiCardPicker) {
                try {
                    // Same final-wave derivation the AI turn planner uses, so both AI prompt
                    // paths agree on wave position for 2-wave and 4+-wave quests.
                    val maxWaves = battleConfig.maxWaves
                    val aiPick = aiCardPicker.pick(
                        cards = cards,
                        npCards = emptySet(),
                        stage = state.stage,
                        turn = state.turn,
                        servantNpTypes = servantNpTypes(),
                        isFinalWave = state.stage >= maxWaves - 1,
                        waveCount = maxWaves,
                    )
                    if (aiPick != null && aiPick.size == 3 && aiPick.all { it in cards.indices }) {
                        return aiPick.map { cards[it].card }
                    }
                } catch (e: Exception) {
                    // any error from AI picker falls through to existing logic
                }
            }

            priority.sort(
                cards,
                state.stage,
                useServantPriority = battleConfig.useServantPriority.inCurrentWave(false),
            )
        }

        val braveChainsPerWave = battleConfig.braveChains
        val rearrangeCardsPerWave = battleConfig.rearrangeCards

        val useChainPriority = battleConfig.useChainPriority.inCurrentWave(false)
        if (useChainPriority) {
            // Only the NPs that fit after the cards clicked before them are part of the attack
            val npUsageToUse = NPUsage(
                (npUsage.nps + spamNps.detected())
                    .take((3 - npUsage.cardsBeforeNP).coerceAtLeast(0))
                    .toSet(),
                npUsage.cardsBeforeNP,
            )

            val npTypes = npUsageToUse.nps.associate { it.toFieldSlot() to it.type() }
            val chainPriority = battleConfig.chainPriority.enabledAtWave(state.stage)
            return AttackPriorityHandler.pick(
                cards = cards,
                priorityOrder = cardsOrderedByPriority,
                npUsage = npUsageToUse,
                braveChainEnum = braveChainsPerWave.inCurrentWave(BraveChainEnum.None),
                chainPriority = chainPriority,
                rearrange = rearrangeCardsPerWave.inCurrentWave(false),
                npTypes = npTypes,
            ).map { it.card }
        }

        // Always is only offered with Chain Priority. Without it, a saved Always acts as With NP.
        val braveChains = braveChainsPerWave.inCurrentWave(BraveChainEnum.None)
            .let { if (it == BraveChainEnum.Always) BraveChainEnum.WithNP else it }
        return ApplyBraveChains.pick(
            cards = cardsOrderedByPriority,
            npUsage = npUsage,
            braveChains = braveChains,
            rearrange = rearrangeCardsPerWave.inCurrentWave(false),
        ).map { it.card }
    }

    /**
     * Returns true when scripted + spam NPs cover all 3 card slots and there are no face cards
     * to pick before them. In that case [clickCommandCards] skips [pickCards]/[CardParser.parse].
     */
    fun allSlotsCoveredByNps(npUsage: NPUsage): Boolean {
        val allNps = npUsage.nps + spamNps
        return npUsage.cardsBeforeNP == 0 && allNps.size >= 3
    }

    fun clickCommandCards(cards: List<ParsedCard>, npUsage: NPUsage) {
        // Snapshot spamNps once — it's a getter that re-evaluates every access,
        // so capturing it here ensures consistent state across the whole method.
        val spamNpsSnapshot = spamNps
        val allNps = npUsage.nps + spamNpsSnapshot

        // When NPs cover all 3 card slots there are no face-card slots to fill,
        // so skip pickCards() (which would invoke CardParser.parse()) entirely.
        if (npUsage.cardsBeforeNP == 0 && allNps.size >= 3) {
            val npsToClick = allNps.take(3)
            messages.log(ScriptLog.ClickingNPs(npsToClick.toSet()))
            npsToClick.forEach { caster.use(it) }
            return
        }

        val pickedCards = pickCards(cards, npUsage)
            .take(3)

        // Number of NP slots (capped at 3 minus face cards before NP)
        val npSlotsUsed = allNps.size.coerceAtMost((3 - npUsage.cardsBeforeNP).coerceAtLeast(0))
        // Face card slots remaining after cardsBeforeNP and NPs
        val faceCardsAfterNp = (3 - npUsage.cardsBeforeNP - npSlotsUsed).coerceAtLeast(0)

        if (npUsage.cardsBeforeNP > 0) {
            pickedCards
                .take(npUsage.cardsBeforeNP)
                .also { messages.log(ScriptLog.ClickingCards(it)) }
                .forEach { caster.use(it) }
        }

        if (allNps.isNotEmpty()) {
            allNps
                .take(npSlotsUsed)
                .also { messages.log(ScriptLog.ClickingNPs(it.toSet())) }
                .forEach { caster.use(it) }
        }

        // Remaining face cards after NP — ensure we always tap enough to complete the
        // 3-card attack sequence even if AI picker or priority returned fewer cards.
        val afterNpCards = pickedCards.drop(npUsage.cardsBeforeNP)
        if (afterNpCards.isNotEmpty()) {
            afterNpCards
                .take(faceCardsAfterNp.coerceAtLeast(afterNpCards.size))
                .also { messages.log(ScriptLog.ClickingCards(it)) }
                .forEach { caster.use(it) }
        } else if (faceCardsAfterNp > 0 && cards.isNotEmpty()) {
            // Safety fallback: if pickedCards ran out but we still need face cards
            // (e.g. AI picker returned fewer than expected), tap remaining available cards.
            cards.map { it.card }
                .filterNot { pickedCards.contains(it) }
                .take(faceCardsAfterNp)
                .also { messages.log(ScriptLog.ClickingCards(it)) }
                .forEach { caster.use(it) }
        }
    }

    fun CommandCard.NP.type(): CardTypeEnum {
        val fieldSlot = this.toFieldSlot()
        val teamSlot = servantTracker.deployed[fieldSlot] ?: return CardTypeEnum.Unknown
        if (teamSlot is TeamSlot.Unknown) return CardTypeEnum.Unknown
        return servantTracker.getNpCardType(teamSlot)
    }

    // TODO: Use this to filter NPs for chain planning once NP card detection is reliable.
    // This helper is intentionally unused for now. In pickCards, scripted NPs are assumed
    // ready and only spam NPs are filtered by detection.
    fun NPUsage.detected(): NPUsage {
        val validNPs = (this.nps + spamNps).detected()
        return NPUsage(validNPs, this.cardsBeforeNP)
    }

    fun Set<CommandCard.NP>.detected(): Set<CommandCard.NP> {
        // Matching the NP portraits is slow, so it is skipped when there are no NPs to check
        if (isEmpty()) return emptySet()
        val npCardsDetected = servantTracker.npCardsDetectedUsingServantFaces()
        return this
            .filter { it in npCardsDetected }
            .toSet()
    }
}
