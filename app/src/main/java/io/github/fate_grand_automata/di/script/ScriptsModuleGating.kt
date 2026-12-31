package io.github.fate_grand_automata.di.script

/**
 * Pure gating logic for ScriptsModule provider branches.
 * Lives in its own file so unit tests can import it without pulling in Hilt or Android deps.
 */
object ScriptsModuleGating {
    fun hasLlmKey(openRouterKey: String, geminiKey: String, groqKey: String, customUrl: String) =
        openRouterKey.isNotBlank() || geminiKey.isNotBlank() ||
            groqKey.isNotBlank() || customUrl.isNotBlank()

    fun shouldUseAiSkillAdvisor(hasKey: Boolean, useAiSkillFallback: Boolean) = hasKey && useAiSkillFallback

    fun shouldUseAiCardPicker(hasKey: Boolean, useAiCardPicker: Boolean) = hasKey && useAiCardPicker

    fun shouldUseAiTurnPlanner(
        hasKey: Boolean,
        useAiAutoMode: Boolean,
        useSpamV2: Boolean = false,
        useAiAssistMode: Boolean = false,
    ) = hasKey && (useAiAutoMode || useSpamV2 || useAiAssistMode)
}
