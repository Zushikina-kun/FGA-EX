# G-1/G-6/G-7 synergy-fixes: warning UI, AI chain hint, calibration stubs, and chain-delegation fixes

This batch of eight commits closes out the synergy-fixes audit items. G-1 adds a user-visible warning when AI Card Picker is active alongside a non-None chain mode, threads `braveChainEnum` through `ICardPicker.pick()` as a soft hint to the AI prompt, and fixes the two chain modes (`MightyChainPriority`, `QuickFirst`) that `AttackPriorityHandler` was silently ignoring. G-6 replaces the verbose NP-level preference summary with a shorter "requires template capture — currently inactive" notice and adds the `p_prefer_min_np_level_summary` key the task required. G-7 places the Option-B stub comment at the top of both calibration files. Earlier commits also fixed that `Card.pickCards()` was always passing `npCards = emptySet()` to the AI picker and that `rearrange()` was not applied to `braveFirst()`, `mightyFirst()`, or `quickFirst()`.

**Watch for:** `CardPriorityScreen.kt` reads `useAiCardPicker` via `.get()` without `remember {}`, so the per-wave warning in `Render.kt` is a snapshot at composition time and will not react if the user toggles the switch while the Card Priority screen is open (confirmed). The duplicate string key added for G-6 — `p_prefer_min_np_level_summary` and `p_battle_config_support_prefer_min_np_level_summary` carry identical text, with the old key now unreferenced — leaves a dead string that translation tooling will sync to all locales (confirmed).

**Verdict**: NEEDS_CHANGES

---

## High-level view

The chain-mode warning in `BattleConfigScreen.kt` correctly uses `remember {}` and reacts to live preference changes. The same warning in `Render.kt` / `CardPriorityScreen.kt` reads the pref via `.get()` at composition time — no recomposition trigger exists, so the warning is stale for the lifetime of a Card Priority screen visit if the AI picker state changes after navigation.

The G-6 string adds `p_prefer_min_np_level_summary` as a new key with the same text as the updated `p_battle_config_support_prefer_min_np_level_summary`. Only the new key is referenced from `PreferredSupportScreen.kt`; the old key is unreferenced but still present — translation tooling will treat it as live.

The `braveChainEnum` thread from `ICardPicker` through `AiCardPicker` and the fallback stub in `ScriptsModule` is complete. The chain-delegation fix in `Card.kt` correctly short-circuits to `ApplyBraveChains.pick()` for `MightyChainPriority`, `QuickFirst`, and `BraveChainPriority` before reaching `AttackPriorityHandler`. Both calibration files have the Option-B stub comment at file level.

---

<details>
<summary>Issues (2)</summary>

1. **Non-reactive AI warning in CardPriorityScreen** — `CardPriorityScreen.kt` reads `vm.battleConfig.useAiCardPicker.get()` once at composition; if the user navigates to Card Priority while AI picker is off and then enables it, the warning in `Render.kt` will not appear until the screen is recreated. Change to `vm.battleConfig.useAiCardPicker.remember()` collected as a Compose state delegate, matching the pattern used in `BattleConfigScreen.kt`.

2. **Stale duplicate string key** — `localized.xml` now contains both `p_battle_config_support_prefer_min_np_level_summary` and `p_prefer_min_np_level_summary` with identical text. `p_battle_config_support_prefer_min_np_level_summary` is no longer referenced from any call site. Remove it, or restore the reference to it in `PreferredSupportScreen.kt` and drop the new key instead — either direction removes the duplicate that translation tooling will otherwise push to all language files.

</details>

---

<details>
<summary>Details</summary>

## Non-reactive warning propagation in CardPriorityScreen

`BattleConfigScreen.kt` observes the pref correctly:

```kotlin
val useAiCardPicker by config.useAiCardPicker.remember()
val braveChains by config.braveChains.remember()
if (useAiCardPicker && braveChains.any { it != BraveChainEnum.None }) { … }
```

`CardPriorityScreen.kt` does not:

```kotlin
val useAiCardPicker = vm.battleConfig.useAiCardPicker.get()
```

`.get()` returns the value at the moment the composable first runs and is not in any snapshot state, so there is no recomposition trigger when the pref changes. Because `CardPriorityScreen` is navigated to from `BattleConfigScreen`, a user who had AI picker off when they entered Card Priority will never see the per-wave warning during that visit even if they enable AI picker from another screen. The fix is `vm.battleConfig.useAiCardPicker.remember()` with the result collected as a Compose state delegate.

## Stale key in localized.xml

Commit `569b486f` updated `p_battle_config_support_prefer_min_np_level_summary` to shorter text. Commit `897b70e2` then added `p_prefer_min_np_level_summary` as a new key with the same text and switched `PreferredSupportScreen.kt` to reference the new key. That leaves `p_battle_config_support_prefer_min_np_level_summary` defined but unreferenced. POEditor sync (triggered on merge by `.github/workflows/`) will treat it as a live string and push it to all language files. The fix is to remove `p_battle_config_support_prefer_min_np_level_summary` from `localized.xml`, or to point `PreferredSupportScreen.kt` back at it and drop the new key.

</details>

---

<details>
<summary>File map</summary>

| File | What changed |
|---|---|
| `CalibrationService.kt` | Option-B stub comment added at file level |
| `NpGaugeReader.kt` | Option-B stub comment added at file level |
| `ScriptsModule.kt` | Fallback `ICardPicker` lambda updated with `braveChainEnum` parameter |
| `AiCardPicker.kt` | `braveChainEnum` parameter added; NP slot rendering changed from raw set to letter labels; chain hint appended to user prompt |
| `BattleConfigScreen.kt` | AI override warning composable added below the AI card picker switch, reactive via `remember {}` |
| `CardPriorityScreen.kt` | `useAiCardPicker` read via `.get()` (non-reactive) and threaded to `CardPriorityView` |
| `CardPriorityView.kt` | `useAiCardPicker` parameter added with default false; threaded to `Render()` |
| `Render.kt` | Per-wave AI override warning added below `BraveChainsItem` |
| `PreferredSupportScreen.kt` | NP level summary switched from old key to `p_prefer_min_np_level_summary` |
| `localized.xml` | `p_brave_chains_ai_override_warning` added; `p_prefer_min_np_level_summary` added; existing NP level summary shortened |
| `ICardPicker.kt` | `braveChainEnum` parameter added with default `BraveChainEnum.None` |
| `ApplyBraveChains.kt` | `rearrange()` now applied in `braveFirst()`, `mightyFirst()`, and `quickFirst()` |
| `Battle.kt` | Comment noting cooldown cold-start behavior when `startWave > 0` |
| `Card.kt` | `npCards` fixed (was always `emptySet()`); `braveChainEnum` passed to AI picker; `MightyChainPriority`/`QuickFirst`/`BraveChainPriority` delegated to `ApplyBraveChains` before `AttackPriorityHandler` |
| `Support.kt` | Comment noting `preferMinNpLevel` applies during MLB fallback retry |
| `ChainPriorityTest.kt` | Three new test cases: mighty-chain all three types, quick-first Quick at index 0, rearrange applied after quick-first |

Full diff: `git -C c:\xampp\htdocs\FGA-EX\.worktrees\synergy-fixes diff master...HEAD`

</details>
