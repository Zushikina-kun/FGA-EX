# Calibration mode stubs: CalibrationData, CalibrationService, NpGaugeReader, and Settings UI

This commit adds the Option B calibration scaffolding entirely within `app/`: a JSON-backed `CalibrationData` store, a `CalibrationService` that scales 720p reference rectangles to the live device resolution and stubs out pixel-level reading, `NpGaugeReader` as a never-throws wrapper, and a Compose settings section with status display, a guarded Run button, and a Reset button. No `scripts/` code is touched. The implementation is correctly scoped as infrastructure stubs — the two TODO methods (`estimateNpGaugePercent`, `detectEnemyClass`) return null, and the checklist in `docs/TODO-EX.md` tracks what comes next.

**Watch for:**
- `scaleFactor` stored in `CalibrationData` is computed as `minOf(scaleX, scaleY)`, but `Rect.scale()` applies `scaleX` and `scaleY` independently — the stored scalar doesn't describe what was actually done to any rect. Any future consumer reading `scaleFactor` will get a misleading value on non-square aspect ratios. (**confirmed**)
- `runCalibration` calls `data.save(context)` synchronously on `Dispatchers.Default`, which does blocking file I/O on a compute thread. For the current stub this is harmless, but it establishes the pattern for when real calibration work (screen reads, pixel analysis) lands. (**confirmed**)
- `Icons.Default.Delete` is imported in `CalibrationGroup.kt` but never referenced — the Reset button uses no icon. (**confirmed**)

**Verdict**: APPROVED

---

## High-level view

`CalibrationData` holds all nine fields mandated by B1 and serializes to `context.filesDir` using a hand-rolled `RectSerializer` for `android.graphics.Rect`. `ignoreUnknownKeys = true` means future field additions won't break existing saves.

`CalibrationService` computes separate X and Y scale factors from the 720p reference coordinates, stores their minimum as `scaleFactor`, but applies each axis independently when constructing the scaled `Rect` values. The stored scalar is therefore only accurate for square-pixel 1280×720 screens; on a wide device (e.g., 2400×1080) `scaleX ≠ scaleY` and `scaleFactor` describes neither axis. This matters once a consumer uses `scaleFactor` directly rather than loading the pre-scaled rects.

The ViewModel dispatches to `Dispatchers.Default` for `runCalibration`, but `data.save(context)` runs inside that block — file I/O on a compute dispatcher. For the stub this is harmless, but it's the wrong pattern to inherit when real screen-read work arrives.

---

<details>
<summary>Issues (3)</summary>

1. **`scaleFactor` asymmetry** — `scaleFactor` is `minOf(scaleX, scaleY)` but each rect is stretched by independent `scaleX`/`scaleY`. Future code reading `scaleFactor` to validate or transform a region will get a value that describes neither axis on devices where `scaleX ≠ scaleY`. Either store both axes separately (`scaleX`, `scaleY`) or document that `scaleFactor` is only a summary hint, not a transform parameter.

2. **`data.save()` on `Dispatchers.Default`** — `runCalibration` dispatches to `Dispatchers.Default` and calls `data.save(context)` inside that block. File I/O belongs on `Dispatchers.IO`. When real calibration work lands here (screenshot reads, pixel analysis), mixing blocking I/O with compute work on `Default` will starve the thread pool. Switch the dispatch context to `Dispatchers.IO` or move the save call outside the `withContext` block.

3. **Unused import** — `Icons.Default.Delete` is imported in `CalibrationGroup.kt` but no composable in that file references it. Spotless/ktlint should catch this but it was apparently clean per the commit message; check whether the ktlint `no-unused-imports` rule is enabled.

</details>

<details>
<summary>Details</summary>

### `scaleFactor` stores an inconsistent value

In `runCalibration`:

```kotlin
val scaleX = deviceWidth / REF_WIDTH
val scaleY = deviceHeight / REF_HEIGHT
val scale = minOf(scaleX, scaleY)   // e.g. on 2400×1080: scaleX=1.875, scaleY=1.5, scale=1.5

fun Rect.scale(): Rect = Rect(
    (left * scaleX).toInt(),         // uses 1.875
    (top * scaleY).toInt(),          // uses 1.5
    ...
)

val data = CalibrationData(
    scaleFactor = scale,             // stores 1.5 — describes neither axis
    npGaugeRegionA = REF_NP_GAUGE_A.scale(),   // actually scaled by 1.875 × 1.5
    ...
)
```

On a 1280×720 device (scaleX == scaleY == 1.0) this is a no-op. On any widescreen device — which is the common Android case — `scaleFactor` is misleading. The stored rects are correct for their purpose; the metadata field is not.

### File I/O dispatcher mismatch

`CalibrationViewModel.runCalibration` dispatches to `Dispatchers.Default`, and `CalibrationService.runCalibration` ends with `data.save(context)` (`File.writeText`). When real pixel-reading work lands inside that block, mixing blocking I/O with compute work on `Default` will starve the thread pool. The fix is one character: `Dispatchers.IO`.

### Unused `Icons.Default.Delete` import

The import exists, the icon is not used. The Reset button renders only text. This is cosmetic but signals either an unfinished design (the Reset button was meant to have an icon) or a stale import left after a refactor.

</details>

---

<details>
<summary>File map</summary>

- `app/calibration/CalibrationData.kt` — new: `@Serializable` data class with `RectSerializer`, JSON save/load/delete via `context.filesDir`
- `app/calibration/CalibrationService.kt` — new: `@Singleton` scaling from 720p ref coords; `estimateNpGaugePercent` and `detectEnemyClass` stub as null
- `app/calibration/CalibrationViewModel.kt` — new: `@HiltViewModel` wiring `CalibrationService` + `DisplayHelper`; exposes `calibrationData` and `isRunning` as Compose state
- `app/calibration/NpGaugeReader.kt` — new: `@Singleton` never-throws wrapper returning `Map<String, Int?>` for slots A/B/C
- `app/ui/settings/CalibrationGroup.kt` — new: `CalibrationSection` composable with status row, Run (guarded by dialog) and Reset buttons
- `app/ui/settings/AdvancedGroup.kt` — adds `calibrationGroup()` call at end of advanced settings
- `app/src/main/res/values/localized.xml` — adds 8 `ai_calibration_*` string resources
- `docs/TODO-EX.md` — adds Calibration Activation Checklist with 7 follow-up items
- `.agents/tasks/ai-auto-mode-optionBC/option-c-review.md` — prior review document updated to reflect fix-pass state
- `.agents/tasks/ai-auto-mode-optionBC/option-c-review.json` — prior verdict file updated

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`

</details>
