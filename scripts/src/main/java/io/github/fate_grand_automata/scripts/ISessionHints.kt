package io.github.fate_grand_automata.scripts

/**
 * Records post-run improvement hints derived from pattern analysis of completed battle data.
 * Implemented in the app module; injected into Battle via Hilt.
 * All operations are fire-and-forget and must never throw.
 */
interface ISessionHints {
    /**
     * Records a post-run improvement hint, scoped to one battle config when [configId] is
     * supplied so advice never leaks across configs/servants. A null [configId] writes to the
     * shared legacy store. Fire-and-forget, never throws.
     */
    fun recordHint(hint: String, configId: String? = null)
}
