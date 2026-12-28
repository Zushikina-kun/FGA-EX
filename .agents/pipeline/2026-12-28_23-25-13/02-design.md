# Technical Design: Teapot and Storm Pod Auto-Toggle

**Version:** v3094-ex.9.0  
**Feature area:** AutoBattle mid-battle consumable dialog handling

---

## Overview

FGO occasionally displays a mid-battle AP-restore dialog — either the Teapot (Mana Prism Tea / Magical Tea Set) or the Storm Pod (Storm Order). When either dialog appears the AutoBattle loop stalls because no entry in the `screens` map handles it. This design adds the minimum set of changes to unblock farming: two `Images` enum entries, two `Pref<Boolean>` flags, two detectors as plain `AutoBattle` member functions, two handler functions, four placeholder `Location` values in a new `ConsumableLocations` class wired into `Locations`, two `SwitchPreference` toggles in `BattleGroup.kt`, four string resources, and a changelog entry.

No real template images or coordinates are available yet. The design uses a guarded-detector pattern — the detector catches `IOException` from `ImageLoader.get()` and returns `false` when the asset file is absent — so the feature compiles and ships without spurious matches or blind taps. No PNG files are committed at this stage, in conformance with NFR-5.

**Technology stack (locked):** Kotlin, Android, Hilt + KSP (`@ScriptScope`), Jetpack Compose, flow-preferences (`PrefMaker`), OpenCV template matching. No new Gradle dependency is introduced.

---

## Asset placement

`ImageLoader.get()` resolves an `Images` enum entry by calling `context.assets.open("$serverFolder/$filename")`, falling back to the `En/` folder when the per-server file is absent. No `Common/` directory exists in the asset tree; the asset directories are `En/`, `Jp/`, `Cn/`, `Tw/`, and `Kr/`. NFR-5's reference to `Common/` is therefore superseded: placeholder filenames are registered in `Images.kt` with an `En/`-compatible name, but the actual `.png` files are **not committed** until a contributor provides real 720p captures. This aligns with the second clause of NFR-5 ("no actual `.png` files are committed at this stage").

The declared paths are `"teapot_dialog.png"` and `"storm_pod_dialog.png"`. Both will resolve through the `En/` fallback once the files exist. At this stage the files are absent, which causes `ImageLoader.get()` to throw when the detector is first evaluated; the detector catches that exception and returns `false` (see the Error handling section).

---

## Images enum

Add two entries at the end of `scripts/src/main/java/io/github/fate_grand_automata/scripts/Images.kt`, after `Cancel`:

```kotlin
// TODO: replace filename with a real 720p capture of the Teapot AP-restore dialog.
//       Capture on a device at native resolution, downscale to 720p game-area height,
//       crop to a distinctive non-text region (button face or icon), place in app/src/main/assets/En/.
Teapot("teapot_dialog.png"),

// TODO: replace filename with a real 720p capture of the Storm Pod AP-restore dialog.
//       Same capture and placement instructions as Teapot above.
StormPod("storm_pod_dialog.png"),
```

---

## Preference flags

### `PrefsCore`

Add to `prefs/src/main/java/io/github/fate_grand_automata/prefs/core/PrefsCore.kt`, after `val useSpamV2`:

```kotlin
// Mid-battle AP-restore dialog handlers — true = auto-use, false = auto-dismiss.
val autoUseTeapot = maker.bool("autoUseTeapot", default = true)
val autoUseStormPod = maker.bool("autoUseStormPod", default = true)
```

`PrefMaker.bool(key, default)` has the signature `fun bool(key: String, default: Boolean = false): Pref<Boolean>` — the `default = true` overrides the function-level default.

### `IPreferences`

Add to `scripts/src/main/java/io/github/fate_grand_automata/scripts/prefs/IPreferences.kt`, after `val useSpamV2`:

```kotlin
/** Auto-use the Teapot (Mana Prism Tea) AP-restore dialog when it appears mid-battle. */
val autoUseTeapot: Boolean

/** Auto-use the Storm Pod (Storm Order) AP-restore dialog when it appears mid-battle. */
val autoUseStormPod: Boolean
```

