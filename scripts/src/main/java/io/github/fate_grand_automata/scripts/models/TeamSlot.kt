package io.github.fate_grand_automata.scripts.models

sealed class TeamSlot(val position: Int) {
    object A : TeamSlot(1)
    object B : TeamSlot(2)
    object C : TeamSlot(3)
    object D : TeamSlot(4)
    object E : TeamSlot(5)
    object F : TeamSlot(6)

    object Unknown : TeamSlot(0)

    /**
     * Stable label ("A".."F", "Unknown") used for AI prompt slot keys, KB slot matching and
     * debug-sidecar keys. Implemented as literal strings instead of `::class.simpleName`
     * because R8 renames the objects in minified release builds, which silently broke every
     * literal slot-name comparison downstream.
     */
    val name: String
        get() = when (this) {
            TeamSlot.A -> "A"
            TeamSlot.B -> "B"
            TeamSlot.C -> "C"
            TeamSlot.D -> "D"
            TeamSlot.E -> "E"
            TeamSlot.F -> "F"
            TeamSlot.Unknown -> "Unknown"
        }

    override fun toString() = "[$position]"

    companion object {
        val list by lazy {
            listOf(A, B, C, D, E, F)
        }
    }
}
