package io.github.fate_grand_automata.scripts.prefs

interface ILlmPreferences {
    val llmOpenRouterKey: String
    val llmGeminiKey: String
    val llmGroqKey: String

    /** Custom local LLM base URL (e.g. http://192.168.1.5:11434/v1 for Ollama). Empty = disabled. */
    val llmCustomUrl: String
    val llmCustomModel: String
    val llmCustomKey: String

    /**
     * Base URL for the Laplace (Chaldea) quest/team-comp API.
     * Default: "https://laplace.chaldea.center/api/"
     * Used by [LaplaceService] once the integration is fully implemented.
     */
    val laplaceBaseUrl: String
}
