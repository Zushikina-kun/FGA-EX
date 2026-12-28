package io.github.lib_automata

/**
 * Interface for classes which can perform gestures.
 */
interface GestureService : AutoCloseable {
    /**
     * Swipes from one [Location] to another [Location].
     *
     * @param start the [Location] where the swipe should start
     * @param end the [Location] where the swipe should end
     */
    fun swipe(start: Location, end: Location)

    /**
     * Clicks on a given [location].
     *
     * @param location the location to click on
     * @param times the number of times to click
     */
    fun click(location: Location, times: Int = 1)

    /**
     * Long-presses on a given [location] for [durationMs] milliseconds.
     * Used for repeat-spin in lottery for faster box opening.
     *
     * @param location the location to long-press
     * @param durationMs how long to hold in milliseconds (default 2000ms)
     */
    fun longPress(location: Location, durationMs: Long = 2000L)
}
