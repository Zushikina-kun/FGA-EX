# Requirements: Teapot and Storm Pod Auto-Toggle

**Version:** v3094-ex.9.0  
**Feature area:** AutoBattle mid-battle consumable dialog handling

---

## Summary

FGO shows mid-battle AP-restore dialogs for two consumable item types: the Teapot (Mana Prism Tea / Magical Tea Set) and the Storm Pod (Storm Order). When either dialog appears the AutoBattle script stalls because the main loop has no handler for it. This feature adds detection, prefs, handler logic, and settings UI so FGA-EX can automatically use or dismiss both dialogs per user preference.

---

## Assumptions

1. **Both dialogs are independent and visually distinct.** Each is detected by its own template image; they are unlikely to appear simultaneously.
2. **Dialog behavior is the same regardless of EX mode.** The dialogs block farming whether or not EX features are enabled, so both handlers always run — they are not gated on `useExFeatures`.
3. **Template images are not yet available.** Placeholder filenames are used throughout; a TODO comment marks every placeholder so it can be replaced when real captures are obtained.
4. **Exact tap coordinates are not yet known.** Placeholder `Location` values with TODO comments are used for both the "use" and "skip/cancel" taps on each dialog. No coordinates are guessed.
5. **Both prefs default to `true` (auto-use).** Most users farm AP-limited content and want consumables used without interruption; opting out is a minority case.
6. **Template images belong in `Common/`.** The dialogs appear on all servers; a server-specific copy is not needed unless post-implementation testing reveals art differences between servers.
7. **Pref keys use the string literals `autoUseTeapot` and `autoUseStormPod`** as specified. These keys are distinct from any existing key (confirmed by scanning `PrefsCore.kt`).
8. **UI toggles live in `BattleGroup.kt`** (Settings → Battle), not in a new screen, because they are global consumable behavior rather than per-config AutoSkill options.

---

## Functional Requirements

### FR-1 — Screen detection: Teapot

The AutoBattle main loop shall detect the Teapot AP-restore dialog by checking for a placeholder template image (`Common/teapot_dialog.png`) in a placeholder region, inside a `useSameSnapIn` block consistent with the existing detector pattern.

### FR-2 — Screen detection: Storm Pod

The AutoBattle main loop shall detect the Storm Pod AP-restore dialog by checking for a placeholder template image (`Common/storm_pod_dialog.png`) in a placeholder region, inside a `useSameSnapIn` block.

### FR-3 — Template image entries

Two entries shall be added to the `Images` enum in `scripts/.../Images.kt`:
- `Teapot("teapot_dialog.png")` — marked with a TODO comment
- `StormPod("storm_pod_dialog.png")` — marked with a TODO comment

### FR-4 — Preference keys

Two boolean prefs shall be added to `PrefsCore` with key strings `"autoUseTeapot"` and `"autoUseStormPod"`, both defaulting to `true`.

### FR-5 — Preferences interface

Both prefs shall be surfaced on `IPreferences` as read-only `Boolean` properties `autoUseTeapot` and `autoUseStormPod`, and wired in `PreferencesImpl` via the same `by prefs.*` / `get() = prefs.*.get()` pattern used by adjacent prefs.

### FR-6 — Teapot handler

When the Teapot dialog is detected:
- If `prefs.autoUseTeapot` is `true`, tap the "use" button (placeholder `Location` with TODO).
- If `prefs.autoUseTeapot` is `false`, tap the "skip/cancel" button (placeholder `Location` with TODO).

### FR-7 — Storm Pod handler

When the Storm Pod dialog is detected:
- If `prefs.autoUseStormPod` is `true`, tap the "use" button (placeholder `Location` with TODO).
- If `prefs.autoUseStormPod` is `false`, tap the "skip/cancel" button (placeholder `Location` with TODO).

### FR-8 — Location values

Placeholder `Location` entries for the use and cancel taps of each dialog shall be added to `BattleScreenLocations.kt` (or a dedicated `ConsumableLocations.kt` file following the same `IScriptAreaTransforms` delegation pattern). Every placeholder value shall carry a TODO comment that describes what needs to be measured.

### FR-9 — Main loop registration

Both detector/handler pairs shall be inserted into the `screens` map in `AutoBattle.loop()` before the `withdraw.needsToWithdraw()` entry and after the battle idle check, so they are tried on every main-loop iteration without breaking the existing priority ordering.

### FR-10 — EX independence

The handlers shall execute regardless of the value of `prefs.useExFeatures`. No EX-mode guard shall wrap the detection or handler calls.

