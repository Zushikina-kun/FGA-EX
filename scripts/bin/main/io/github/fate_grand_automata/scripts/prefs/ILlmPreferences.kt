package io.github.fate_grand_automata.scripts.prefs

interface ILlmPreferences {
    val llmOpenRouterKey: String
    val llmGeminiKey: String
    val llmGroqKey: String

    /** Custom local LLM base URL (e.g. http://192.168.1.5:11434/v1 for Ollama). Empty = disabled. */
    val llmCustomUrl: String
    val llmCustomModel: String
    val llmCustomKey: String

    /** Legacy single-URL pref — kept for backwards compatibility. */
    val llmBaseUrl: String
    val llmModelName: String
}
