# Review: Auto-create Blue Apples

**Commits reviewed:** `eaf4f51f` (feat) + `a5bf13ef` (fix/guard)  
**Verdict:** APPROVED

---

## What was implemented

Path (b): a new `autoCreateBlueApples` Boolean pref wired through the full stack.

| Layer | Change |
|---|---|
| `IPerServerConfigPrefs` | `var autoCreateBlueApples: Boolean` added |
| `PerServerConfigPrefsCore` | `maker.bool("auto_create_blue_apples")` backing pref |
| `PerServerConfigPrefs` | delegates to backing pref |
| `IScriptMessages` / `ScriptMessages` | `ScriptNotify.CreatingBlueApples` → toast |
| `Locations` | `staminaExchangeClick = Location(476, 1234).xFromCenter()` |
| `Refill.refillOnce()` | taps Exchange + 2 s wait + screen guard before apple click |
| `BattleLauncher` | checkbox shown only when `RefillResourceEnum.Bronze in refillResources` |
| `localized.xml` | `p_auto_create_blue_apples`, `creating_blue_apples_toast` strings |
| `TODO-EX.md` | item marked DONE |

---

## Correctness checks

### Pref wiring
All four layers (interface → core → impl → UI) are consistent. The pref key `auto_create_blue_apples` is unique; no collision with existing keys. Default is `false` (the `maker.bool` default), so existing users are unaffected on upgrade.

### Refill logic placement
`refillOnce()` runs the Exchange tap before the apple-row click. The condition guards on both `autoCreateBlueApples` AND `RefillResourceEnum.Bronze in perServerConfigPref.resources`; Bronze selection is the prerequisite checked in both the UI visibility guard and the runtime guard, which are consistent.

### Screen-navigation guard (commit `a5bf13ef`)
After tapping Exchange and waiting 2 s, the code re-checks `images[Images.Stamina] in locations.staminaScreenRegion`. If that check fails, `refillOnce()` returns early without spending an apple and without throwing `APRanOut`. The outer caller is `Refill.refill()`, which returns to `AutoBattle.afterSelectingQuest()`, which then returns to the main `loop()`. The loop will re-evaluate the screen on its next iteration and handle whatever screen was navigated to. This is a safe, recoverable early-return; it matches the stated intent.

### Coordinate
`staminaExchangeClick = Location(476, 1234).xFromCenter()` at 1440p. The comment notes it was measured from the En reference image at 720p and expressed at 1440p via `xFromCenter()`, consistent with the coordinates guide. The Y value 1234 sits between `staminaOkClick` (Y=1120) and `staminaCloseClick` (Y=1240), all plausible positions on the AP-recovery dialog. `xFromCenter()` is correct for a UI element that appears at a fixed horizontal offset from the screen center.

### UI state persistence
`autoCreateBlueApples` is persisted in `DisposableEffect.onDispose`, the same pattern used for all other launcher state. The checkbox is only shown when Bronze is in `refillResources`; if Bronze is later removed the pref value is retained but the Exchange tap guard (`Bronze in perServerConfigPref.resources`) prevents it from firing.

### No unrequested behavior added
The pref is not wired to any other automation path. No existing refill paths for non-Bronze resources are touched.

---

## Non-blocking observations (not findings)

- `p_auto_create_blue_apples_summary` is defined in `localized.xml` but referenced nowhere in Kotlin. It is dead string resource. This does not affect runtime behavior and is not a correctness blocker.

---

## Build / test evidence (from commit messages)

- `spotlessApply`: BUILD SUCCESSFUL
- `:app:compileDebugKotlin`: BUILD SUCCESSFUL  
- `:scripts:test`: 368 tests, 34 failures — identical to baseline on `5ce480f6`; failures are pre-existing and unrelated to this change.
