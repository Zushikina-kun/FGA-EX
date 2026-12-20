package io.github.fate_grand_automata.scripts

import assertk.assertThat
import assertk.assertions.isEqualTo
import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.enums.CardAffinityEnum
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.TeamSlot
import io.github.fate_grand_automata.scripts.modules.ApplyBraveChains
import kotlin.test.Test

/**
 * Tests for BraveChainPriority, MightyChainPriority, and QuickFirst card chain modes.
 *
 * The input list passed to ApplyBraveChains.pick() represents cards already sorted by
 * FaceCardPriority (index 0 = highest priority, index 4 = lowest).
 */
class ChainPriorityTest {

    // ---- Helpers ----------------------------------------------------------------

    private fun card(face: CommandCard.Face, servant: TeamSlot, type: CardTypeEnum, stunned: Boolean = false) =
        ParsedCard(
            card = face,
            servant = servant,
            fieldSlot = FieldSlot.A,
            type = type,
            affinity = CardAffinityEnum.Normal,
            isStunned = stunned,
        )

    // Top-priority servant = Slot A. Cards A/B/C all belong to Slot A.
    private val dpsB1 = card(CommandCard.Face.A, TeamSlot.A, CardTypeEnum.Buster)
    private val dpsA2 = card(CommandCard.Face.B, TeamSlot.A, CardTypeEnum.Arts)
    private val dpsQ3 = card(CommandCard.Face.C, TeamSlot.A, CardTypeEnum.Quick)

    // Lower-priority servant = Slot B.
    private val subB4 = card(CommandCard.Face.D, TeamSlot.B, CardTypeEnum.Buster)
    private val subA5 = card(CommandCard.Face.E, TeamSlot.B, CardTypeEnum.Arts)

    // A second set where top servant only has 2 cards but sub-servant has 3.
    private val dpsB1b = card(CommandCard.Face.A, TeamSlot.A, CardTypeEnum.Buster)
    private val dpsA2b = card(CommandCard.Face.B, TeamSlot.A, CardTypeEnum.Arts)
    private val subB3b = card(CommandCard.Face.C, TeamSlot.B, CardTypeEnum.Buster)
    private val subA4b = card(CommandCard.Face.D, TeamSlot.B, CardTypeEnum.Arts)
    private val subQ5b = card(CommandCard.Face.E, TeamSlot.B, CardTypeEnum.Quick)

    // ---- BraveChainPriority -------------------------------------------------------

    /**
     * Top-priority servant (TeamSlot.A) has 3 non-stunned cards → those 3 must be picked first.
     */
    @Test
    fun braveChainPriority_topServantHas3Cards_picksThem() {
        // Sorted input: dps cards first (highest priority), then sub cards.
        val cards = listOf(dpsB1, dpsA2, dpsQ3, subB4, subA5)

        val result = ApplyBraveChains.pick(
            cards = cards,
            braveChains = BraveChainEnum.BraveChainPriority,
        )

        // First 3 must all belong to the top servant (TeamSlot.A).
        assertThat(result[0].servant).isEqualTo(TeamSlot.A)
        assertThat(result[1].servant).isEqualTo(TeamSlot.A)
        assertThat(result[2].servant).isEqualTo(TeamSlot.A)
    }

    /**
     * Top-priority servant only has 2 cards. A lower-priority servant happens to have 3.
     * BraveChainPriority must NOT pick the lower-priority servant's brave chain.
     * It falls through to WithNP behavior (no NP here → returns cards in priority order).
     */
    @Test
    fun braveChainPriority_topServantHas2Cards_doesNotPickLowerServantBrave() {
        // dpsB1b (TeamSlot.A) is highest priority, dpsA2b (TeamSlot.A) is second.
        // TeamSlot.B has 3 cards but is lower priority.
        val cards = listOf(dpsB1b, dpsA2b, subB3b, subA4b, subQ5b)

        val result = ApplyBraveChains.pick(
            cards = cards,
            braveChains = BraveChainEnum.BraveChainPriority,
        )

        // Result should NOT start with 3 TeamSlot.B cards.
        val firstThreeAllSub = result.take(3).all { it.servant == TeamSlot.B }
        assertThat(firstThreeAllSub).isEqualTo(false)

        // The first card must still be the highest-priority card (TeamSlot.A).
        assertThat(result[0].servant).isEqualTo(TeamSlot.A)
    }

    // ---- MightyChainPriority (Q+A+B) -------------------------------------------

