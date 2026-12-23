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

    // EX addition: servant NP types for AI prompts. Pure read, no side effects.
    private fun servantNpTypes(): Map<String, String> =
        servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
            teamSlot.name to
                battleConfig.enrichNpDescription(fieldSlot.name, servantTracker.getNpCardType(teamSlot).name)
        }

    /**
     * Kept for test compatibility. Battle.kt no longer calls this directly — it always passes
     * real cards to clickCommandCards, which handles the G1 fast-path internally using one
     * consistent spamNps snapshot (eliminating the race condition that caused freezes).
     */
    fun allSlotsCoveredByNps(npUsage: NPUsage): Boolean {
        val allNps = npUsage.nps + spamNps
        return npUsage.cardsBeforeNP == 0 && allNps.size >= 3
    }

    private fun pickCards(cards: List<ParsedCard>, npUsage: NPUsage): List<CommandCard.Face> {
        fun <T> List<T>.inCurrentWave(default: T) = if (isNotEmpty()) {
            this[state.stage.coerceIn(indices)]
        } else {
            default
        }

        // EX addition: AI card picker as optional override for cardsOrderedByPriority.
        // When it succeeds, returns aiChosen + remaining (same 5-item contract as ApplyBraveChains).
        // When it fails or is off, falls through to priority.sort() exactly as upstream.
        val cardsOrderedByPriority = run {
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
                    // Must return ALL 5 items with AI-chosen first, same as ApplyBraveChains.pick().
                    // This is critical: clickCommandCards uses take(3) + drop(cardsBeforeNP) which
                    // requires the full list to work correctly.
                    if (aiPick != null && aiPick.size == 3 && aiPick.all { it in cards.indices }) {
                        val aiChosen = aiPick.map { cards[it] }
                        val remaining = cards - aiChosen.toSet()
                        return (aiChosen + remaining).map { it.card }
                    }
                } catch (_: Exception) {
                    // Fall through to priority.sort()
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
            val npUsageToUse = NPUsage(
                (npUsage.nps + spamNps.detected())
                    .take((3 - npUsage.cardsBeforeNP).coerceAtLeast(0))
                    .toSet(),
                npUsage.cardsBeforeNP,
            )
            val npTypes = npUsageToUse.nps.associate { it.toFieldSlot() to it.type() }
            val chainPriority = battleConfig.chainPriority.enabledAtWave(state.stage)
            val effectiveBraveChain = braveChainsPerWave.inCurrentWave(BraveChainEnum.None)

            // EX addition: new chain modes live in ApplyBraveChains, not AttackPriorityHandler.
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

            // Upstream original AttackPriorityHandler path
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

        // Upstream original ApplyBraveChains path
        val braveChains = braveChainsPerWave.inCurrentWave(BraveChainEnum.None)
            .let { if (it == BraveChainEnum.Always) BraveChainEnum.WithNP else it }
        return ApplyBraveChains.pick(
            cards = cardsOrderedByPriority,
            npUsage = npUsage,
            braveChains = braveChains,
            rearrange = rearrangeCardsPerWave.inCurrentWave(false),
        ).map { it.card }
    }

    fun clickCommandCards(cards: List<ParsedCard>, npUsage: NPUsage) {
        // Snapshot spamNps once so all checks in this method use the same set.
        val spamNpsSnapshot = spamNps
        val allNpsFromCommand = npUsage.nps + spamNpsSnapshot

        // EX fix: filter NPs to only those whose NP card is actually visible on screen.
        // This prevents phantom taps when the script commands an NP whose gauge isn't
        // charged — tapping empty space consumed a card slot and left the hand short.
        // The .detected() extension calls npCardsDetectedUsingServantFaces() under the hood.
        val allNps = allNpsFromCommand.detected()
        val droppedNpCount = allNpsFromCommand.size - allNps.size
        if (droppedNpCount > 0) {
            messages.log(
                ScriptLog.AutoRecovered(
                    "Dropped $droppedNpCount NP(s) not detected on screen (gauge not charged?); " +
                        "will fill slot(s) with face cards instead.",
                ),
            )
        }

        // Build an effective NPUsage that reflects only the detected NPs.
        // Keep cardsBeforeNP from the original command — if the NP itself was dropped it
        // just means more face cards will be needed, and the pad-to-3 step below handles that.
        val effectiveNpUsage = NPUsage(allNps, npUsage.cardsBeforeNP)

        // G1: when all 3 slots are filled by detected NPs, skip face card read entirely.
        if (effectiveNpUsage.cardsBeforeNP == 0 && allNps.size >= 3) {
            val npsToTap = orderNpsForOvercharge(
                allNps = allNps,
                dpsNpLast = battleConfig.dpsNpLast,
                useServantPriority = battleConfig.useServantPriority,
                servantPriority = battleConfig.servantPriority,
                deployed = servantTracker.deployed,
                waveIndex = state.stage,
            )
            val tapped = npsToTap.take(3)
            messages.log(ScriptLog.ClickingNPs(tapped))
            tapped.forEach { caster.use(it) }
            messages.log(ScriptLog.TurnComplete(npCount = tapped.size, faceCardCount = 0))
            return
        }

        // pickCards uses effectiveNpUsage so face card count is sized for the NPs
        // that are actually going to fire (not phantom ones).
        val pickedCards = pickCards(cards, effectiveNpUsage).take(3)

        val npsToTap = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = battleConfig.dpsNpLast,
            useServantPriority = battleConfig.useServantPriority,
            servantPriority = battleConfig.servantPriority,
            deployed = servantTracker.deployed,
            waveIndex = state.stage,
        )

        // Step 1: face cards before NP.
        val cardsBeforeNp = pickedCards.take(effectiveNpUsage.cardsBeforeNP)
        if (cardsBeforeNp.isNotEmpty()) {
            messages.log(ScriptLog.ClickingCards(cardsBeforeNp))
            cardsBeforeNp.forEach { caster.use(it) }
        }

        // Step 2: NPs — only the detected ones, reordered for overcharge if dpsNpLast enabled.
        if (npsToTap.isNotEmpty()) {
            messages.log(ScriptLog.ClickingNPs(npsToTap))
            npsToTap.forEach { caster.use(it) }
        }

        // Step 3: remaining face cards after NP.
        val cardsAfterNp = pickedCards.drop(effectiveNpUsage.cardsBeforeNP)
        if (cardsAfterNp.isNotEmpty()) {
            messages.log(ScriptLog.ClickingCards(cardsAfterNp))
            cardsAfterNp.forEach { caster.use(it) }
        }

        // Pad-to-3: if total taps are fewer than 3 (can happen when NPs were dropped or
        // pickCards returned fewer cards), fill up to 3 from the remaining unused face cards.
        // This ensures the game always receives a full 3-card selection, never getting stuck.
        val tappedFaceCards = cardsBeforeNp + cardsAfterNp
        val totalTaps = tappedFaceCards.size + npsToTap.size
        if (totalTaps < 3) {
            val alreadyTapped = tappedFaceCards.toSet()
            val spareCards = pickedCards
                .filter { it !in alreadyTapped }
                .let { remaining ->
                    // If pickedCards is exhausted, pull from the full sorted face card list.
                    if (remaining.size < 3 - totalTaps) {
                        val allFaceCards = pickCards(cards, NPUsage.none)
                        (remaining + allFaceCards.filter { it !in alreadyTapped }).distinct()
                    } else {
                        remaining
                    }
                }
                .take(3 - totalTaps)
            if (spareCards.isNotEmpty()) {
                messages.log(
                    ScriptLog.AutoRecovered(
                        "Pad-to-3: tapping ${spareCards.size} extra face card(s) to complete 3-card selection.",
                    ),
                )
                messages.log(ScriptLog.ClickingCards(spareCards))
                spareCards.forEach { caster.use(it) }
            }
            messages.log(
                ScriptLog.TurnComplete(
                    npCount = npsToTap.size,
                    faceCardCount = tappedFaceCards.size + spareCards.size,
                ),
            )
        } else {
            messages.log(
                ScriptLog.TurnComplete(
                    npCount = npsToTap.size,
                    faceCardCount = tappedFaceCards.size,
                ),
            )
        }
    }

    fun CommandCard.NP.type(): CardTypeEnum {
        val fieldSlot = this.toFieldSlot()
        val teamSlot = servantTracker.deployed[fieldSlot] ?: return CardTypeEnum.Unknown
        if (teamSlot is TeamSlot.Unknown) return CardTypeEnum.Unknown
        return servantTracker.getNpCardType(teamSlot)
    }

    // TODO: Use this to filter NPs for chain planning once NP card detection is reliable.
    fun NPUsage.detected(): NPUsage {
        val validNPs = (this.nps + spamNps).detected()
        return NPUsage(validNPs, this.cardsBeforeNP)
    }

    fun Set<CommandCard.NP>.detected(): Set<CommandCard.NP> {
        if (isEmpty()) return emptySet()
        val npCardsDetected = servantTracker.npCardsDetectedUsingServantFaces()
        return this
            .filter { it in npCardsDetected }
            .toSet()
    }
}

/**
 * EX addition: when [dpsNpLast] is true and 2+ NPs are queued, moves the highest-priority
 * servant's NP to the end so it fires last for maximum overcharge (OC2/OC3).
 * Pure function — does not change which NPs fire, only their order.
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

    val priorityEnabled = useServantPriority.getOrElse(waveIndex.coerceIn(useServantPriority.indices)) { false }

    val fieldSlotOrder: List<FieldSlot> = if (priorityEnabled) {
        val teamToField = deployed.entries.associate { (field, team) -> team to field }
        servantPriority.atWave(waveIndex).mapNotNull { teamToField[it] }
    } else {
        FieldSlot.list
    }

    val npByFieldSlot = allNps.associateBy { it.toFieldSlot() }
    val dpsFieldSlot = fieldSlotOrder.firstOrNull { it in npByFieldSlot } ?: return allNps.toList()
    val dpsNp = npByFieldSlot[dpsFieldSlot]!!
    return allNps.filter { it != dpsNp } + listOf(dpsNp)
}
