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
                    if (caster.canSpam(npSpamConfig.spam) &&
                        (state.stage + 1) in npSpamConfig.waves &&
                        (npSpamConfig.turns.isEmpty() || (state.turn + 1) in npSpamConfig.turns)
                    ) {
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

    private fun pickCards(
        cards: List<ParsedCard>,
        npUsage: NPUsage,
        enemyHpFills: Map<FieldSlot, Int?> = emptyMap(),
        forceDpsPriority: Boolean = false,
    ): List<CommandCard.Face> {
        fun <T> List<T>.inCurrentWave(default: T) = if (isNotEmpty()) {
            this[state.stage.coerceIn(indices)]
        } else {
            default
        }

        // When EX features are off, run the upstream ApplyBraveChains path only —
        // no AI card picker, no chain priority overrides.
        // forceDpsPriority=true (set by fallback mode) overrides the config to always
        // sort cards by servant priority so DPS cards come first.
        // If servant priority is not configured, falls through to card-type priority
        // which naturally puts Buster cards first — still better than random order.
        if (!prefs.useExFeatures) {
            val cardsOrderedByPriority = priority.sort(
                cards,
                state.stage,
                useServantPriority = forceDpsPriority ||
                    battleConfig.useServantPriority.inCurrentWave(false),
            )
            val braveChains = battleConfig.braveChains.inCurrentWave(BraveChainEnum.None)
                .let { if (it == BraveChainEnum.Always) BraveChainEnum.WithNP else it }
            return ApplyBraveChains.pick(
                cards = cardsOrderedByPriority,
                npUsage = npUsage,
                braveChains = braveChains,
                rearrange = battleConfig.rearrangeCards.inCurrentWave(false),
            ).map { it.card }
        }

        // --- EX features path ---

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
                        enemyHpFills = enemyHpFills,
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

    fun clickCommandCards(
        cards: List<ParsedCard>,
        npUsage: NPUsage,
        enemyHpFills: Map<FieldSlot, Int?> = emptyMap(),
        forceDpsPriority: Boolean = false,
    ) {
        // Snapshot spamNps once so all checks in this method use the same set.
        val spamNpsSnapshot = spamNps
        val allNps = npUsage.nps + spamNpsSnapshot

        // ── UPSTREAM ORIGINAL path (EX features off) ─────────────────────────────────────
        // Identical to upstream FGA. pickCards returns 5 items sorted by priority;
        // take(3) is the safety cap; drop(cardsBeforeNP) gives the after-NP face cards.
        // ApplyBraveChains sizes the list correctly because it receives the same npUsage
        // used to determine NP slots, so the two counts are always consistent.
        if (!prefs.useExFeatures) {
            val pickedCards = pickCards(cards, npUsage, forceDpsPriority = forceDpsPriority).take(3)

            if (npUsage.cardsBeforeNP > 0) {
                pickedCards.take(npUsage.cardsBeforeNP)
                    .also { messages.log(ScriptLog.ClickingCards(it)) }
                    .forEach { caster.use(it) }
            }

            if (allNps.isNotEmpty()) {
                allNps
                    .also { messages.log(ScriptLog.ClickingNPs(it)) }
                    .forEach { caster.use(it) }
            }

            pickedCards.drop(npUsage.cardsBeforeNP)
                .also { messages.log(ScriptLog.ClickingCards(it)) }
                .forEach { caster.use(it) }

            messages.log(
                ScriptLog.TurnComplete(
                    npCount = allNps.size,
                    faceCardCount = pickedCards.size,
                ),
            )
            return
        }
        // ── END UPSTREAM ORIGINAL ─────────────────────────────────────────────────────────

        // EX features path. Mirrors the upstream tap shape — take(3) face cards and tap the
        // full drop(cardsBeforeNP) tail after the NPs — because sizing face taps as
        // (3 − NP taps) assumes every NP tap selects. An uncharged spam NP is silently
        // ignored by the game, which left the card screen short of its 3 selections and
        // stalled the run. The game ignores taps made after the 3rd selection, so
        // over-tapping is harmless; under-tapping is fatal. Same reasoning removed the old
        // G1 fast path (3 NP taps, zero face taps) above.
        val npsToTap = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = battleConfig.dpsNpLast,
            useServantPriority = battleConfig.useServantPriority,
            servantPriority = battleConfig.servantPriority,
            deployed = servantTracker.deployed,
            waveIndex = state.stage,
        )

        val pickedCards = pickCards(cards, npUsage, enemyHpFills).take(3)

        val cardsBeforeNp = pickedCards.take(npUsage.cardsBeforeNP)
        if (cardsBeforeNp.isNotEmpty()) {
            messages.log(ScriptLog.ClickingCards(cardsBeforeNp))
            cardsBeforeNp.forEach { caster.use(it) }
        }

        if (npsToTap.isNotEmpty()) {
            messages.log(ScriptLog.ClickingNPs(npsToTap))
            npsToTap.forEach { caster.use(it) }
        }

        val cardsAfterNp = pickedCards.drop(npUsage.cardsBeforeNP)
        if (cardsAfterNp.isNotEmpty()) {
            messages.log(ScriptLog.ClickingCards(cardsAfterNp))
            cardsAfterNp.forEach { caster.use(it) }
        }

        // Pad-to-3 safety net. pickCards-derived spares can fall short when the hand has
        // several unreadable/stunned cards (FaceCardPriority drops them without padding),
        // so fall back to the raw parsed hand in click order — tapping an unknown-type card
        // still selects it. Only truly stunned cards are dead taps, and one extra tap beyond
        // the 3rd selection is ignored by the game anyway.
        val tappedFaceCards = cardsBeforeNp + cardsAfterNp
        val totalTaps = npsToTap.size + tappedFaceCards.size
        if (totalTaps < 3) {
            val alreadyTapped = tappedFaceCards.toSet()
            val pickDerived = pickCards(cards, NPUsage.none)
                .filter { it !in alreadyTapped }
            val spareCards = (pickDerived + cards.map { it.card }.filter { it !in alreadyTapped && it !in pickDerived })
                .distinct()
                .take(3 - totalTaps)
            if (spareCards.isNotEmpty()) {
                messages.log(
                    ScriptLog.AutoRecovered(
                        "Pad-to-3: adding ${spareCards.size} face card(s) to complete 3-card selection.",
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

    // detected() is used in the EX chain-priority path (Card.pickCards). It is deliberately NOT used to gate the main NP tap sequence —
    // the 7.5/7.6 regression showed that filtering on unverified coordinates silently drops charged NPs. See v3094-ex.7.7 in CHANGELOG-EX.md.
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