    /**
     * All three card types (Q, A, B) are present → result must contain exactly one of each,
     * taken from the highest available priority (index-earliest in the sorted list).
     */
    @Test
    fun mightyChainPriority_allTypesPresent_picksOneOfEach() {
        // sorted: B(dps), A(dps), Q(dps), B(sub), A(sub)
        val cards = listOf(dpsB1, dpsA2, dpsQ3, subB4, subA5)

        val result = ApplyBraveChains.pick(
            cards = cards,
            braveChains = BraveChainEnum.MightyChainPriority,
        )

        val firstThree = result.take(3)
        val types = firstThree.map { it.type }.toSet()
        assertThat(types.contains(CardTypeEnum.Quick)).isEqualTo(true)
        assertThat(types.contains(CardTypeEnum.Arts)).isEqualTo(true)
        assertThat(types.contains(CardTypeEnum.Buster)).isEqualTo(true)

        // All three should come from the top-priority servant (TeamSlot.A) since it has all types.
        firstThree.forEach { assertThat(it.servant).isEqualTo(TeamSlot.A) }
    }

    /**
     * No Buster card available → Mighty Chain is not possible → falls through to WithNP behavior.
     * With no NP, the original sorted order is preserved.
     */
    @Test
    fun mightyChainPriority_missingBuster_fallsThrough() {
        // Only Q and A are available — no Buster.
        val c1 = card(CommandCard.Face.A, TeamSlot.A, CardTypeEnum.Quick)
        val c2 = card(CommandCard.Face.B, TeamSlot.A, CardTypeEnum.Arts)
        val c3 = card(CommandCard.Face.C, TeamSlot.B, CardTypeEnum.Quick)
        val c4 = card(CommandCard.Face.D, TeamSlot.B, CardTypeEnum.Arts)
        val c5 = card(CommandCard.Face.E, TeamSlot.B, CardTypeEnum.Quick)
        val cards = listOf(c1, c2, c3, c4, c5)

        val result = ApplyBraveChains.pick(
            cards = cards,
            braveChains = BraveChainEnum.MightyChainPriority,
        )

        // No Buster in result's first 3.
        assertThat(result.take(3).none { it.type == CardTypeEnum.Buster }).isEqualTo(true)
        // Falls through → first card is still the highest-priority card (TeamSlot.A Quick).
        assertThat(result[0].servant).isEqualTo(TeamSlot.A)
    }

    // ---- QuickFirst -----------------------------------------------------------

    /**
     * A Quick card is present → it must be the first card in the returned list.
     */
    @Test
    fun quickFirst_quickCardPresent_isFirstCard() {
        // dpsB1 is highest priority (index 0), but dpsQ3 is Quick.
        // The highest-priority Quick is dpsQ3 (TeamSlot.A).
        val cards = listOf(dpsB1, dpsA2, dpsQ3, subB4, subA5)

        val result = ApplyBraveChains.pick(
            cards = cards,
            braveChains = BraveChainEnum.QuickFirst,
        )

        assertThat(result[0].type).isEqualTo(CardTypeEnum.Quick)
        // It should be the first (highest-priority) Quick from the sorted list.
        assertThat(result[0]).isEqualTo(dpsQ3)
    }

    /**
     * No Quick card in the list → falls through to rearrange(cards.take(3)) behavior,
     * which preserves the original sorted order (no rearrange = false by default).
     */
    @Test
    fun quickFirst_noQuickCard_returnsSortedOrder() {
        // All Buster and Arts — no Quick cards.
        val c1 = card(CommandCard.Face.A, TeamSlot.A, CardTypeEnum.Buster)
        val c2 = card(CommandCard.Face.B, TeamSlot.A, CardTypeEnum.Arts)
        val c3 = card(CommandCard.Face.C, TeamSlot.B, CardTypeEnum.Buster)
        val c4 = card(CommandCard.Face.D, TeamSlot.B, CardTypeEnum.Arts)
        val c5 = card(CommandCard.Face.E, TeamSlot.B, CardTypeEnum.Buster)
        val cards = listOf(c1, c2, c3, c4, c5)

        val result = ApplyBraveChains.pick(
            cards = cards,
            braveChains = BraveChainEnum.QuickFirst,
        )

        // No Quick in result.
        assertThat(result.none { it.type == CardTypeEnum.Quick }).isEqualTo(true)
        // Priority order is preserved — highest-priority card is first.
        assertThat(result[0]).isEqualTo(c1)
        assertThat(result[1]).isEqualTo(c2)
        assertThat(result[2]).isEqualTo(c3)
    }
}
