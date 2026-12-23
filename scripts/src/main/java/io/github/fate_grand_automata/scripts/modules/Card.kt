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
        // Snapshot spamNps once so both the G1 check and the NP tap list use the same set.
        val spamNpsSnapshot = spamNps
        val allNps = npUsage.nps + spamNpsSnapshot

        // G1: when all 3 slots are filled by NPs, skip face card read entirely.
        // This is safe because spamNpsSnapshot is consistent throughout this method.
        if (npUsage.cardsBeforeNP == 0 && allNps.size >= 3) {
            // EX addition: optional dpsNpLast reordering. Pure reorder, count unchanged.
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

        // pickCards returns all 5 input ParsedCard items as CommandCard.Face, chosen first.
        // take(3) is the upstream safety cap — it correctly limits to 3 face cards.
        val pickedCards = pickCards(cards, npUsage).take(3)

        // EX addition: optional dpsNpLast reordering. Does not change which NPs fire.
        val npsToTap = orderNpsForOvercharge(
            allNps = allNps,
            dpsNpLast = battleConfig.dpsNpLast,
            useServantPriority = battleConfig.useServantPriority,
            servantPriority = battleConfig.servantPriority,
            deployed = servantTracker.deployed,
            waveIndex = state.stage,
        )

        // Step 1: face cards before NP (upstream original)
        val cardsBeforeNp = pickedCards.take(npUsage.cardsBeforeNP)
        if (cardsBeforeNp.isNotEmpty()) {
            messages.log(ScriptLog.ClickingCards(cardsBeforeNp))
            cardsBeforeNp.forEach { caster.use(it) }
        }

        // Step 2: NPs — capped to the face-card slots not used by cardsBeforeNP.
        // Total slots = 3. Face slots before NP = cardsBeforeNP. NP slots = 3 - cardsBeforeNP.
        // We MUST NOT tap more NPs than fit, or the total exceeds 3 and the game freezes.
        val npSlotsAvailable = (3 - npUsage.cardsBeforeNP).coerceAtLeast(0)
        val npsActuallyTapped = npsToTap.take(npSlotsAvailable)
        if (npsActuallyTapped.isNotEmpty()) {
            messages.log(ScriptLog.ClickingNPs(npsActuallyTapped))
            npsActuallyTapped.forEach { caster.use(it) }
        }

        // Step 3: remaining face cards after NP.
        // Face cards after NP = 3 - cardsBeforeNP - NPs actually fired.
        val faceCardsAfterNp = (npSlotsAvailable - npsActuallyTapped.size).coerceAtLeast(0)
        val cardsAfterNp = pickedCards.drop(npUsage.cardsBeforeNP).take(faceCardsAfterNp)
        if (cardsAfterNp.isNotEmpty()) {
            messages.log(ScriptLog.ClickingCards(cardsAfterNp))
            cardsAfterNp.forEach { caster.use(it) }
        }

        messages.log(
            ScriptLog.TurnComplete(
                npCount = npsActuallyTapped.size,
                faceCardCount =
                cardsBeforeNp.size + cardsAfterNp.size,
            ),
        )
        // ── END UPSTREAM ORIGINAL ──────────────────────────────────────────────────────────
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