### `PreferencesImpl`

Add to `prefs/src/main/java/io/github/fate_grand_automata/prefs/PreferencesImpl.kt`, after the `override val useSpamV2` line:

```kotlin
override val autoUseTeapot: Boolean get() = prefs.autoUseTeapot.get()
override val autoUseStormPod: Boolean get() = prefs.autoUseStormPod.get()
```

The `get()` pattern matches the five adjacent EX-feature booleans (`useExFeatures`, `enableStuckDetection`, `useAiSkillFallback`, `useAiAutoMode`, `useSpamV2`) — all use `get()` rather than a by-delegation property delegate, which avoids holding a stale value when the pref changes between runs.

---

## Location values (`ConsumableLocations.kt`)

Create `scripts/src/main/java/io/github/fate_grand_automata/scripts/locations/ConsumableLocations.kt`:

```kotlin
package io.github.fate_grand_automata.scripts.locations

import io.github.lib_automata.Location
import io.github.lib_automata.Region
import javax.inject.Inject

/**
 * Locations for the mid-battle AP-restore dialogs (Teapot and Storm Pod).
 *
 * All coordinates are expressed at 1440p against the game area's top-left origin.
 * See docs/agents/coordinates.md before measuring or modifying any value.
 *
 * Every Location and Region below is a placeholder — replace with real values
 * measured from a 1440p reference screenshot following CONTRIBUTING.md.
 */
class ConsumableLocations @Inject constructor(
    scriptAreaTransforms: IScriptAreaTransforms,
) : IScriptAreaTransforms by scriptAreaTransforms {

    // --- Teapot dialog ---

    /**
     * Region to search for the teapot_dialog.png template.
     * TODO: measure from a 1440p reference screenshot of the Teapot AP-restore dialog.
     *       Expected to be a wide center region covering the dialog body, e.g. Region(0, 600, 800, 400).xFromCenter()
     */
    val teapotDialogRegion: Region = Region(0, 0, 100, 100) // TODO: placeholder — replace

    /**
     * Tap location for the "Use" button on the Teapot dialog.
     * TODO: measure from a 1440p reference screenshot. The Use button is typically on the right side of the dialog.
     */
    val teapotUseClick: Location = Location(0, 0) // TODO: placeholder — replace

    /**
     * Tap location for the "Cancel/Skip" button on the Teapot dialog.
     * TODO: measure from a 1440p reference screenshot. The Cancel button is typically on the left side of the dialog.
     */
    val teapotCancelClick: Location = Location(0, 0) // TODO: placeholder — replace

    // --- Storm Pod dialog ---

    /**
     * Region to search for the storm_pod_dialog.png template.
     * TODO: measure from a 1440p reference screenshot of the Storm Pod AP-restore dialog.
     *       Expected to be a wide center region covering the dialog body.
     */
    val stormPodDialogRegion: Region = Region(0, 0, 100, 100) // TODO: placeholder — replace

    /**
     * Tap location for the "Use" button on the Storm Pod dialog.
     * TODO: measure from a 1440p reference screenshot. The Use button is typically on the right side of the dialog.
     */
    val stormPodUseClick: Location = Location(0, 0) // TODO: placeholder — replace

    /**
     * Tap location for the "Cancel/Skip" button on the Storm Pod dialog.
     * TODO: measure from a 1440p reference screenshot. The Cancel button is typically on the left side of the dialog.
     */
    val stormPodCancelClick: Location = Location(0, 0) // TODO: placeholder — replace
}
```

`ConsumableLocations` follows the same pattern as `SkillLocations`: an `@Inject constructor` taking `IScriptAreaTransforms` undecorated, delegating with `by scriptAreaTransforms`. Hilt's `@ScriptScope` component can provide it without a module binding, exactly like `BattleScreenLocations` and `SkillLocations`. No `@ScriptScope` annotation is needed on `ConsumableLocations` itself because it has no scope annotation; it will be scoped to `ScriptScope` through the `Locations` class that holds it.

### Wiring into `Locations.kt`

Modify `scripts/src/main/java/io/github/fate_grand_automata/scripts/locations/Locations.kt` to add `val consumable: ConsumableLocations` as the last constructor parameter:

