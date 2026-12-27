package io.github.fate_grand_automata

import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.lib_automata.Pattern
import io.github.lib_automata.ScreenshotService
import java.io.File
import java.io.InputStream
import java.io.OutputStream

interface IStorageProvider {
    val supportImageTempDir: File

    fun writeSupportImage(kind: SupportImageKind, name: String): OutputStream

    fun readSupportImage(kind: SupportImageKind, name: String): List<InputStream>

    fun list(kind: SupportImageKind): List<String>

    /** Saves [patterns] as PNGs and closes them, so pass copies of a [ScreenshotService]'s shared screenshot. */
    fun dropScreenshot(patterns: List<Pattern>)

    /** Saves [pattern] as a PNG and closes it, so pass a copy of a [ScreenshotService]'s shared screenshot. */
    fun dropBondScreenShot(pattern: Pattern, server: GameServer = GameServers.default)

    /**
     * Saves a Debug Capture turn — a color screenshot of the battle screen plus its JSON sidecar —
     * as `w{wave}_t{turn}_{timestamp}.png` / `.json` in the debug/ folder. Closes [screenshotPng].
     */
    fun saveDebugCapture(wave: Int, turn: Int, timestamp: Long, screenshotPng: Pattern, sidecarJson: String)

    /**
     * For debugging images. Closes [image].
     */
    fun dump(name: String, image: Pattern)

    fun createNoMediaFile()
}
