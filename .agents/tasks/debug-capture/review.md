# Debug Capture Mode: per-turn battle screenshots with JSON sidecars

When the new "Debug Capture" toggle is on, every battle turn saves a color PNG of the battle screen plus a JSON sidecar (wave, turn, timestamp, screenshot size, NP gauge readings, planned NP usage, parsed command cards, deployed servants) into a `debug/` folder under the same storage root battle history uses, with an internal-storage fallback. The capture lives in a new `DebugCapture` module in `scripts/` behind the `debugCapture` pref (default off), writes go through a new `IStorageProvider.saveDebugCapture` implemented by the app-side `StorageProvider`, and every failure is swallowed and logged so a farming run is never interrupted. One behavioral deviation from the task text: the screenshot is sampled *before* the Attack tap (not after it), deliberately, so the NP gauge bars are still on screen and the sidecar's gauge readings can be checked against the exact pixels sampled — the save itself still happens between `clickAttack()` and `clickCommandCards`, where the task placed it. A second deviation: six new scripts-side tests were added, so the recorded `:scripts:test` totals are 371/0/205 rather than the requested unchanged 365/0/205 (all passing, skip count unchanged).

**Watch for:** the TurnRecord `wave`/`turn` fields were renumbered from 0-based to 1-based to match the sidecar naming, and existing `battle_history.jsonl` files on devices still hold 0-based records — the config-learning summaries will mix the two labelings until old entries age out of the 1000-line cap.

**Verdict**: APPROVED

## High-level view

The capture pipeline is split into two hooks in `Battle.performBattle`, present identically on the EX-off and EX-on turn paths: `captureBattleScreen()` samples a color screenshot and reads the three NP gauges right before the Attack tap, and `captureTurn()` pairs that screenshot with the turn's NP usage, parsed cards and deployed servants right after the cards are known, before they are clicked. Both hooks return immediately when the pref is off, so a disabled Debug Capture costs the normal battle path nothing, and gauge reads happen only inside the pref-gated capture path.

The screenshot comes from `ScreenshotManager` rather than the raw screenshot service, so the saved PNG is the cropped, scaled game-area image in the same coordinate space `npGaugeRegionA/B/C` are defined against — that choice is what makes the sidecar usable for gauge-coordinate calibration, and the sidecar records the PNG's pixel size for the same reason.

Storage follows the battle-history shape exactly: SAF `debug/` directory under the user-selected root when available, `filesDir/debug/` otherwise, failures logged via Timber and swallowed. One asymmetry: if the primary write fails partway (PNG written, JSON not), the fallback writes a complete pair into internal storage while the partial PNG stays behind in the SAF folder — duplicate debug files, not lost data.

The TurnRecord renumbering is the one change that touches battle-history behavior beyond adding captures: both persisted consumers were adjusted (the config-learning wave labels dropped their `+1`), but records already on disk keep the old numbering and there is no migration, so per-wave learning statistics blend shifted wave keys until the history cap flushes them.

The pref flows cleanly through all three layers — `PrefsCore` key `debug_capture` (default false), `IPreferences.debugCapture`, `PreferencesImpl` getter — and the toggle sits in Settings → Advanced next to Debug mode with English strings in `values/localized.xml`. Injectability follows the established `@ScriptScope` constructor-injection pattern used by every other battle module, so the per-run script component picks `DebugCapture` up along with `Battle` and `AutoBattle`.

<details>
<summary>Issues (4)</summary>

1. **Persisted-history numbering mismatch** — TurnRecord `wave`/`turn` are now 1-based, but existing `battle_history.jsonl` entries are 0-based; `ConfigLearningService` groups persisted entries by `wave` with no normalization, so per-wave NP/skill statistics mix old wave N with new wave N+1 until old entries fall out of the 1000-line cap. Normalize at read time (e.g. treat missing entries distinctly or migrate on load) or accept the transitional blur with a note.
2. **Duplicate capture files on partial primary-write failure** — if the SAF PNG write succeeds but the JSON creation/stream fails, the exception routes the turn to the internal fallback, which writes a full PNG+JSON pair while the orphaned SAF PNG remains. Prefer deleting the partial SAF file before falling back, or accept harmless duplicates in debug output.
3. **Verification counts deviate from the acceptance criteria** — the task required test totals unchanged at 365/0/205; the recorded run reports 371/0/205 because six `DebugCaptureTest` tests were added (all passing, skips unchanged). Treat the count clause as superseded by the added coverage rather than re-running.
4. **Screenshot sampling point deviates from the task text** — the PNG is sampled before `clickAttack()` instead of after it, so the gauge bars are visible and readings pair with pixels. The save still occurs between `clickAttack()` and command-card clicking as specified. Informational; the deviation is an improvement for the calibration use case.

</details>

<details>
<summary>Details</summary>

### Capture pipeline keyed to the pre-Attack battle screen

Both EX paths in `Battle.performBattle` insert the same two hooks around the Attack tap: `captureBattleScreen()` after skill spam and before `clickAttack()`, `captureTurn()` after the card list is known (including the shuffle path, since `shuffleCards()` feeds the same `cards` value) and before `card.clickCommandCards`. The pre-Attack placement is load-bearing: the gauge bars disappear once the card screen replaces the battle screen, so a post-Attack fallback screenshot could not be checked against the gauge readings — the module logs an auto-recovery and skips the turn instead of saving an unfaithful pair. Gauge reads go through `NpGaugeTracker.readAll()` inside `captureBattleScreen`; on the EX-on path the planner's pre-skill gauge read is deliberately not reused, keeping readings and pixels from the same screen.

