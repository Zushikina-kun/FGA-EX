# Design Review: Teapot and Storm Pod Auto-Toggle

**Design version:** v3094-ex.9.0  
**Review date:** 2026-12-28  
**Prior review:** yes (this is a revision review — all prior findings are re-checked below)

---

## Re-check of Prior Findings

| # | Prior severity | Status | Notes |
|---|---|---|---|
| 1 | HIGH | **Closed** | Insertion point is now explicitly between `isInInterludeEndScreen()` (position 13) and `withdraw.needsToWithdraw()` (position 14). Verified against actual map in `AutoBattle.kt`. |
| 2 | HIGH | **Closed** | No placeholder PNGs committed. Each detector wraps in `try { … } catch (_: Exception) { false }`. Design confirms `IOException` on missing asset. |
| 3 | HIGH | **Closed** | No `Common/` directory exists (verified: asset dirs are `En/`, `Jp/`, `Cn/`, `Tw/`, `Kr/`). Design explicitly supersedes NFR-5's `Common/` reference. No PNGs committed. |
| 4 | MEDIUM | **Closed** | Both detectors are plain `private fun` members of `AutoBattle`, matching every existing detector in the file. |
| 5 | MEDIUM | **Closed** | "Wiring into Locations.kt" now includes the complete constructor signature with the new `val consumable: ConsumableLocations` as last parameter. |
| 6 | MEDIUM | **Closed** | Error handling section correctly states the exception fires lazily on first loop evaluation, not at startup. |
| 7 | NIT | **Closed** | Position rationale paragraph replaced with correct reasoning. |
| 8 | NIT | **Closed** | Placement instruction uses `use_spam_v2_summary` as content anchor; no line number. |

---

## New Findings

### 1. MEDIUM — Exception thrown every loop iteration, not just once

**Location:** "Error handling for the placeholder period" section and detector snippets.

**Problem:** `ImageLoader.get()` uses `getOrPut` to cache successful loads, but exceptions are **not cached** — when `assets.open(...)` throws `FileNotFoundException`, the exception propagates before `getOrPut` can store anything. The next call will attempt the full load again. With a 0.5 s loop interval, the absence of `teapot_dialog.png` and `storm_pod_dialog.png` means two `FileNotFoundException` instances are thrown and caught on every loop iteration for the life of the battle, for every battle the user runs. The design presents the guard as "safe," which is accurate for correctness, but does not acknowledge this cost.

This is not a build breaker, but it creates observable overhead (exception object allocation, stack-trace capture, catch block execution) across every battle run until the assets are committed. At minimum, the design should document this and state it is acceptable. A concrete mitigation — a `private var teapotAssetMissing = false` flag set on first catch, checked before attempting the lookup — would reduce the per-iteration cost to a Boolean check.

**Concrete fix (choose one):**

Option A — Document the cost explicitly in the design (acceptable for a placeholder period of limited duration):
> "While `teapot_dialog.png` and `storm_pod_dialog.png` are absent, `ImageLoader.get()` throws `FileNotFoundException` on every main-loop iteration. The `catch` guard keeps the loop correct, but each call allocates a new exception. This is acceptable for the placeholder period; once the assets are committed the guard is removed."

Option B — Add a short-circuit flag in `AutoBattle` (removes all per-iteration overhead after the first failure):
```kotlin
private var teapotAssetMissing = false
private var stormPodAssetMissing = false

private fun isTeapotScreen(): Boolean {
    if (teapotAssetMissing) return false
    return try {
        images[Images.Teapot] in locations.consumable.teapotDialogRegion
    } catch (_: Exception) {
        teapotAssetMissing = true
        false
    }
}

private fun isStormPodScreen(): Boolean {
    if (stormPodAssetMissing) return false
    return try {
        images[Images.StormPod] in locations.consumable.stormPodDialogRegion
    } catch (_: Exception) {
        stormPodAssetMissing = true
        false
    }
}
```

---

### 2. NIT — Design describes `Region.contains(Pattern)` as a method on `Region` class

**Location:** "Detection and handler logic in AutoBattle.kt" → "Detector functions" paragraph beginning "The `in` operator calls…"

**Problem:** The design states: "The `in` operator calls `Region.contains(Pattern)` → `exists(Pattern)`, which resolves `similarity = null` to `platformImpl.prefs.minSimilarity`." This is accurate in behavior but misidentifies the source. `Region` itself defines only `operator fun contains(region: Region)`. The `Pattern`-accepting overload is `operator fun Region.contains(image: Pattern) = exists(image)` declared as an extension in `AutomataApi`. Since `AutoBattle` delegates `IFgoAutomataApi by api` and `IFgoAutomataApi : AutomataApi`, the extension is in scope. The code compiles and behaves as described, but the explanation is misleading to anyone reading the design as a source-of-truth for the type system.

