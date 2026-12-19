package io.github.fate_grand_automata.scripts.prefs

interface ILlmPreferences {
    val llmBaseUrl: String
    val llmApiKey: String
    val llmModelName: String
}
