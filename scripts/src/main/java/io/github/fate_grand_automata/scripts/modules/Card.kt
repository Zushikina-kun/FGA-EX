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
import io.github.fate_grand_automata.scripts.models.ServantPriorityPerWave
import io.github.fate_grand_automata.scripts.models.SpamConfigPerTeamSlot
import io.github.fate_grand_automata.scripts.models.TeamSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.models.toFieldSlot
import io.github.fate_grand_automata.scripts.modules.attack.AttackPriorityHandler
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.enrichNpDescription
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

    private fun servantNpTypes(): Map<String, String> =
        servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
            teamSlot.name to
                battleConfig.enrichNpDescription(fieldSlot.name, servantTracker.getNpCardType(teamSlot).name)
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
                    val maxWaves = battleConfig.maxWaves
                    val aiPick = aiCardPicker.pick(
                        cards = cards,
                        npCards = npUsage.nps.map { it.toFieldSlot().position - 1 }.toSet(),
                        stage = state.stage,
                        turn = state.turn,
                        servantNpTypes = servantNpTypes(),
                        isFinalWave = state.stage >= maxWaves - 1,
                        waveCount = maxWaves,
                        braveChainEnum = battleConfig.braveChains.inCurrentWave(BraveChainEnum.None),
                    )
                    // AI picker returns 3 indices. Only use as many as there are face-card slots.
                    // Face-card slots = 3 - cardsBeforeNP - NPs-that-will-fire.
                    // npUsage.nps is what the script queued; spamNps adds more from spam config.
                    // We use npUsage.nps here (not allNps which includes spamNps) because
                    // spamNps are not known at pickCards time — they are added in clickCommandCards.
                    val npCount = npUsage.nps.size
                    val faceCardSlots = (3 - npUsage.cardsBeforeNP - npCount).coerceAtLeast(0)
                    if (aiPick != null && aiPick.isNotEmpty() && aiPick.all { it in cards.indices }) {
                        return aiPick.take(faceCardSlots).map { cards[it].card }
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
            val effectiveBraveChain = braveChainsPerWave.inCurrentWave(BraveChainEnum.None)
            // MightyChainPriority, QuickFirst, and BraveChainPriority are not fully handled
            // inside AttackPriorityHandler; delegate to ApplyBraveChains for those values so
            // they work consistently whether or not chain priority is enabled.
            if (effectiveBraveChain == BraveChainEnum.MightyChainPriority ||
                effectiveBraveChain == BraveChainEnum.QuickFirst ||
                effectiveBraveChain == BraveChainEnum.BraveChainPriority
            ) {
                return ApplyBraveChains.pick(
                    cards = cardsOrderedByPriority,
                    braveChains = effectiveBraveChain,
                    rearrange = rearrangeCardsPerWave.inCurrentWave(false),
                    npUsage = npUsageToUse,
                ).map { it.card }
            }
            return AttackPriorityHandler.pick(
                cards = cards,
                priorityOrder = cardsOrderedByPriority,
                npUsage = npUsageToUse,
                braveChainEnum = effectiveBraveChain,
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
        // Snapshot spamNps once to ensure consistent state across the method.
        val spamNpsSnapshot = spamNps
        val allNps = npUsage.nps + spamNpsSnapshot

        // G1 optimisation: when NPs fill all 3 slots, skip card reads entirely.
        if (npUsage.cardsBeforeNP == 0 && allNps.size >= 3) {
            val orderedForThreePath = orderNpsForOvercharge(
                allNps = allNps,
                dpsNpLast = battleConfig.dpsNpLast,
                useServantPriority = battleConfig.useServantPriority,
                servantPriority = battleConfig.servantPriority,
                deployed = servantTracker.deployed,
                waveIndex = state.stage,
            )
            orderedForThreePath.take(3)
                .also { messages.log(ScriptLog.ClickingNPs(allNps)) }
                .forEach { caster.use(it) }
            return
        }

        // UPSTREAM ORIGINAL — pickCards (via ApplyBraveChains/AttackPriorityHandler) already
        // returns the correct number of face cards for the available slots given npUsage.
        // Do NOT cap pickedCards — the upstream take(3) is a safety upper-bound only.
        val pickedCards = pickCards(cards, npUsage).take(3)

        // NP tap order — only affected by dpsNpLast, not by count.
        val npsToTap = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = battleConfig.dpsNpLast,
            useServantPriority = battleConfig.useServantPriority,
            servantPriority = battleConfig.servantPriority,
            deployed = servantTracker.deployed,
            waveIndex = state.stage,
        )

        // 1. Face cards before NP (upstream original)
        if (npUsage.cardsBeforeNP > 0) {
            pickedCards
                .take(npUsage.cardsBeforeNP)
                .also { messages.log(ScriptLog.ClickingCards(it)) }
                .forEach { caster.use(it) }
        }

        // 2. NPs (upstream original, with optional dpsNpLast reordering)
        if (npsToTap.isNotEmpty()) {
            npsToTap
                .also { messages.log(ScriptLog.ClickingNPs(allNps)) }
                .forEach { caster.use(it) }
        }

        // 3. Remaining face cards (upstream original — drop cardsBeforeNP from pickedCards)
        pickedCards
            .drop(npUsage.cardsBeforeNP)
            .also { messages.log(ScriptLog.ClickingCards(it)) }
            .forEach { caster.use(it) }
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

/**
 * When [dpsNpLast] is true and 2+ NPs are queued, moves the highest-priority servant's NP
 * to the end of the firing order so it receives maximum overcharge (OC2 or OC3).
 *
 * This is a pure function so it can be unit-tested without the full Hilt/Android wiring.
 *
 * @param allNps       the full set of NPs to fire this turn (scripted + spam)
 * @param dpsNpLast    value of the config toggle
 * @param useServantPriority  per-wave list of "is servant priority enabled?" flags
 * @param servantPriority  the per-wave TeamSlot priority order
 * @param deployed     current FieldSlot → TeamSlot mapping
 * @param waveIndex    0-based current wave index (state.stage)
 */
fun orderNpsForOvercharge(
    allNps: Set<CommandCard.NP>,
    dpsNpLast: Boolean,
    useServantPriority: List<Boolean>,
    servantPriority: ServantPriorityPerWave,
    deployed: Map<FieldSlot, TeamSlot>,
    waveIndex: Int,
): List<CommandCard.NP> {
    if (!dpsNpLast || allNps.size < 2) return allNps.toList()

    // Determine whether servant priority is enabled for this wave.
    val priorityEnabled = if (useServantPriority.isNotEmpty()) {
        useServantPriority[waveIndex.coerceIn(useServantPriority.indices)]
    } else {
        false
    }

    // Build field-slot firing order: either from servant priority or the default A, B, C order.
    val fieldSlotOrder: List<FieldSlot> = if (priorityEnabled) {
        val teamToField = deployed.entries.associate { (field, team) -> team to field }
        servantPriority.atWave(waveIndex).mapNotNull { teamSlot -> teamToField[teamSlot] }
    } else {
        FieldSlot.list
    }

    // The DPS field slot is the first slot in priority order that has a queued NP.
    val npByFieldSlot = allNps.associateBy { it.toFieldSlot() }
    val dpsFieldSlot = fieldSlotOrder.firstOrNull { it in npByFieldSlot } ?: return allNps.toList()
    val dpsNp = npByFieldSlot[dpsFieldSlot]!!

    // All other NPs first (preserve original Set iteration order), DPS NP last.
    return allNps.filter { it != dpsNp } + listOf(dpsNp)
}