```kotlin
@ScriptScope
class Locations @Inject constructor(
    scriptAreaTransforms: IScriptAreaTransforms,
    val fp: FPLocations,
    val lottery: LotteryLocations,
    val support: SupportScreenLocations,
    val attack: AttackScreenLocations,
    val battle: BattleScreenLocations,
    val servant: ServantLevelLocations,
    val skill: SkillLocations,
    val consumable: ConsumableLocations,  // ← add this
) : IScriptAreaTransforms by scriptAreaTransforms {
```

The `IScriptAreaTransforms by scriptAreaTransforms` clause must remain on the class declaration line (or immediately after the closing `)`), unchanged. The existing body of `Locations` is untouched.

---

## Detection and handler logic in `AutoBattle.kt`

### Detector functions

Both detectors are plain `private fun` members of `AutoBattle`, matching every existing private detector in the file (`isInMenu`, `isInResult`, `isBetweenWaves`, etc.). `AutoBattle` delegates to `api: IFgoAutomataApi by api`, so `images`, `locations`, and `prefs` are directly in scope without any explicit receiver.

```kotlin
/**
 * Returns true when the Teapot AP-restore dialog is on screen.
 *
 * While teapot_dialog.png is absent from assets, ImageLoader.get() throws IOException on
 * first access. The catch returns false so the main loop skips this entry harmlessly
 * until real template images are provided. Remove the try/catch once the asset is committed.
 *
 * TODO: once teapot_dialog.png is committed, verify this detector against a real screenshot
 *       and remove the IOException guard.
 */
private fun isTeapotScreen(): Boolean = try {
    images[Images.Teapot] in locations.consumable.teapotDialogRegion
} catch (_: Exception) { false }

/**
 * Returns true when the Storm Pod AP-restore dialog is on screen.
 *
 * Same IOException guard as isTeapotScreen(). Remove once storm_pod_dialog.png is committed.
 *
 * TODO: once storm_pod_dialog.png is committed, verify this detector and remove the guard.
 */
private fun isStormPodScreen(): Boolean = try {
    images[Images.StormPod] in locations.consumable.stormPodDialogRegion
} catch (_: Exception) { false }
```

The `in` operator calls `Region.contains(Pattern)` → `exists(Pattern)`, which resolves `similarity = null` to `platformImpl.prefs.minSimilarity` (default 0.80). This is the standard path used by all detectors in the file.

### Handler functions

```kotlin
/**
 * Handles the Teapot AP-restore dialog.
 * If autoUseTeapot is true, taps the Use button; otherwise taps Cancel.
 */
private fun handleTeapot() {
    if (prefs.autoUseTeapot) {
        locations.consumable.teapotUseClick.click()
    } else {
        locations.consumable.teapotCancelClick.click()
    }
}

/**
 * Handles the Storm Pod AP-restore dialog.
 * If autoUseStormPod is true, taps the Use button; otherwise taps Cancel.
 */
private fun handleStormPod() {
    if (prefs.autoUseStormPod) {
        locations.consumable.stormPodUseClick.click()
    } else {
        locations.consumable.stormPodCancelClick.click()
    }
}
```

### Map insertion

The two new entries go between `isInInterludeEndScreen()` (position 13 in the existing map) and `withdraw.needsToWithdraw()` (position 14), satisfying FR-9. The updated map section reads:

```kotlin
{ isInInterludeEndScreen() } to { locations.interludeCloseClick.click() },
{ isTeapotScreen() } to { handleTeapot() },      // ← new
{ isStormPodScreen() } to { handleStormPod() },   // ← new
{ withdraw.needsToWithdraw() } to { withdraw.withdraw() },
```

Both dialogs are mid-battle AP-restore prompts that can appear immediately after a wave ends, before the inter-wave animation clears. Placing them before `withdraw.needsToWithdraw()` satisfies FR-9 and prevents a false-positive withdraw detection if the dialog obscures the battle UI. The `mapOf` preserves insertion order (Kotlin returns a `LinkedHashMap`-backed implementation), so priority is determined by this sequence.

