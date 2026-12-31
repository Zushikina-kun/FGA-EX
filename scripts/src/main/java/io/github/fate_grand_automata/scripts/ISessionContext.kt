package io.github.fate_grand_automata.scripts

/**
 * Provides a pre-computed session performance summary for the AI planner.
 * Implemented in the app module; injected into Battle via Hilt.
 * Returns null when fewer than 5 completed runs exist or history is unavailable.
 */
interface ISessionContext {
    val sessionSummary: String?
}