**Concrete fix:** Change the sentence to:
> "The `in` operator resolves to the extension `operator fun Region.contains(image: Pattern) = exists(image)` declared in `AutomataApi` (available in `AutoBattle` via the `IFgoAutomataApi by api` delegation). `exists` resolves `similarity = null` to `platformImpl.prefs.minSimilarity` (default 0.80)."

---

### 3. NIT — "Five adjacent EX-feature booleans" count is wrong

**Location:** "Preference flags" → "PreferencesImpl" section: "The `get()` pattern matches the five adjacent EX-feature booleans…"

**Problem:** The actual adjacent booleans in `PreferencesImpl` are four: `useExFeatures`, `useAiSkillFallback`, `useAiAutoMode`, `useSpamV2`. The design says five. This is a copy-paste inaccuracy in the rationale paragraph; the code snippets themselves are correct.

**Concrete fix:** Change "five adjacent EX-feature booleans" to "four adjacent EX-feature booleans".

---

## Verified Assumptions

1. `Cancel` is the last enum entry in `Images.kt`. Adding `Teapot` and `StormPod` after it is correct.
2. `PrefMaker.bool(key: String, default: Boolean = false)` has that exact signature. Passing `default = true` overrides the function-level default.
3. `useSpamV2` exists in `PrefsCore` (line 127), `IPreferences` (line 109), and `PreferencesImpl` (line 136) with the `get()` override pattern described.
4. `Locations.kt` constructor currently ends with `val skill: SkillLocations`. Adding `val consumable: ConsumableLocations` as the last parameter is the correct insertion point.
5. `SkillLocations` uses `@Inject constructor(scriptAreaTransforms: IScriptAreaTransforms) : IScriptAreaTransforms by scriptAreaTransforms` with no `@ScriptScope` annotation. `ConsumableLocations` modelled on this compiles and is correctly provided by Hilt through the `@ScriptScope`-annotated `Locations`.
6. The `screens` map has `isInInterludeEndScreen()` at position 13 and `withdraw.needsToWithdraw()` at position 14 (verified from lines 224–225 of `AutoBattle.kt`).
7. All existing private detector functions in `AutoBattle` are bare `private fun`, none wrapping themselves in `useSameSnapIn`; the outer `useSameSnapIn { screens.entries … }` in the main loop provides the shared snapshot. The new detectors follow the same pattern correctly.
8. `IFgoAutomataApi : AutomataApi` defines `operator fun Region.contains(image: Pattern)`, making `images[X] in region` valid within `AutoBattle`.
9. Asset directories are `En`, `Jp`, `Cn`, `Tw`, `Kr` only. No `Common/` directory exists.
10. `ImageLoader.get()` calls `assets.open(path)` which throws `IOException` (specifically `FileNotFoundException`) when the file is absent. The exception is not cached — it re-fires every call.
11. `BattleGroup.kt` uses `val prefs = vm.prefsCore` (type `PrefsCore`), so `prefs.autoUseTeapot.SwitchPreference(...)` calls the extension on the raw `Pref<Boolean>`, matching the pattern of every other item in the file.
12. `Icons.Default.TouchApp` is already imported and used in `BattleGroup.kt`. No new import is needed.
13. The last anchor string `use_spam_v2_summary` exists at line 817 of `localized.xml`.
14. `useSpamV2` in `BattleGroup.kt` is wrapped in `item { AnimatedVisibility(llmConfigured) { ... } }`. The design's insertion point (after the closing `}` of this last `item {}` and before the final `}` of `battleGroup`) is correct and unambiguous from the file structure.
15. `CHANGELOG-EX.md` exists and currently begins with `## v3094-ex.8.9`. The design correctly specifies prepending `## v3094-ex.9.0` above that.
16. `Region(0, 0, 100, 100)` does not violate the `init` constraint (`width > 0`, `height > 0`).

---

## Unverified / Wrong Assumptions

1. **Wrong (NIT, Finding 3):** The design says "five adjacent EX-feature booleans" in `PreferencesImpl`. The actual count is four (`useExFeatures`, `useAiSkillFallback`, `useAiAutoMode`, `useSpamV2`). The rationale is correct in spirit but the number is wrong.
2. **Wrong (NIT, Finding 2):** The design attributes `Region.contains(Pattern)` to the `Region` class. It is actually an extension function in `AutomataApi`. The behavior is identical; only the source attribution is incorrect.
3. **Incomplete (MEDIUM, Finding 1):** The design correctly identifies that the `IOException` guard prevents spurious matches, but does not acknowledge that the exception is re-thrown and re-caught on every 0.5 s loop iteration for the entire placeholder period. This is not stated to be acceptable or mitigated.

---

## Verdict

**2 MEDIUM findings, 2 NITs → CHANGES_REQUESTED**

Finding 1 (MEDIUM) requires either an explicit acknowledgment and acceptance note in the design, or an optional short-circuit flag snippet to prevent per-iteration exception overhead. Finding 2 (NIT) and Finding 3 (NIT) are prose corrections that do not block implementation but should be fixed for accuracy.