Both new entries are always present in the map regardless of `prefs.useExFeatures`, satisfying FR-10. No EX guard wraps either entry.

---

## Error handling for the placeholder period

`ImageLoader.get()` calls `context.assets.open("$serverFolder/$filename")`, which throws `IOException` (specifically `FileNotFoundException`) when the file does not exist. The load is **lazy**: the exception fires the first time `isTeapotScreen()` or `isStormPodScreen()` is evaluated in the main loop, not at script startup.

The `try { … } catch (_: Exception) { false }` guard in each detector catches this exception and returns `false`, so the entry in the `screens` map is simply skipped every iteration. This is safe and consistent with the spirit of the existing stuck-detection fallback: the loop continues normally. The guard uses `Exception` rather than the more specific `IOException` because `DroidCvPattern`'s constructor may also throw `CvException` (an OpenCV runtime exception) if a future file is malformed; catching the broader type is more robust.

Once a contributor commits real PNG assets and the detector has been validated, the `try/catch` wrapper is removed. The TODO comments on each detector mark this clearly.

There are no other failure modes during the placeholder period: the `click()` calls in the handlers are only reached after a detector returns `true`, and while the asset is absent that never happens.

---

## Settings UI

### `BattleGroup.kt`

Add two `item {}` blocks at the end of the `battleGroup` function in `app/src/main/java/io/github/fate_grand_automata/ui/settings/BattleGroup.kt`, after the existing `useSpamV2` item:

```kotlin
item {
    prefs.autoUseTeapot.SwitchPreference(
        title = stringResource(R.string.p_auto_use_teapot),
        summary = stringResource(R.string.p_auto_use_teapot_summary),
        icon = icon(Icons.Default.TouchApp),
    )
}

item {
    prefs.autoUseStormPod.SwitchPreference(
        title = stringResource(R.string.p_auto_use_storm_pod),
        summary = stringResource(R.string.p_auto_use_storm_pod_summary),
        icon = icon(Icons.Default.TouchApp),
    )
}
```

`SwitchPreference` is a `@Composable fun Pref<Boolean>.SwitchPreference(title, summary, icon, ...)` extension defined in `app/ui/prefs/SwitchPreference.kt`. It reads the current pref value via `remember()` and toggles it on click. `prefs` in `BattleGroup.kt` refers to `vm.prefsCore` (`PrefsCore`), which holds the raw `Pref<Boolean>` delegates directly — this is the same access pattern used by every existing `item {}` in the function.

`Icons.Default.TouchApp` is already imported in the file and used by several adjacent items; no new import is needed.

### `localized.xml`

Add four string resources to `app/src/main/res/values/localized.xml`, after the `use_spam_v2_summary` entry (the last EX-adjacent string in the file):

```xml
<!-- Teapot AP-restore dialog auto-handler -->
<string name="p_auto_use_teapot">Auto-use Teapot</string>
<string name="p_auto_use_teapot_summary">Automatically use the Teapot (Mana Prism Tea) AP-restore dialog when it appears mid-battle. Turn off to dismiss it instead.</string>

<!-- Storm Pod AP-restore dialog auto-handler -->
<string name="p_auto_use_storm_pod">Auto-use Storm Pod</string>
<string name="p_auto_use_storm_pod_summary">Automatically use the Storm Pod (Storm Order) AP-restore dialog when it appears mid-battle. Turn off to dismiss it instead.</string>
```

Placement anchor: after the closing `</string>` tag of `use_spam_v2_summary`. Line numbers are not used as anchors because they shift with edits.

---

## Files to create and modify

