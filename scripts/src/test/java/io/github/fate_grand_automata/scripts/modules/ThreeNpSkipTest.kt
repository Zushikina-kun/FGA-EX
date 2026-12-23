package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.scripts.ICardPicker
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IImageLoader
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.locations.Locations
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.SpamConfigPerTeamSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies the G1 fast-path: when scripted + spam NPs cover all 3 card slots and
 * [NPUsage.cardsBeforeNP] == 0, [Card.clickCommandCards] must skip [CardParser.parse]
 * and tap only the NPs.
 */
class ThreeNpSkipTest {
    private val api = mockk<IFgoAutomataApi>(relaxed = true)
    private val servantTracker = mockk<ServantTracker>(relaxed = true)
    private val state = BattleState()
    private val spamConfig = mockk<SpamConfigPerTeamSlot>(relaxed = true)
    private val caster = mockk<Caster>(relaxed = true)
    private val parser = mockk<CardParser>(relaxed = true)
    private val priority = mockk<FaceCardPriority>(relaxed = true)
    private val battleConfig = mockk<IBattleConfig>(relaxed = true)
    private val aiCardPicker = mockk<ICardPicker>(relaxed = true)
    private val messages = mockk<IScriptMessages>(relaxed = true)

    private val card by lazy {
        every { api.messages } returns messages
        every { api.images } returns mockk<IImageLoader>(relaxed = true)
        every { api.locations } returns mockk<Locations>(relaxed = true)
        every { servantTracker.deployed } returns emptyMap()

        Card(api, servantTracker, state, spamConfig, caster, parser, priority, battleConfig, aiCardPicker)
    }

    private val threeNps = setOf(CommandCard.NP.A, CommandCard.NP.B, CommandCard.NP.C)

    @Test
    fun `allSlotsCoveredByNps is true when 3 scripted NPs and no cards before NP`() {
        every { servantTracker.deployed } returns emptyMap()
        val npUsage = NPUsage(nps = threeNps, cardsBeforeNP = 0)
        // No spam NPs (deployed is empty map)
        assertTrue(card.allSlotsCoveredByNps(npUsage))
    }

    @Test
    fun `allSlotsCoveredByNps is false when fewer than 3 NPs`() {
        val npUsage = NPUsage(nps = setOf(CommandCard.NP.A, CommandCard.NP.B), cardsBeforeNP = 0)
        assertFalse(card.allSlotsCoveredByNps(npUsage))
    }

    @Test
    fun `allSlotsCoveredByNps is false when cardsBeforeNP is nonzero`() {
        val npUsage = NPUsage(nps = threeNps, cardsBeforeNP = 1)
        assertFalse(card.allSlotsCoveredByNps(npUsage))
    }

    @Test
    fun `clickCommandCards with 3 NPs skips parser and uses NPs`() {
        every { messages.log(any()) } just Runs
        // Detection must confirm all 3 NPs are on screen for the G1 fast-path to fire.
        every { servantTracker.npCardsDetectedUsingServantFaces() } returns threeNps
        val npUsage = NPUsage(nps = threeNps, cardsBeforeNP = 0)

        card.clickCommandCards(emptyList(), npUsage)

        // Parser must not be called
        verify(exactly = 0) { parser.parse() }

        // All 3 NPs must be tapped
        verify { caster.use(CommandCard.NP.A) }
        verify { caster.use(CommandCard.NP.B) }
        verify { caster.use(CommandCard.NP.C) }
    }

    @Test
    fun `clickCommandCards drops NP not on screen and pads with face cards`() {
        every { messages.log(any()) } just Runs
        // Only NP.A and NP.B are detected; NP.C is not on screen (gauge not charged).
        every { servantTracker.npCardsDetectedUsingServantFaces() } returns setOf(CommandCard.NP.A, CommandCard.NP.B)
        every { priority.sort(any(), any(), any()) } returns emptyList()
        val npUsage = NPUsage(nps = threeNps, cardsBeforeNP = 0)

        card.clickCommandCards(emptyList(), npUsage)

        // NP.C must NOT be tapped — it was not detected.
        verify(exactly = 0) { caster.use(CommandCard.NP.C) }
        // NP.A and NP.B were detected and tapped.
        verify { caster.use(CommandCard.NP.A) }
        verify { caster.use(CommandCard.NP.B) }
    }

    @Test
    fun `clickCommandCards with fewer than 3 NPs calls parser normally`() {
        every { messages.log(any()) } just Runs
        every { priority.sort(any(), any(), any()) } returns emptyList()
        every { servantTracker.npCardsDetectedUsingServantFaces() } returns setOf(CommandCard.NP.A)

        val npUsage = NPUsage(nps = setOf(CommandCard.NP.A), cardsBeforeNP = 0)

        card.clickCommandCards(emptyList(), npUsage)

        // With fewer than 3 NPs the normal path runs, which calls pickCards → priority.sort
        verify { priority.sort(any(), any(), any()) }
    }
}
