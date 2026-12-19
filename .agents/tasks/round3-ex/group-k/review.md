# Group K review — NP level preference + detection stub (commit `174f873c`)

Reviewed `git show 174f873c` (full diff), the touched files at HEAD, unchanged call sites
(`PreferencesModule.kt`, `BattleConfigCore.kt`, `SupportModeDecider.kt`, `Support.kt`,
`SupportBoundsFinder.kt`, `app/.../ui/prefs/ListPreference.kt`, `Images.kt`,
`SupportScreenLocations.kt`, `docs/TODO-EX.md`), and the verification recorded in the commit
message (`spotlessApply`; `:scripts:test` + `:app:compileDebugKotlin` BUILD SUCCESSFUL, 310
tests / 0 failures, including `SupportNpLevelSelectionTest`, 2 passing). Suites were not
re-run, per instructions.

## K1 — no OCR, no guessed coordinates, documented stub
- `detectNpLevel(bounds)` in `SupportSelectionNpLevelChecker.kt` returns `null` unconditionally;
  the KDoc TODO names the NP1-NP5 badge templates and points at the real-device capture process
  in `docs/agents/coordinates.md` (file exists), and the class doc additionally references the
  deferred entry in `docs/TODO-EX.md`.
- Commit stat touches no `gradle/libs.versions.toml`, no `build.gradle.kts`, and nothing under
  `app/src/main/assets/`. A repo-wide search for `paddle` (case-insensitive) matches only the
  pre-existing deferred line in `docs/TODO-EX.md`; no binding, dependency, or code reference.
- `Images.kt` contains only card-type images (`NpBuster/NpArts/NpQuick`) and
  `BondCeEffectNP` — no NP-level badge templates. `SupportScreenLocations.kt` has no NP badge
  region (grand/bond/limit-break regions only), so the stub correctly guessed nothing.

## K2 — pref chain and UI
- Chain is complete and consistent with the mlb/mlbFallback pattern:
  `ISupportPreferences.preferMinNpLevel: Int` (scripts) → `SupportPrefsCore.preferMinNpLevel =
  maker.stringAsInt("support_pref_prefer_min_np_level")` placed directly under `mlbFallback`
  → `SupportPreferences` delegate `override val preferMinNpLevel by prefs.preferMinNpLevel`.
  `maker.stringAsInt` defaults to 0 (`PrefMaker.kt` line 24), matching the required default.
- Per-config storage comes for free because `BattleConfigCore` already instantiates
  `SupportPrefsCore(maker)` (line 196), and the script-facing binding is unchanged
  (`PreferencesModule.provideSupportPrefs` returns `battleConfig.support`), so both the global
  support prefs and each battle config expose the new pref without extra wiring.
- UI: `PreferredSupportScreen.kt` adds `config.preferMinNpLevel.ListPreference(...)` inside the
  Preferred Servants card, next to `maxAscended` (same visibility scope), with entries
  `(0..5).associateWith { it.toString() }`. The generic `Pref<T>.ListPreference` composable
  accepts `Pref<Int>` and `Map<Int, String>`, so this compiles and renders a numeric 0-5 picker.
- Strings `p_battle_config_support_prefer_min_np_level` (+ `_summary`) are in
  `values/localized.xml` only, which is where English strings live per the translations guide;
  the summary explicitly states 0 accepts any level and that the setting has no effect until
  detection exists — accurate user-facing wording.

## K3 — selection seam and tests
- `SupportSelectionNpLevelChecker` lives in `scripts/.../supportSelection/`, is
  `@ScriptScope @Inject`, and depends only on `ISupportPreferences` (plus same-package
  `SupportBounds`, a `value class` over `Region`) — pure JVM, no Android or OCR dependency, so
  the scripts module stays testable.
- `PreferredSupportSelection.isMatch` now requires `npLevelChecker.check(bounds)` as the final
  conjunct. With the stub returning null, `passesMinNpLevel(null, min)` is `npLevel == null ||
  npLevel >= min`, so the conjunct is always true and selection is byte-for-byte unchanged today;
  once `detectNpLevel` returns real levels, entries below the pref are skipped in the same
  per-entry scan. Hilt resolution needs no manual binding (constructor injection in the scripts
  component), confirmed by the recorded successful `:app:compileDebugKotlin`.
- Both required tests exist in `scripts/src/test/.../SupportNpLevelSelectionTest.kt`:
  `null detected np level leaves selection unchanged` asserts `detectNpLevel` is null and
  `check(bounds)` is true for every `preferMinNpLevel` in 0..5; `entries below
  preferMinNpLevel are filtered out` asserts the seam across below/at/above boundaries
  (1,3)/(2,3)/(3,3)/(5,3)/(5,5). `SupportSelectionTest` stubs the new getter on its mock so the
  existing suite keeps passing.
- No other `ISupportPreferences` implementers exist (`SupportPreferences` and the test
  object/mock are the only ones), so the interface addition breaks nothing.

## Verdict
No blockers: the stub returns null with the required TODO, no OCR dependency or template was
added, no coordinates were guessed, the pref chain is complete and placed consistently, the
selection seam is pure JVM with both behaviors asserted by unit tests, and selection behavior is
provably unchanged while detection is stubbed.
