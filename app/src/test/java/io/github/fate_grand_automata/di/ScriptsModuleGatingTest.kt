package io.github.fate_grand_automata.di

import io.github.fate_grand_automata.di.script.ScriptsModuleGating
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Tests the pure gating logic in ScriptsModuleGating.
 * No Android or Hilt deps — the logic lives in a plain object.
 */
class ScriptsModuleGatingTest {

    // --- hasLlmKey ---

    @Test
    fun `hasLlmKey is false when all keys are blank`() {
        assertFalse(ScriptsModuleGating.hasLlmKey("", "", "", ""))
    }

    @Test
    fun `hasLlmKey is true when openRouterKey is set`() {
        assertTrue(ScriptsModuleGating.hasLlmKey(openRouterKey = "key", "", "", ""))
    }

    @Test
    fun `hasLlmKey is true when geminiKey is set`() {
        assertTrue(ScriptsModuleGating.hasLlmKey("", geminiKey = "key", "", ""))
    }

    @Test
    fun `hasLlmKey is true when groqKey is set`() {
        assertTrue(ScriptsModuleGating.hasLlmKey("", "", groqKey = "key", ""))
    }

    @Test
    fun `hasLlmKey is true when customUrl is set`() {
        assertTrue(ScriptsModuleGating.hasLlmKey("", "", "", customUrl = "http://localhost:11434"))
    }

    @Test
    fun `hasLlmKey is false when all keys are whitespace`() {
        assertFalse(ScriptsModuleGating.hasLlmKey("  ", " ", "\t", ""))
    }

    // --- shouldUseAiSkillAdvisor ---

    @Test
    fun `shouldUseAiSkillAdvisor is false when no key`() {
        assertFalse(ScriptsModuleGating.shouldUseAiSkillAdvisor(hasKey = false, useAiSkillFallback = true))
    }

    @Test
    fun `shouldUseAiSkillAdvisor is false when toggle is off`() {
        assertFalse(ScriptsModuleGating.shouldUseAiSkillAdvisor(hasKey = true, useAiSkillFallback = false))
    }

    @Test
    fun `shouldUseAiSkillAdvisor is true when key present and toggle on`() {
        assertTrue(ScriptsModuleGating.shouldUseAiSkillAdvisor(hasKey = true, useAiSkillFallback = true))
    }

    @Test
    fun `shouldUseAiSkillAdvisor is false when both are false`() {
        assertFalse(ScriptsModuleGating.shouldUseAiSkillAdvisor(hasKey = false, useAiSkillFallback = false))
    }

    // --- shouldUseAiCardPicker ---

    @Test
    fun `shouldUseAiCardPicker is false when no key`() {
        assertFalse(ScriptsModuleGating.shouldUseAiCardPicker(hasKey = false, useAiCardPicker = true))
    }

    @Test
    fun `shouldUseAiCardPicker is false when toggle is off`() {
        assertFalse(ScriptsModuleGating.shouldUseAiCardPicker(hasKey = true, useAiCardPicker = false))
    }

    @Test
    fun `shouldUseAiCardPicker is true when key present and toggle on`() {
        assertTrue(ScriptsModuleGating.shouldUseAiCardPicker(hasKey = true, useAiCardPicker = true))
    }

    @Test
    fun `shouldUseAiCardPicker is false when both are false`() {
        assertFalse(ScriptsModuleGating.shouldUseAiCardPicker(hasKey = false, useAiCardPicker = false))
    }

    // --- shouldUseAiTurnPlanner ---

    @Test
    fun `shouldUseAiTurnPlanner is false when no key`() {
        assertFalse(ScriptsModuleGating.shouldUseAiTurnPlanner(hasKey = false, useAiAutoMode = true))
    }

    @Test
    fun `shouldUseAiTurnPlanner is false when toggle is off`() {
        assertFalse(ScriptsModuleGating.shouldUseAiTurnPlanner(hasKey = true, useAiAutoMode = false))
    }

    @Test
    fun `shouldUseAiTurnPlanner is true when key present and toggle on`() {
        assertTrue(ScriptsModuleGating.shouldUseAiTurnPlanner(hasKey = true, useAiAutoMode = true))
    }

    @Test
    fun `shouldUseAiTurnPlanner is false when both are false`() {
        assertFalse(ScriptsModuleGating.shouldUseAiTurnPlanner(hasKey = false, useAiAutoMode = false))
    }

    @Test
    fun `shouldUseAiTurnPlanner is true when assist mode is on`() {
        assertTrue(
            ScriptsModuleGating.shouldUseAiTurnPlanner(
                hasKey = true,
                useAiAutoMode = false,
                useSpamV2 = false,
                useAiAssistMode = true,
            ),
        )
    }

    @Test
    fun `shouldUseAiTurnPlanner is false when assist mode is on but no key`() {
        assertFalse(
            ScriptsModuleGating.shouldUseAiTurnPlanner(
                hasKey = false,
                useAiAutoMode = false,
                useSpamV2 = false,
                useAiAssistMode = true,
            ),
        )
    }

    @Test
    fun `shouldUseAiTurnPlanner is true when assist mode joins any other enabled toggle`() {
        assertTrue(
            ScriptsModuleGating.shouldUseAiTurnPlanner(
                hasKey = true,
                useAiAutoMode = true,
                useSpamV2 = false,
                useAiAssistMode = true,
            ),
        )
    }
}
