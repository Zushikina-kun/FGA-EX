package io.github.fate_grand_automata.scripts

/**
 * Records post-run improvement hints derived from pattern analysis of completed battle data.
 * Implemented in the app module; injected into Battle via Hilt.
 * All operations are fire-and-forget and must never throw.
 */
interface ISessionHints {
    fun recordHint(hint: String) // fire-and-forget, never throws
}