| File | Action |
|---|---|
| `scripts/.../scripts/Images.kt` | Add `Teapot` and `StormPod` enum entries after `Cancel` |
| `prefs/.../prefs/core/PrefsCore.kt` | Add `autoUseTeapot` and `autoUseStormPod` after `useSpamV2` |
| `scripts/.../scripts/prefs/IPreferences.kt` | Add `val autoUseTeapot: Boolean` and `val autoUseStormPod: Boolean` after `useSpamV2` |
| `prefs/.../prefs/PreferencesImpl.kt` | Add two `get()` overrides after `override val useSpamV2` |
| `scripts/.../locations/ConsumableLocations.kt` | **Create new file** with 6 placeholder `Location`/`Region` values |
| `scripts/.../locations/Locations.kt` | Add `val consumable: ConsumableLocations` as last constructor parameter |
| `scripts/.../entrypoints/AutoBattle.kt` | Add `isTeapotScreen`, `isStormPodScreen`, `handleTeapot`, `handleStormPod`; insert two entries in `screens` map |
| `app/.../ui/settings/BattleGroup.kt` | Add two `SwitchPreference` items at the end of `battleGroup` |
| `app/.../res/values/localized.xml` | Add four string resources after `use_spam_v2_summary` |
| `CHANGELOG-EX.md` | Prepend `## v3094-ex.9.0` section |

No new Gradle dependency. No files under `FGA/` are touched.

---

## Testability

The `scripts/` module is the only module with JUnit tests (it has no Android dependency). The new code paths in `AutoBattle` are testable at the unit level:

- `isTeapotScreen()` and `isStormPodScreen()`: the `IOException` guard can be tested by mocking `IImageLoader.get()` to throw, confirming the function returns `false`. When a real asset is available, the template-match path can be tested with a mock `IImageLoader` returning a `Pattern` that matches or doesn't match.
- `handleTeapot()` / `handleStormPod()`: these branch on a boolean pref and call `.click()` on a `Location`. Both are testable by stubbing `IPreferences.autoUseTeapot`/`autoUseStormPod` and confirming the correct location is clicked.
- `ConsumableLocations` has no logic beyond coordinate declarations, so there is nothing to unit-test; the values are integration-validated against real screenshots during the TODO phase.
- `PrefsCore` / `IPreferences` / `PreferencesImpl` changes are wired using the same delegation pattern already covered by the existing pref tests.

---

## Responses to design-review findings

### Finding 1 (HIGH) — Map insertion position violates FR-9
**Addressed.** The insertion point is now explicitly between `isInInterludeEndScreen()` and `withdraw.needsToWithdraw()`, with the corrected code snippet and position rationale in the "Map insertion" section. The wrong rationale from the previous design is gone.

### Finding 2 (HIGH) — Placeholder PNG produces spurious matches
**Addressed.** The design no longer commits placeholder PNG files. Each detector wraps the `images[...]` call in `try { … } catch (_: Exception) { false }`. The claim that a 1×1 PNG is safe is removed entirely. The design confirms that `IImageLoader.get()` throws `IOException` on a missing asset and that the guard catches it.

### Finding 3 (HIGH) — Asset path contradicts NFR-5
**Addressed.** No PNG files are committed. The design explicitly supersedes the `Common/` path in NFR-5 by explaining that no `Common/` directory exists and that `En/` is the universal fallback used by `ImageLoader`. The files table no longer lists PNG entries.

### Finding 4 (MEDIUM) — Detector functions as `IFgoAutomataApi` extensions
**Addressed.** Both detectors are declared as plain `private fun` members of `AutoBattle`, matching every existing detector in the file. The incorrect extension-function formulation is gone.

### Finding 5 (MEDIUM) — `Locations.kt` wiring instruction lacks a code snippet
**Addressed.** The "Wiring into `Locations.kt`" section now includes the complete constructor signature with `val consumable: ConsumableLocations` added as the last parameter, and explicitly notes that the `IScriptAreaTransforms by scriptAreaTransforms` clause is unchanged.

### Finding 6 (MEDIUM) — Error handling section contradicts itself on exception timing
**Addressed.** The false statement about "load time before any match is attempted" is removed. The error handling section correctly states the exception fires lazily, on the first evaluation of `isTeapotScreen()` / `isStormPodScreen()` in the loop.

### Finding 7 (NIT) — Position rationale paragraph refers to wrong last entry
**Addressed.** The position rationale paragraph is entirely replaced with the correct reasoning.

### Finding 8 (NIT) — `localized.xml` placement given as a line number
**Addressed.** The placement instruction now names `use_spam_v2_summary` as the content anchor, with no line number reference.