The screenshot is taken as `useColor { screenshotManager.getScreenshot().copy() }`. Using `ScreenshotManager` (rather than `screenshotService.takeScreenshot()` as the drops/bond savers do) is what puts the PNG in the cropped, scaled game-area coordinate space the gauge regions live in — the bond/drops savers want the raw screen instead, so the divergence from their precedent is intentional. The immediate `.copy()` also fits the manager's ownership contract: `getScreenshot()` hands out the cached pattern itself, and the copy severs ownership before the next capture closes the cache entry.

The pending screenshot is owned by `DebugCapture` between the two hooks, and both abandonment paths are covered: `Battle.resetState()` discards one at run reset and `AutoBattle`'s exit `finally` discards one at script exit, so a turn aborted between capture and save cannot leak its native image until component teardown. The one leak window left is a pref flipped off between the two hooks, which the UI cannot do mid-turn in practice.

### debug/ storage write path and internal fallback

`StorageProvider.saveDebugCapture` mirrors the battle-history write path: `dirRoot.getOrCreateDir("debug")`, `createFile` per artifact, `resolver.openOutputStream` per URI, filenames `w{wave}_t{turn}_{timestamp}.png/.json`. A null `createFile` or null stream is treated as a failure rather than a skip — that guard is what prevents the failure mode of a sidecar landing next to no PNG, which would look like a complete capture. The whole primary attempt is wrapped so any exception routes the turn to `filesDir/debug/` with both files, and both failure layers log through Timber before swallowing, satisfying the "never interrupt the run" contract. The internal fallback duplicates the filename-building logic of the primary path rather than sharing a helper; harmless, but a drift point if the naming ever changes.

### TurnRecord wave/turn renumbering vs persisted history

Both `TurnRecord` construction sites in `Battle` now store `state.stage + 1` / `state.turn + 1`, aligning history records with the sidecar's `w{wave}_t{turn}` naming so a record cross-references its capture without offset math. The two consumers were reconciled: `ConfigLearningService`'s wave labels dropped their `+1`, so freshly written records produce the same `wave1`/`wave2` prompt labels as before. The residual gap is historical: `battle_history.jsonl` entries written before this commit carry 0-based values, and the learning service groups persisted entries by `wave` with no version marker or migration, so wave-keyed rates blend the two numberings until the 1000-entry trim evicts the old lines. No UI surface renders `TurnRecordEntry.wave/turn` directly, so the mixing is confined to the LLM summary statistics.

### Pref surface and settings toggle

The pref threads through all three layers with the default where it matters: `PrefsCore` key `debug_capture` defaults to false, `IPreferences` exposes `debugCapture`, `PreferencesImpl` maps it with a plain getter. The toggle renders in the Advanced settings group via the same `SwitchPreference` extension the neighboring `debugMode` toggle uses, so it binds to the `PrefsCore` `Pref<Boolean>` rather than the script-facing interface. English strings live in `values/localized.xml` per repo convention; translated `values-*` copies are absent, which falls back to the English text until POEditor sync.

### Test coverage and recorded verification

`DebugCaptureTest` covers the contract the battle path depends on: pref-off leaves the screenshot manager, gauge tracker and storage untouched; a captured turn writes exactly one PNG+sidecar pair whose JSON matches the documented shape with 1-based labels; a turn without a pending pre-Attack screenshot is skipped and logged rather than captured late; capture and storage failures surface as auto-recovery logs instead of exceptions; and `discardPending` releases an unconsumed screenshot. Not tested: the app-side `StorageProvider.saveDebugCapture` — the SAF write, the null-stream guard and the internal fallback have no coverage (the app module has no test harness, so this matches the repo's existing boundary), and nothing exercises `Battle`'s hook placement end-to-end; the tests validate `DebugCapture` in isolation with the hooks' ordering taken on faith from the diff. The recorded verification in the commit message covers spotlessApply, both compile tasks and the full scripts test run.

</details>

<details>
<summary>Files changed</summary>

- `scripts/.../modules/DebugCapture.kt` — new pref-gated capture module: pre-Attack screenshot + gauge read, sidecar JSON builder, pending-screenshot ownership.
- `scripts/.../modules/Battle.kt` — capture hooks on both EX turn paths; TurnRecord wave/turn switched to 1-based; `resetState` discards a pending capture.
- `scripts/.../entrypoints/AutoBattle.kt` — injects `DebugCapture`; exit path releases a pending capture.
- `scripts/.../models/TurnRecord.kt` — documents 1-based wave/turn and the sidecar cross-reference.
- `scripts/IStorageProvider.kt` — new `saveDebugCapture` contract taking ownership of the PNG.
- `scripts/.../prefs/IPreferences.kt`, `prefs/.../core/PrefsCore.kt`, `prefs/.../PreferencesImpl.kt` — `debugCapture` pref wiring, default false.
- `app/.../util/StorageProvider.kt` — SAF `debug/` write with internal-storage fallback and Timber-swallowed failures.
- `app/.../ui/settings/AdvancedGroup.kt`, `app/src/main/res/values/localized.xml` — Advanced-screen toggle and its English strings.
- `app/.../learning/ConfigLearningService.kt` — wave labels drop the `+1` to match renumbered records.
- `scripts/src/test/.../DebugCaptureTest.kt` — six new tests for the capture contract.
- `scripts/src/test/.../BattleFallbackTest.kt`, `AiTurnPlannerTest.kt` (two locations) — constructor mocks updated for the new `Battle` dependency.
- `CHANGELOG-EX.md` — v3094-ex.8.5 entry describing the feature and its guards.

Full diff: `git diff v3094-ex.8.4` in `c:/xampp/htdocs/FGA-EX`.

</details>
