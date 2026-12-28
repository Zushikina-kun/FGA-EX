# Implementation Plan: Teapot and Storm Pod Auto-Toggle

Design: `c:\xampp\htdocs\FGA-EX\.agents\pipeline\2026-12-28_23-25-13\02-design.md`

---

- [x] 1. Add `Teapot` and `StormPod` entries to the `Images` enum.
      Append the two entries after `Cancel("cancel.png")` at the end of the enum body.
      Files: `scripts/src/main/java/io/github/fate_grand_automata/scripts/Images.kt`
      Verify: `./gradlew :scripts:compileTestKotlin` — compiles with no errors.

- [x] 2. Add `autoUseTeapot` and `autoUseStormPod` preference fields to `PrefsCore`, `IPreferences`, and `PreferencesImpl`.
      In `PrefsCore.kt`, add `val autoUseTeapot = maker.bool("autoUseTeapot", default = true)` and `val autoUseStormPod = maker.bool("autoUseStormPod", default = true)` after the `useSpamV2` line.
      In `IPreferences.kt`, add `val autoUseTeapot: Boolean` and `val autoUseStormPod: Boolean` after `val useSpamV2: Boolean`.
      In `PreferencesImpl.kt`, add `override val autoUseTeapot: Boolean get() = prefs.autoUseTeapot.get()` and `override val autoUseStormPod: Boolean get() = prefs.autoUseStormPod.get()` after the `override val useSpamV2` line.
      Files: `prefs/src/main/java/io/github/fate_grand_automata/prefs/core/PrefsCore.kt`, `scripts/src/main/java/io/github/fate_grand_automata/scripts/prefs/IPreferences.kt`, `prefs/src/main/java/io/github/fate_grand_automata/prefs/PreferencesImpl.kt`
      Verify: `./gradlew :app:compileDebugKotlin` — compiles with no errors.

- [x] 3. Create `ConsumableLocations.kt` with six placeholder `Location`/`Region` values, then wire it into `Locations.kt`.
      Create the new file following the `SkillLocations` injection pattern: `class ConsumableLocations @Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) : IScriptAreaTransforms by scriptAreaTransforms`. Declare the six members as listed in the design (`teapotDialogRegion`, `teapotUseClick`, `teapotCancelClick`, `stormPodDialogRegion`, `stormPodUseClick`, `stormPodCancelClick`), all set to `Region(0, 0, 100, 100)` or `Location(0, 0)` with the TODO comments from the design.
      In `Locations.kt`, add `val consumable: ConsumableLocations` as the last constructor parameter, mirroring how `val skill: SkillLocations` appears.
      Files: `scripts/src/main/java/io/github/fate_grand_automata/scripts/locations/ConsumableLocations.kt` (create), `scripts/src/main/java/io/github/fate_grand_automata/scripts/locations/Locations.kt`
      Verify: `./gradlew :scripts:compileTestKotlin` — compiles with no errors; existing test suite still passes: `./gradlew :scripts:test`.

- [x] 4. Add detectors, handlers, and map entries to `AutoBattle.kt`.
      Add private functions `isTeapotScreen()` and `isStormPodScreen()` — each wraps `images[Images.Teapot/StormPod] in locations.consumable.teapotDialogRegion/stormPodDialogRegion` in `try { … } catch (_: Exception) { false }`. Add private functions `handleTeapot()` and `handleStormPod()` — each branches on the matching pref boolean and calls `.click()` on the use or cancel location. In the `screens` map inside `loop()`, insert two entries between `{ isInInterludeEndScreen() } to { locations.interludeCloseClick.click() }` and `{ withdraw.needsToWithdraw() } to { withdraw.withdraw() }`:
      ```
      { isTeapotScreen() } to { handleTeapot() },
      { isStormPodScreen() } to { handleStormPod() },
      ```
      Files: `scripts/src/main/java/io/github/fate_grand_automata/scripts/entrypoints/AutoBattle.kt`
      Verify: `./gradlew :scripts:test` — all existing tests pass with no compilation errors.

- [x] 5. Add two `SwitchPreference` items to `BattleGroup.kt`.
      Append two `item { … }` blocks at the end of the `battleGroup` function, after the closing `}` of the `useSpamV2` item. Each calls `prefs.autoUseTeapot.SwitchPreference(…)` and `prefs.autoUseStormPod.SwitchPreference(…)` with `Icons.Default.TouchApp` (already imported) and the string resource keys defined in item 6.
      Files: `app/src/main/java/io/github/fate_grand_automata/ui/settings/BattleGroup.kt`
      Verify: `./gradlew :app:compileDebugKotlin` — compiles with no errors.