### FR-11 — Settings UI toggles

Two `SwitchPreference` toggles shall be added to `BattleGroup.kt` using the existing `Pref<Boolean>.SwitchPreference(title, summary, icon)` pattern:
- **"Auto-use Teapot"** bound to `prefs.autoUseTeapot`
- **"Auto-use Storm Pod"** bound to `prefs.autoUseStormPod`

Corresponding string resources shall be added to `app/src/main/res/values/localized.xml`:
- `p_auto_use_teapot` / `p_auto_use_teapot_summary`
- `p_auto_use_storm_pod` / `p_auto_use_storm_pod_summary`

### FR-12 — Changelog entry

A `## v3094-ex.9.0` heading shall be prepended to `CHANGELOG-EX.md` describing both toggles, the placeholder status of templates and coordinates, and instructions for contributors to supply real captures.

---

## Non-Functional Requirements

### NFR-1 — Build integrity

After the change, `./gradlew :app:compileDebugKotlin` and `./gradlew :scripts:test` shall pass. The test baseline is 371 total, 0 failures, 205 skipped.

### NFR-2 — Code style

All new Kotlin files and modified files shall pass `./gradlew spotlessApply` (ktlint via Spotless).

### NFR-3 — No Android dependencies in `scripts/`

All new logic added to `scripts/` shall remain free of Android API imports, keeping the module unit-testable on the JVM.

### NFR-4 — Detector performance

Each new detector shall be a cheap image/color check with no blocking I/O or stateful logic, consistent with the requirements of `useSameSnapIn`.

### NFR-5 — Asset placement

Placeholder template image filenames shall follow the existing `Common/` pattern for server-agnostic templates. No actual `.png` files are committed at this stage; only the filename strings in `Images.kt` and an `assets/Common/` directory structure note in the changelog.

---

## Acceptance Criteria

1. `Images.Teapot` and `Images.StormPod` exist in `Images.kt`, each with a TODO comment on the filename.
2. `PrefsCore.autoUseTeapot` and `PrefsCore.autoUseStormPod` exist as `Pref<Boolean>` with default `true`.
3. `IPreferences` declares `val autoUseTeapot: Boolean` and `val autoUseStormPod: Boolean`.
4. `PreferencesImpl` wires both properties to the `PrefsCore` delegates.
5. `AutoBattle.loop()` contains a detector entry for the Teapot dialog and a detector entry for the Storm Pod dialog in the `screens` map.
6. Each detector calls a handler function that branches on the corresponding pref and taps either a "use" or "cancel" placeholder location.
7. Every placeholder `Location` and every placeholder template filename is accompanied by a `// TODO` comment that explains what real value is needed.
8. `BattleScreenLocations.kt` (or a new co-located file) declares the four placeholder `Location` values for the two dialogs × two buttons each.
9. `BattleGroup.kt` contains two `SwitchPreference` items for `autoUseTeapot` and `autoUseStormPod`.
10. `localized.xml` contains the four string resources (`p_auto_use_teapot`, `p_auto_use_teapot_summary`, `p_auto_use_storm_pod`, `p_auto_use_storm_pod_summary`).
11. `CHANGELOG-EX.md` has a `## v3094-ex.9.0` section above all existing entries.
12. `./gradlew :app:compileDebugKotlin` exits 0 with no errors.
13. `./gradlew :scripts:test` exits 0 with 0 failures (371 total, 205 skipped baseline).
14. `./gradlew spotlessCheck` exits 0 (or `spotlessApply` produces no diff).
15. No existing handler in `AutoBattle.loop()` has its behavior changed: prior entries retain their position and logic.
16. The two new screen detectors fire regardless of the value of `prefs.useExFeatures`.

---

## Out of Scope

- Real template images (`teapot_dialog.png`, `storm_pod_dialog.png`). These require device captures from the actual FGO battle screen and must be supplied by a contributor with access to the dialogs.
- Real tap coordinates for the "use" and "cancel" buttons on each dialog. These require measuring from a 1440p reference screenshot following the process in `docs/agents/coordinates.md` and `CONTRIBUTING.md`.
- Server-specific variants of the template images. This can be revisited if post-capture testing reveals art differences between EN/JP/CN/TW/KR.
- Logic to decide *when* to auto-use based on remaining AP or AP cap. The handlers always use or always dismiss per the pref; dynamic spend logic is a separate feature.
- Any change to files under `FGA/` (reference presets).
- Any new Gradle dependency.
- Any change to `wiki/` documentation (the changelog in `CHANGELOG-EX.md` is sufficient for this release).
