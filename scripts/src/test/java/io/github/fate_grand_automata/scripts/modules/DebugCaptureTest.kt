package io.github.fate_grand_automata.scripts.modules

import io.github.fate_grand_automata.IStorageProvider
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.IScriptMessages
import io.github.fate_grand_automata.scripts.ScriptLog
import io.github.fate_grand_automata.scripts.enums.CardAffinityEnum
import io.github.fate_grand_automata.scripts.enums.CardTypeEnum
import io.github.fate_grand_automata.scripts.models.CommandCard
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.NPUsage
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.models.TeamSlot
import io.github.fate_grand_automata.scripts.models.battle.BattleState
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.lib_automata.Pattern
import io.github.lib_automata.ScreenshotManager
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Tests the Debug Capture contract as seen from the battle path:
 *
 * 1. While the pref is off, neither entry point touches the screenshot manager, the gauge
 *    tracker or storage — zero overhead for normal farming.
 * 2. A turn with a pending pre-Attack screenshot saves exactly one PNG+sidecar pair whose
 *    JSON matches the documented calibration shape (wave, turn, timestamp, screenshot size,
 *    npGauges, npUsage, cards, deployedServants), with 1-based wave/turn labels.
 * 3. A turn without a pending pre-Attack screenshot is skipped — never captured from the
 *    post-Attack card screen — and the skip is visible as an auto-recovery log.
 * 4. A storage failure is swallowed and logged instead of reaching the battle path.
 */
class DebugCaptureTest {
    private val prefs = mockk<IPreferences>(relaxed = true)
    private val messages = mockk<IScriptMessages>(relaxed = true)
    private val api = mockk<IFgoAutomataApi>(relaxed = true)
    private val screenshotManager = mockk<ScreenshotManager>(relaxed = true)
    private val npGaugeTracker = mockk<NpGaugeTracker>(relaxed = true)
    private val storageProvider = mockk<IStorageProvider>(relaxed = true)
    private val state = BattleState()

    private fun buildCapture(enabled: Boolean): DebugCapture {
        every { api.prefs } returns prefs
        every { api.messages } returns messages
        every { prefs.debugCapture } returns enabled
        // Execute the useColor block instead of returning a relaxed default, so the capture
        // pipeline runs against the mocked ScreenshotManager.
        every { api.useColor(any<() -> Unit>()) } answers { firstArg<() -> Unit>().invoke() }
        return DebugCapture(api, screenshotManager, npGaugeTracker, storageProvider, state)
    }

    private fun ownedScreenshot(): Pattern {
        val shared = mockk<Pattern>(relaxed = true)
        val owned = mockk<Pattern>(relaxed = true)
        every { screenshotManager.getScreenshot() } returns shared
        every { shared.copy() } returns owned
        every { owned.width } returns 1280
        every { owned.height } returns 720
        return owned
    }

    private fun stubGauges() {
        every { npGaugeTracker.readAll() } returns mapOf("A" to 83, "B" to null, "C" to 0)
    }

    private fun stubSave() {
        every {
            storageProvider.saveDebugCapture(any(), any(), any(), any(), any())
        } just Runs
    }

    /** Drives the battle state to stage 1 / turn 1 (0-based), i.e. wave 2 / turn 2 (1-based). */
    private fun advanceToSecondWaveSecondTurn() {
        state.applyStartOffset(startWave = 1, startTurn = 1)
        state.nextStage()
        state.nextTurnWithOffset()
    }

