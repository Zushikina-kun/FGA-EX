# Code Summary: Teapot and Storm Pod Auto-Toggle

**Version:** v3094-ex.9.0  
**Plan:** `04-plan.md` — all 9 items completed.

---

## What was implemented

### Images enum (`scripts/.../scripts/Images.kt`)
Added two new entries after `Cancel("cancel.png")`:
- `Teapot("teapot_dialog.png")` — template image for Teapot AP-restore dialog detection.
- `StormPod("storm_pod_dialog.png")` — template image for Storm Pod AP-restore dialog detection.

Both filenames reference assets not yet committed; the guarded-detector pattern handles their absence safely.

### Preference flags
Three files were modified to add `autoUseTeapot` and `autoUseStormPod` boolean prefs (both default `true`):

- **`PrefsCore.kt`**: `val autoUseTeapot = maker.bool("autoUseTeapot", default = true)` and `val autoUseStormPod = maker.bool("autoUseStormPod", default = true)` added after `useSpamV2`.
- **`IPreferences.kt`**: `val autoUseTeapot: Boolean` and `val autoUseStormPod: Boolean` added after `useSpamV2`.
- **`PreferencesImpl.kt`**: `override val autoUseTeapot: Boolean get() = prefs.autoUseTeapot.get()` and `override val autoUseStormPod: Boolean get() = prefs.autoUseStormPod.get()` added after `override val useSpamV2`.

### New file: `ConsumableLocations.kt`
Created `scripts/.../locations/ConsumableLocations.kt` with the `@Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) : IScriptAreaTransforms by scriptAreaTransforms` pattern. Contains six placeholder members:
- `teapotDialogRegion: Region = Region(0, 0, 100, 100)` — TODO
- `teapotUseClick: Location = Location(0, 0)` — TODO
- `teapotCancelClick: Location = Location(0, 0)` — TODO
- `stormPodDialogRegion: Region = Region(0, 0, 100, 100)` — TODO
- `stormPodUseClick: Location = Location(0, 0)` — TODO
- `stormPodCancelClick: Location = Location(0, 0)` — TODO

All are annotated with TODO comments following the design's contributing instructions.

### Locations.kt
Added `val consumable: ConsumableLocations` as the last constructor parameter of `Locations`, after `val skill: SkillLocations`.

### AutoBattle.kt (`scripts/.../entrypoints/AutoBattle.kt`)
Four private functions added:
- `isTeapotScreen()`: tries `images[Images.Teapot] in locations.consumable.teapotDialogRegion`, catches `Exception` and returns `false` while the asset file is absent.
- `isStormPodScreen()`: same guard for `Images.StormPod`.
- `handleTeapot()`: branches on `prefs.autoUseTeapot` and taps `teapotUseClick` or `teapotCancelClick`.
- `handleStormPod()`: branches on `prefs.autoUseStormPod` and taps `stormPodUseClick` or `stormPodCancelClick`.

Two entries inserted in the `screens` map between `isInInterludeEndScreen()` and `withdraw.needsToWithdraw()`:
```kotlin
{ isTeapotScreen() } to { handleTeapot() },
{ isStormPodScreen() } to { handleStormPod() },
```

### BattleGroup.kt (`app/.../ui/settings/BattleGroup.kt`)
Two `item {}` blocks appended at the end of the `battleGroup` function:
- `prefs.autoUseTeapot.SwitchPreference(...)` with `R.string.p_auto_use_teapot` and `R.string.p_auto_use_teapot_summary`.
- `prefs.autoUseStormPod.SwitchPreference(...)` with `R.string.p_auto_use_storm_pod` and `R.string.p_auto_use_storm_pod_summary`.

Both use `Icons.Default.TouchApp`, already imported in the file.

### localized.xml (`app/src/main/res/values/localized.xml`)
Four string resources added after `use_spam_v2_summary`:
- `p_auto_use_teapot` — "Auto-use Teapot"
- `p_auto_use_teapot_summary` — description of the Teapot toggle
- `p_auto_use_storm_pod` — "Auto-use Storm Pod"
- `p_auto_use_storm_pod_summary` — description of the Storm Pod toggle

### CHANGELOG-EX.md
Prepended `## v3094-ex.9.0` section describing the Teapot and Storm Pod auto-toggle feature.

---

## Deviations from design

None. All implementation matches the design exactly:
- No PNG files committed (NFR-5 compliant).
- Detectors use `try { … } catch (_: Exception) { false }` guard.
- Map insertion between `isInInterludeEndScreen()` and `withdraw.needsToWithdraw()` as specified (FR-9).
- Both entries present unconditionally — no `useExFeatures` guard (FR-10).
- All six `ConsumableLocations` members are placeholders with TODO comments.

---

## Tests Run

| Command | Result |
|---|---|
| `./gradlew :scripts:compileTestKotlin` | BUILD SUCCESSFUL in 1m 17s |
| `./gradlew :scripts:test` | BUILD SUCCESSFUL in 32s (all tests pass) |
| `./gradlew :app:compileDebugKotlin` | BUILD SUCCESSFUL in 1m 12s |
| `./gradlew spotlessApply` | BUILD SUCCESSFUL in 26s |
| `./gradlew spotlessCheck` | BUILD SUCCESSFUL in 23s |
| `./gradlew :app:compileDebugKotlin :scripts:test` (final) | BUILD SUCCESSFUL in 45s |
