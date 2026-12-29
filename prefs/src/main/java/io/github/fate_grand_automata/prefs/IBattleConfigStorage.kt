package io.github.fate_grand_automata.prefs

/**
 * Abstracts file-level operations for battle configs so that [PreferencesImpl]
 * (in the prefs module) can delegate file creation/deletion to the app module
 * (which owns [StorageProvider] and [DocumentFile]).
 *
 * Implemented by `BattleConfigMigration` in `app/util/`.
 * When not set, [PreferencesImpl] falls back to the legacy SharedPreferences-only path.
 */
interface IBattleConfigStorage {
    /**
     * Returns the UUIDs of all configs currently stored in the configs directory,
     * or null if the storage is not ready (e.g. no root dir chosen yet).
     */
    fun listConfigIds(): Set<String>?

    /**
     * Creates an empty placeholder JSON file for [uuid] in the configs directory.
     * Also wires the flush listener so subsequent writes go to the file.
     * No-op if the file already exists.
     */
    fun createConfig(uuid: String)

    /**
     * Deletes `configs/<uuid>.json` if it exists.
     */
    fun deleteConfig(uuid: String)
}