    @Test
    fun `pref off — no screenshot, no gauge read, no storage call`() {
        val capture = buildCapture(enabled = false)

        capture.captureBattleScreen()
        capture.captureTurn(
            npUsage = NPUsage.none,
            cards = emptyList(),
            deployedServants = emptyMap(),
        )

        verify(exactly = 0) { screenshotManager.getScreenshot() }
        verify(exactly = 0) { npGaugeTracker.readAll() }
        verify(exactly = 0) { storageProvider.saveDebugCapture(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { messages.log(any<ScriptLog.AutoRecovered>()) }
    }

    @Test
    fun `pref on — a captured turn writes the documented sidecar shape`() {
        val capture = buildCapture(enabled = true)
        val owned = ownedScreenshot()
        stubGauges()
        stubSave()
        advanceToSecondWaveSecondTurn()

        capture.captureBattleScreen()

        val waveSlot = slot<Int>()
        val turnSlot = slot<Int>()
        val jsonSlot = slot<String>()
        every {
            storageProvider.saveDebugCapture(
                capture(waveSlot),
                capture(turnSlot),
                any(),
                any(),
                capture(jsonSlot),
            )
        } just Runs

        capture.captureTurn(
            npUsage = NPUsage(nps = setOf(CommandCard.NP.A), cardsBeforeNP = 2),
            cards = listOf(
                ParsedCard(
                    card = CommandCard.Face.A,
                    servant = TeamSlot.A,
                    fieldSlot = FieldSlot.A,
                    type = CardTypeEnum.Buster,
                    affinity = CardAffinityEnum.Weak,
                ),
            ),
            deployedServants = mapOf("A" to "B"),
        )

        // 1-based labels: 0-based stage 1 / turn 1 becomes wave 2 / turn 2.
        assertEquals(2, waveSlot.captured)
        assertEquals(2, turnSlot.captured)

        val json = jsonSlot.captured
        assertTrue("\"wave\": 2" in json, json)
        assertTrue("\"turn\": 2" in json, json)
        assertTrue("\"timestamp\": " in json, json)
        assertTrue("\"screenshotWidth\": 1280" in json, json)
        assertTrue("\"screenshotHeight\": 720" in json, json)
        assertTrue("\"npGauges\": {\"A\": 83, \"B\": null, \"C\": 0}" in json, json)
        assertTrue("\"npUsage\": {\"nps\": [\"4\"], \"cardsBeforeNP\": 2}" in json, json)
        assertTrue("\"card\": \"1\", \"type\": \"Buster\", \"affinity\": \"Weak\"" in json, json)
        assertTrue("\"deployedServants\": {\"A\": \"B\"}" in json, json)

        // Ownership passes to storage, which closes the pattern.
        verify(exactly = 1) { storageProvider.saveDebugCapture(any(), any(), any(), any(), any()) }
        verify(exactly = 0) { messages.log(any<ScriptLog.AutoRecovered>()) }
    }

    @Test
    fun `pref on — no pending pre-Attack screenshot means the turn is skipped, not captured late`() {
        val capture = buildCapture(enabled = true)
        stubSave()

        capture.captureTurn(
            npUsage = NPUsage.none,
            cards = emptyList(),
            deployedServants = emptyMap(),
        )

        // No fallback screenshot from the post-Attack card screen.
        verify(exactly = 0) { screenshotManager.getScreenshot() }
        verify(exactly = 0) { storageProvider.saveDebugCapture(any(), any(), any(), any(), any()) }
        verify { messages.log(any<ScriptLog.AutoRecovered>()) }
    }

    @Test
    fun `pref on — captureBattleScreen failure logs an auto-recovery and skips the turn`() {
        val capture = buildCapture(enabled = true)
        every { screenshotManager.getScreenshot() } throws RuntimeException("no projection")

        capture.captureBattleScreen()
        capture.captureTurn(
            npUsage = NPUsage.none,
            cards = emptyList(),
            deployedServants = emptyMap(),
        )

        verify(exactly = 0) { storageProvider.saveDebugCapture(any(), any(), any(), any(), any()) }
        verify { messages.log(any<ScriptLog.AutoRecovered>()) }
    }

    @Test
    fun `pref on — a storage failure never reaches the battle path`() {
        val capture = buildCapture(enabled = true)
        ownedScreenshot()
        stubGauges()
        every {
            storageProvider.saveDebugCapture(any(), any(), any(), any(), any())
        } throws RuntimeException("disk full")

        capture.captureBattleScreen()
        // Must return normally instead of throwing into the turn.
        capture.captureTurn(
            npUsage = NPUsage.none,
            cards = emptyList(),
            deployedServants = emptyMap(),
        )

        verify { messages.log(any<ScriptLog.AutoRecovered>()) }
    }

    @Test
    fun `pref on — discardPending releases an unconsumed screenshot instead of leaking it`() {
        val capture = buildCapture(enabled = true)
        val owned = ownedScreenshot()
        stubGauges()

        capture.captureBattleScreen()
        capture.discardPending()

        verify { owned.close() }

        // The discarded screenshot is not handed to storage afterwards.
        capture.captureTurn(
            npUsage = NPUsage.none,
            cards = emptyList(),
            deployedServants = emptyMap(),
        )
        verify(exactly = 0) { storageProvider.saveDebugCapture(any(), any(), any(), any(), any()) }
    }
}