- [x] 6. Add four string resources to `localized.xml`.
      Insert after the closing `</string>` tag of `use_spam_v2_summary` (line 817):
      ```xml
      <!-- Teapot AP-restore dialog auto-handler -->
      <string name="p_auto_use_teapot">Auto-use Teapot</string>
      <string name="p_auto_use_teapot_summary">Automatically use the Teapot (Mana Prism Tea) AP-restore dialog when it appears mid-battle. Turn off to dismiss it instead.</string>

      <!-- Storm Pod AP-restore dialog auto-handler -->
      <string name="p_auto_use_storm_pod">Auto-use Storm Pod</string>
      <string name="p_auto_use_storm_pod_summary">Automatically use the Storm Pod (Storm Order) AP-restore dialog when it appears mid-battle. Turn off to dismiss it instead.</string>
      ```
      Files: `app/src/main/res/values/localized.xml`
      Verify: `./gradlew :app:compileDebugKotlin` — compiles with no errors (the R.string references in BattleGroup.kt resolve).

- [x] 7. Prepend a `## v3094-ex.9.0` section to `CHANGELOG-EX.md`.
      Add the new section before the existing `## v3094-ex.8.9` heading. The entry should describe the Teapot and Storm Pod auto-toggle feature: mid-battle AP-restore dialog handling for both dialogs (auto-use or dismiss based on the pref), two new settings in Settings → Battle, and that template images are pending real 720p captures.
      Files: `CHANGELOG-EX.md`
      Verify: `./gradlew :scripts:test` — still passes (changelog is not compiled); visually confirm the section renders at the top of the file.

- [x] 8. Run Spotless to format all changed Kotlin files.
      Files: all `.kt` files touched in items 1–4.
      Verify: `./gradlew spotlessApply` exits 0, then `./gradlew spotlessCheck` exits 0.

- [x] 9. Final full build and test pass.
      Verify: `./gradlew :app:compileDebugKotlin` and `./gradlew :scripts:test` both exit 0 with no errors or new warnings.

---

## Digest

| File | Block / change | Test covering it | Verified today |
|---|---|---|---|
| `scripts/.../scripts/Images.kt` | Enum body, final two entries after `Cancel("cancel.png")` | `./gradlew :scripts:test` compilation | Compiles clean |
| `prefs/.../prefs/core/PrefsCore.kt` | After `val useSpamV2 = maker.bool(…)` on line ~108 | `./gradlew :app:compileDebugKotlin` | Compiles clean |
| `scripts/.../scripts/prefs/IPreferences.kt` | After `val useSpamV2: Boolean` | `./gradlew :app:compileDebugKotlin` | Compiles clean |
| `prefs/.../prefs/PreferencesImpl.kt` | After `override val useSpamV2: Boolean get() = prefs.useSpamV2.get()` | `./gradlew :app:compileDebugKotlin` | Compiles clean |
| `scripts/.../locations/ConsumableLocations.kt` | New file; `@Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) : IScriptAreaTransforms by scriptAreaTransforms`; 6 placeholder members | `./gradlew :scripts:test` | No existing test for this class; injection verified by Hilt compile step |
| `scripts/.../locations/Locations.kt` | Constructor parameter list; `val consumable: ConsumableLocations` added as last param before `)` | `./gradlew :scripts:test` | Compiles clean; `BattleFallbackTest` passes |
| `scripts/.../entrypoints/AutoBattle.kt` | `loop()` → `screens` map around position 13–14; four new private functions at end of class | `./gradlew :scripts:test` (all existing tests) | Compiles clean; `BattleFallbackTest` passes |
| `app/.../ui/settings/BattleGroup.kt` | End of `battleGroup` function after `useSpamV2` item block | `./gradlew :app:compileDebugKotlin` | Compiles clean |
| `app/.../res/values/localized.xml` | After `</string>` of `use_spam_v2_summary` at line 817 | `./gradlew :app:compileDebugKotlin` (R.string resolution) | Compiles clean |
| `CHANGELOG-EX.md` | Prepend `## v3094-ex.9.0` section | n/a (not compiled) | Visually confirmed |

**Build command:** `./gradlew :app:compileDebugKotlin`
**Test command:** `./gradlew :scripts:test`
**Format command:** `./gradlew spotlessApply`

Passing tests today (baseline): `BattleFallbackTest`, `BraveChainsTest`, `ChainPriorityTest`, `FaceCardPriorityTest`, `SupportSelectionTest`, `SupportOverrideScriptTest`, and all other tests under `scripts/src/test/`.
