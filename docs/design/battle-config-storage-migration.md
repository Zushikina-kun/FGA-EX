# Battle-Config Storage Migration

## Status: Design / Deferred

## Current state

Each battle config is stored in its own Android `SharedPreferences` file named by the config
UUID (e.g. `a1b2c3d4-…`).  The class that owns this is `BattleConfigCore` in
`prefs/src/main/java/…/prefs/core/BattleConfigCore.kt`.

```
prefs/core/
  BattleConfigCore.kt    ← opens getSharedPreferences(id, MODE_PRIVATE) per config
  PrefsCore.kt           ← keeps a battleConfigMap cache; battleConfigList is a StringSet
                             of all known UUIDs, also in SharedPreferences (main prefs file)
prefs/
  PreferencesImpl.kt     ← forBattleConfig() / addBattleConfig() / removeBattleConfig()
                             (removeBattleConfig calls context.deleteSharedPreferences(id))
```

The global `PreferencesImpl.removeBattleConfig` deletes the whole SharedPreferences file for
that config id.  Import/export goes through `BattleConfigCore.export()` / `import()` which
dump/load `sharedPrefs.all` as a plain `Map<String, *>`.

### Why this is a problem

- Configs cannot be backed up with a plain file manager — they are hidden in the app's
  private SharedPreferences directory.
- Moving a config between devices requires the in-app import/export flow.
- Naming a config requires setting a pref key *inside* the config's own SharedPreferences
  file; there is no self-contained config file that a user (or backup tool) can copy.

---

## Target state

Each config is a JSON file at:

```
<FGA storage root>/configs/<uuid>.json
```

The list of config IDs is derived by listing `configs/`.  The JSON schema matches the
existing `BattleConfigCore.export()` map so that the import/export code path is reused.

```
<StorageProvider root>/
  configs/
    a1b2c3d4-….json
    b5e6f7a8-….json
  support/           ← existing
  drops/             ← existing
```

### What changes

| Component | Current | Target |
|-----------|---------|--------|
| `StorageProvider` | provides root dir only | exposes `configsDir(): DocumentFile` (creates `configs/` on first access) |
| `BattleConfigCore` | opens `SharedPreferences(id)` | reads from `configs/<id>.json`; falls back to SharedPreferences if the file doesn't exist yet (migration window) |
| Write path | `SharedPreferences.edit { … }` via flow-preferences | serialize full config to JSON and write to file; *also* write SharedPreferences during the migration window |
| `PreferencesImpl.addBattleConfig` | adds UUID to StringSet pref | creates empty JSON file; UUID list is derived from `configsDir().listFiles()` |
| `PreferencesImpl.removeBattleConfig` | `deleteSharedPreferences(id)` | deletes `configs/<id>.json`; also calls `deleteSharedPreferences(id)` to clean up legacy data |
| `PreferencesImpl.battleConfigs` | reads from StringSet pref | lists `configs/` directory |

---

## Migration path

On first launch after the update (detected by a new migration-version preference):

1. Read `battleConfigList` from SharedPreferences (the existing UUID StringSet).
2. For each UUID, read the config's SharedPreferences and serialize it to JSON using the
   same map that `BattleConfigCore.export()` currently produces.
3. Write each JSON file to `configs/<uuid>.json`.
4. Mark the migration as complete so step 1–3 never run again.

During the migration window (migration not yet done *or* file missing), `BattleConfigCore`
falls back to reading from SharedPreferences so no data is lost if the migration is
interrupted mid-way.

After migration is confirmed complete, the SharedPreferences files for individual configs
become redundant.  They are **not** deleted automatically — a future cleanup step can remove
them once confidence in the new path is high.

---

## Blocking issue

`BattleConfigCore` uses flow-preferences (`PrefMaker`), which wraps every field as a
`Pref<T>` backed directly by a `SharedPreferences` instance.  The UI reads these `Pref<T>`
delegates as `StateFlow`s via Compose `collectAsState`.

Replacing the storage layer is therefore **not** a drop-in change.  The migration requires
one of:

a. **Replace flow-preferences with a file-backed implementation** that exposes the same
   `Pref<T>` / `Flow<T>` contract but reads/writes JSON instead of `SharedPreferences`.
   This is the cleanest path but requires a custom `Pref` implementation.

b. **Keep flow-preferences for live editing; flush to JSON on every write**.  A wrapper
   around `SharedPreferences.OnSharedPreferenceChangeListener` could trigger a full
   `export()` → JSON write whenever any key in the config changes.  This is simpler but
   writes the whole file on every keystroke.

Option (b) is the lower-risk approach for an initial implementation; option (a) is the
correct long-term design.

---

## Files to touch (non-exhaustive)

- `prefs/core/BattleConfigCore.kt` — add file read/write; migration fallback
- `prefs/core/PrefsCore.kt` — add `migrationVersion` pref; remove per-config SharedPrefs
  map after migration
- `prefs/PreferencesImpl.kt` — `addBattleConfig`, `removeBattleConfig`,
  `battleConfigs` list source
- `app/util/StorageProvider.kt` (or equivalent) — add `configsDir()`
- New: `prefs/core/BattleConfigMigration.kt` — one-time migration runner

---

## Related

- `docs/TODO-EX.md` — "Battle-config storage migration" item
- `prefs/src/main/java/…/prefs/ImportExport.kt` — existing JSON import/export helpers
  (the new file format reuses these)
