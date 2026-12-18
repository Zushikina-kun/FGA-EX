# FGA-EX Full Investigation Report

**Date**: 2025-07-14  
**Repo HEAD**: `972ff4c3` — v3094 (Redesign the app around Home, Settings and Help tabs)  
**Scope**: 9 features across Tier 1 (quick wins), Tier 2 (medium), and Tier 3 (AI/LLM mode)

---

## Executive Summary

| # | Feature | Key Finding | Risk |
|---|---------|-------------|------|
| 1 | KR support_region_tool.png fix | File is 61×36; needs replacement with ~88×43 PNG; no code changes needed | Very Low |
| 2 | Tap during NP animation | Hook point exists (`skipNp()` in AutoBattle.kt); need new pref + tap-with-delay variant | Low |
| 3 | MLB CE fallback | `ISupportPreferences.mlb` boolean enforced inside `CESelection.check()`; needs new fallback pref + loop counter | Low |
| 4 | Play button location warning | `prefsCore.playBtnLocation` already stored; need bounds check on restore + UI banner | Low |
| 5 | Manual recovery prompt on failure | `IScriptMessages` + `ScriptRunnerMessageBox` can carry a suspending dialog; `ExitReason` needs extension | Medium |
| 6 | Servant priority per-wave toggle | **Already done** — UI, ViewModel, and strings all present in v3094; no changes needed | None |
| 7 | NL → AutoSkill parser | Full grammar documented from source; LLM prompt can be built from the token table below; pure scripts/ JVM work | Medium |
| 8 | AI card picker (Smart Mode) | Card data fully available each turn via `CardParser.parse()`; NP bars not OCR'd today; HTTP client absent — must add OkHttp in app/ | High |
| 9 | Battle script generator UI | Lives in app/ui/battle_config_item/; SkillCommandGroup is the right insertion point | Medium |

No new Android permissions are required for features 1–7 and 9. Feature 8 (network calls) requires `INTERNET` in the manifest.

No existing dependency in `gradle/libs.versions.toml` provides an HTTP client. The only networking-adjacent library in the project is OkHttp (pulled transitively through Coil 3), but it is not declared directly and must be added explicitly for LLM calls.

---

## TIER 1 — Quick Wins

---

### Feature 1 — PR #2357: KR support_region_tool.png fix

#### Finding

The asset at `app/src/main/assets/Kr/support_region_tool.png` is currently **61×36 px** (confirmed by reading PNG header bytes: width bytes 16–19 = 61, height bytes 20–23 = 36, file size 6 209 bytes).

For comparison, all other server copies:

| Server | Dimensions |
|--------|-----------|
| En | 89×43 |
| Jp | 88×42 |
| Tw | 86×42 |
| Cn | 91×46 |
| **Kr** | **61×36 ← wrong** |

The image is used by `SupportBoundsFinder.all()` (file: `scripts/…/supportSelection/SupportBoundsFinder.kt`, lines 14–26):

```kotlin
fun all(): List<SupportBounds> = locations.support.confirmSetupButtonRegion
    .findAll(
        images[Images.SupportConfirmSetupButton],   // → "support_region_tool.png"
        Support.SUPPORT_REGION_TOOL_SIMILARITY,     // = 0.75
    )
```

`Images.SupportConfirmSetupButton` maps to path `"support_region_tool.png"` (`Images.kt` line 18). The image is loaded from the server-specific asset folder by the app's `ImageLoader`. A smaller template means poorer matching on KR devices when the game renders it at the size matching the other servers.

#### Code paths that might need KR-specific adjustment

- `SupportBoundsFinder.kt` — no server branching; purely driven by template match. No change needed.
- `CESelection.kt` — no server branching on the bounds. No change needed.
- `Support.kt` — similarity constant `SUPPORT_REGION_TOOL_SIMILARITY = 0.75` applies to all servers. After the asset is replaced, this may need a small tweak if the new image matches less cleanly, but 0.75 is already lenient.

#### Recommendation

Replace `app/src/main/assets/Kr/support_region_tool.png` with a correctly sized version (target ~88×43 to match Jp). The replacement image must be captured from a Korean-server FGO screenshot at 720p resolution per `docs/agents/coordinates.md`. No Kotlin source changes are needed.

**Files to change**: `app/src/main/assets/Kr/support_region_tool.png` (asset swap only)  
**Coordinate/template flag**: Yes — asset must be re-captured at 720p from a KR device screenshot.

---

### Feature 2 — Issue #2356: Tap during NP animation

#### Finding

`AutoBattle.kt` already has the full BetterFGO NP-skip pipeline. The relevant logic (lines ~212–231 in the loop map):

```kotlin
{ isStartingNp() } to { skipNp() },
```

Where:

```kotlin
private fun isStartingNp() = prefs.gameServer.betterFgo && locations.npStartedRegion.isWhite()

private fun skipNp() {
    0.6.seconds.wait()
    locations.battle.battleSafeMiddleOfScreenClick.click(10)
}
```

So `skipNp()` already taps 10 times in the center when BetterFGO detects a white screen (NP animation). This works for the existing "skip NP cutscene" case.

The issue request is specifically to let users **tap during NP casting** (the moment after the NP command is issued but before the animation finishes). The ask is a configurable toggle: when enabled, FGA taps during the NP animation to trigger BetterFGO's skip faster or more reliably.

The current `clickCommandCards()` flow in `Card.kt` fires NPs via `caster.use(it)` and then continues. After that, `Battle.performBattle()` calls `0.5.seconds.wait()` and returns. The NP animation detection (`isStartingNp`) then fires in the main loop's next iteration.

**Hook point**: The cleanest place is `skipNp()` in `AutoBattle.kt`. It currently does `0.6.seconds.wait()` then taps 10×. A new pref `tapDuringNpAnimation: Boolean` (in `IPreferences` and `PrefsCore`) would let the user toggle this whole block. The existing behavior stays when the pref is off, so no regression is possible.

Alternatively, the wait and click count inside `skipNp()` could be made configurable, but a simple on/off toggle matches the issue description.

#### Files to change

| File | Change |
|------|--------|
| `scripts/…/prefs/IPreferences.kt` | Add `val tapDuringNpAnimation: Boolean` |
| `prefs/…/core/PrefsCore.kt` | Add `val tapDuringNpAnimation = maker.bool("tap_during_np_animation")` |
| `prefs/…/PreferencesImpl.kt` | Delegate `override val tapDuringNpAnimation by prefsCore.tapDuringNpAnimation` |
| `scripts/…/entrypoints/AutoBattle.kt` | In `skipNp()`, gate the click on `prefs.tapDuringNpAnimation` |
| `app/…/ui/settings/BattleGroup.kt` | Add `SwitchPreference` for the new pref |
| `app/src/main/res/values/localized.xml` | Add string keys for title/summary |

**New files**: None  
**Coordinate/template flag**: No — `locations.battle.battleSafeMiddleOfScreenClick` already exists  
**Risk**: Very low. The existing `skipNp()` path is already gated on `prefs.gameServer.betterFgo`; the new pref adds an inner guard.

---

### Feature 3 — Issue #1483: MLB CE fallback

#### Finding

The `mlb` flag is read by `CESelection.check()` in two places (lines 43–45 and 71–75 of `CESelection.kt`):

```kotlin
// Grand servant path
.filter { !supportPrefs.mlb || isGrandLimitBroken(it.region) }

// Normal path
.filter { !supportPrefs.mlb || isLimitBroken(it.region) }
```

So `supportPrefs.mlb == true` forces every CE match to also pass the limit-break star check. When no MLB CE is found on the entire support list (after all refreshes), `SupportSelectionLoop.select()` falls back to the existing `fallbackTo` mode (default: Manual). There is currently no "retry without MLB" path.

The loop iteration counter lives in `SupportSelectionLoop.select()` as `numberOfUpdates` (compared against `commonSupportPrefs.maxUpdates`). The fallback mechanism is already there: when the loop exhausts retries it calls `scrollToTop()` and returns `false`, then `Support.selectSupport()` tries the `fallbackTo` provider.

**What the feature needs**:

1. A new pref `mlbFallback: Boolean` in `ISupportPreferences` / `SupportPrefsCore` / `SupportPreferences`.
2. `SupportSelectionLoop` does not currently know about CE MLB state — the MLB filter is deep inside `CESelection`. Two implementation options:
   - **Option A (preferred)**: Inject a `mlbFallbackEnabled: Boolean` into `PreferredSupportSelection`. After the outer loop returns `false` (no match found), if `mlbFallback` is true, temporarily shadow `supportPrefs.mlb` to `false` and try one more pass. This keeps the fallback inside the same `SupportSelectionLoop` call chain.
   - **Option B**: Add a second `select()` call in `Support.selectSupport()` with a custom `ISupportPreferences` wrapper that overrides `mlb` to false.

Option A is cleaner because it doesn't duplicate the loop. The shadow can be a simple `var` on the `PreferredSupportSelection` instance.

#### Files to change

| File | Change |
|------|--------|
| `scripts/…/prefs/ISupportPreferences.kt` | Add `val mlbFallback: Boolean` |
| `prefs/…/core/SupportPrefsCore.kt` | Add `val mlbFallback = maker.bool("support_pref_ce_mlb_fallback")` |
| `prefs/…/SupportPreferences.kt` | Add `override val mlbFallback by prefs.mlbFallback` |
| `scripts/…/supportSelection/PreferredSupportSelection.kt` | Track fallback state; on first failed pass with `mlb == true && mlbFallback == true`, flip a local flag and retry |
| `app/…/ui/pref_support/PreferredSupportScreen.kt` | Add checkbox for MLB Fallback, visible only when MLB is enabled |
| `app/src/main/res/values/localized.xml` | Add string keys |

**New files**: None  
**Coordinate/template flag**: No  
**Risk**: Low. The change is localized to `PreferredSupportSelection.kt` and the prefs chain.

---

## TIER 2 — Medium Features

---

### Feature 4 — PR #1742: Play button location warning

#### Finding

The play button position is stored in `PrefsCore.playBtnLocation` as a `Pref<Location>` (serialized as `"x,y"`, default `Location()` = 0,0). It is read and written in `ScriptRunnerOverlay.kt`:

```kotlin
private fun restorePlayButtonLocation() {
    prefsCore.playBtnLocation.get().let { location ->
        if (location != Location()) {         // 0,0 → ignored (top-left fallback)
            setPlayBtnLocation(location.x, location.y)
        }
    }
}
```

`setPlayBtnLocation` already coerces to `[0, maxBtnCoordinates]`, so it will never go off-screen in terms of raw coordinates. The issue is that users drag the button to a position that *overlaps* the in-game attack button or other interactive UI elements, which the script then accidentally taps.

**What "recommended area" means**: The FGO UI places the attack button at the bottom-right. The safe zone for the overlay button is essentially the bottom-left quadrant or top-left corner. There is no hardcoded recommended region in the codebase today.

**Implementation approach**:

1. Define a "recommended region" constant in `ScriptRunnerOverlay` (or a companion object) expressed in screen-independent dp or as a fraction of screen height/width, e.g. the bottom-left quadrant.
2. In `restorePlayButtonLocation()` (or `show()`), check if the saved location falls outside the recommended region.
3. If outside, show a one-time snackbar/toast or set a `StateFlow<Boolean>` on `ScriptRunnerUIStateHolder` that the `ScriptRunnerUI` Composable reads to show a warning banner.

The existing `uiStateHolder` pattern is the right channel — `ScriptRunnerUIStateHolder` already manages `uiState`, `isPlayButtonEnabled`, and `isRecording` as mutable state. A new `showPlayButtonWarning: Boolean` state can be added there.

#### Files to change

| File | Change |
|------|--------|
| `app/…/runner/ScriptRunnerOverlay.kt` | Define recommended region; check on `show()`/`restorePlayButtonLocation()` |
| `app/…/runner/ScriptRunnerUIStateHolder.kt` | Add `showPlayButtonWarning: MutableState<Boolean>` |
| `app/…/ui/runner/ScriptRunnerUI.kt` | Show warning banner when `showPlayButtonWarning` is true |
| `app/src/main/res/values/localized.xml` | Warning string |

**New files**: None  
**Coordinate/template flag**: No (this is overlay pixel coordinates, not game coordinates)  
**Risk**: Low. No script logic is touched; overlay UI only.

---

### Feature 5 — Issue #1645: Manual recovery prompt on script failure

#### Finding

When the battle script detects something unexpected (wrong wave count, NP not ready when expected), it currently either continues (potentially doing nothing that turn) or throws a `BattleExitException`. There is no interactive pause-and-prompt path today.

The existing pause mechanism is in `ScriptManager.pause()`: it calls `state.entryPoint.exitManager.pause()` which sets a flag that `EntryPoint` checks between actions. The `ExitManager` and `EntryPoint` are in `libautomata/`.

`ScriptRunnerMessageBox.show()` is a suspending function that shows an overlay dialog and waits for the user to dismiss it. It is called from the coroutine scope in `ScriptManager`.

The challenge: the battle script runs on a dedicated thread (not in the coroutine scope), so it cannot call `messageBox.show()` directly. The bridge is `IScriptMessages`:

```kotlin
interface IScriptMessages {
    fun notify(action: ScriptNotify)
    fun log(item: ScriptLog)
}
```

**Approach**: Add a new `ScriptNotify.ManualRecoveryNeeded(description: String)` variant. When `ScriptMessages` (the `app/` implementation of `IScriptMessages`) receives this notification, it posts to the coroutine scope to show a dialog and sets a `CompletableFuture` or uses a channel to block the script thread until the user responds.

The script's recovery point would be in `Battle.performBattle()` or inside `AutoBattle`'s loop. `StageTracker.checkCurrentStage()` already detects wave transitions; a mismatch between expected and actual stage (or any catch block in `autoSkill.execute()`) is the natural trigger.

The blocking channel approach requires care: the script thread must suspend (not spin-wait) while the UI thread handles the dialog. A `kotlinx.coroutines.channels.Channel<Unit>` with capacity 0 (rendezvous) fits this pattern.

#### Files to change

| File | Change |
|------|--------|
| `scripts/…/IScriptMessages.kt` | Add `data class ManualRecoveryNeeded(val description: String) : ScriptNotify()` |
| `app/…/util/ScriptMessages.kt` | Handle `ManualRecoveryNeeded`: post coroutine to pause script + show dialog |
| `scripts/…/modules/Battle.kt` or `StageTracker.kt` | Detect mismatch and call `messages.notify(ScriptNotify.ManualRecoveryNeeded(...))` |
| `app/src/main/res/values/localized.xml` | UI strings |

**New files**: None  
**Coordinate/template flag**: No  
**Risk**: Medium. The script-thread/UI-thread bridging is subtle; incorrect implementation could deadlock. Must be tested against normal abort and BetterFGO pause flows.

---

### Feature 6 — Issue #1710: Servant priority per-wave toggle

> **Status: COMPLETE** — Verified 2025-07-14 against HEAD. All UI and backend pieces are in place; no code changes required.

#### Finding

This feature is **fully implemented** as of v3094. `IBattleConfig` already declares:

```kotlin
/** One value per wave. Waves past the end use the last value. */
val useServantPriority: List<Boolean>
```

And `BattleConfigCore` stores it via `PerWaveSwitch`:

```kotlin
val useServantPriority = PerWaveSwitch(
    perWave = maker.serialized("use_servant_priority_per_wave", booleanListSerializer, default = emptyList()),
    allWaves = maker.bool("use_servant_priority"),
)
```

`PerWaveSwitch.get()` returns a `List<Boolean>` — an empty per-wave list falls back to the single `allWaves` value. `Card.kt` reads it correctly:

```kotlin
useServantPriority = battleConfig.useServantPriority.inCurrentWave(false),
```

So the data model already handles per-wave configuration. **The UI does not expose it**. The same pattern exists for `useChainPriority`.

Looking at `BattleConfigScreen.kt`, there is no UI for `useServantPriority` at all — it was apparently set through the card priority screen or not surfaced. The card priority screen (`CardPriorityScreen.kt`) has a wave selector (`CardPriorityWaveSelector.kt`) and already shows per-wave layouts.

**All needed UI pieces are already in place**:
- `CardPriorityListItem` has `useServantPriority: MutableState<Boolean>` per wave.
- `CardPriorityViewModel` loads/saves it via `battleConfig.useServantPriority.get()` / `.set(list)` using `PerWaveSwitch`.
- `Render.kt` shows a `CheckboxItem` for `useServantPriority` and reveals the servant-priority drag-sort widget when checked.
- `localized.xml` already has `p_servant_priority = "Servant Priority"`.
- The wave-selector pager provides per-wave navigation.

#### No files need to change

The earlier report's finding ("UI does not expose it") was incorrect — the feature was already present in the base commit `972ff4c3`.

**New files**: None  
**Coordinate/template flag**: No  
**Risk**: None — no changes needed.

---

## TIER 3 — AI/LLM Mode (the EX Features)

---

### Feature 7 — Natural language → AutoSkill command string parser

#### Grammar reference (from source)

The command string is a character-sequence DSL parsed by `AutoSkillCommand.parse()`. The full token table:

| Token(s) | Meaning |
|---------|---------|
| `a`–`i` | Servant skills 1A–3C (servants A/B/C, skills 1/2/3) |
| `j`, `k`, `l` | Master skills A/B/C |
| `o` | Command Spell: NP charge |
| `4`, `5`, `6` | NP for servant in slot A/B/C |
| `t` + `1`/`2`/`3` | Enemy target |
| `x` + starting-code + sub-code | Order change (starting: `1`,`2`,`3`; sub: `4`,`5`,`6`) |
| `n` + digit | Face cards before NP (0–2) |
| `0` | No-op this turn |
| `(targets)` | Multi-target for one skill (comma-free; each target char inside parens) |
| `[code]` | Special target (e.g. `[Ch2A]`, `[Ch3B]`) |
| `,` | Turn separator |
| `,#,` | Wave separator |

Example: `a1,b,np1,#,0,#,a2b2c2n1,np1np2np3` means:  
- Wave 1 Turn 1: servant A skill 1 targeting servant 1  
- Wave 1 Turn 2: servant B all skills, then NP servant 1  
- Wave 2 Turn 1: no-op  
- Wave 3 Turn 1: all 9 servant skills then 1 face card before NP, then NPs 1+2+3

**LLM prompt design**: A system prompt containing the full token table (above), one or two few-shot examples, and the instruction to output only the command string. The user message is the natural-language description. The output is validated by calling `AutoSkillCommand.parse()` on the returned string — if it throws, the UI shows an error.

**Where to implement**: This is a pure parsing/generation task with no Android API needs. The LLM call must live in `app/` (Android HTTP client), but the validation call to `AutoSkillCommand.parse()` stays in `scripts/` (which is correct). The UI entry point is `SkillCommandGroup.kt` in `app/ui/battle_config_item/` — add an "AI Generate" button next to the existing terminal-icon edit button.

#### Files to change / create

| File | Change |
|------|--------|
| `app/…/ui/battle_config_item/SkillCommandGroup.kt` | Add "AI Generate" button that opens a text input dialog |
| `app/…/ui/battle_config_item/AiSkillGeneratorDialog.kt` (new) | Compose dialog: text field for NL description, submit → calls ViewModel |
| `app/…/ui/battle_config_item/BattleConfigScreenViewModel.kt` | Add `generateSkillCommand(nlDescription: String): Flow<Result<String>>` |
| `app/…/llm/LlmClient.kt` (new) | OkHttp-based OpenAI-compatible POST; configurable base URL + model |
| `app/…/llm/AutoSkillPromptBuilder.kt` (new) | Builds system prompt from the token table |
| `prefs/…/core/PrefsCore.kt` | Add `llmBaseUrl`, `llmModelName`, `llmApiKey` prefs |
| `gradle/libs.versions.toml` | Add `okhttp` and `okhttp-coroutines` (or `ktor-client-okhttp`) entries |
| `app/src/main/AndroidManifest.xml` | Add `<uses-permission android:name="android.permission.INTERNET" />` |
| `app/src/main/res/values/localized.xml` | UI strings |

**New dependencies**: OkHttp (or Ktor client) for HTTP. `kotlinx-serialization-json` is already in the catalog and can handle JSON serialization of the OpenAI request/response bodies.

**Risk**: Medium. The LLM output is validated by the existing parser before being accepted, so an incorrect LLM response cannot corrupt the config. The main risk is network permission and ensuring the HTTP client does not bleed Android types into `scripts/`.

---

### Feature 8 — AI card picker (Smart Mode)

#### Finding — what data is available each turn

**Already available**:
- `CardParser.parse()` returns `List<ParsedCard>` with `card` (index 1–5), `type` (Buster/Arts/Quick/Unknown), `affinity` (Weak/Normal/Resist), `servant` (TeamSlot), `fieldSlot`, `isStunned`. This is called once per turn in `Battle.clickAttack()`.
- `BattleState.stage` (wave index, 0-based) and `BattleState.turn` (turn index within wave, 0-based).
- `ServantTracker.deployed: Map<FieldSlot, TeamSlot>` — which servant is in which slot.
- `NPUsage` from `AutoSkill.execute()` — which NPs are scripted this turn.

**Not currently available as structured data**:
- Enemy count per wave: There is no OCR or template-match for enemy HP bars or enemy count. `AutoChooseTarget` clicks based on a priority, but the enemy count is not stored.
- NP charge bars: Not read. The game's NP gauge is not currently matched.

**Architecture constraint**: `scripts/` is pure JVM, no Android/network. The LLM call must live in `app/`. The interface bridge must go through either:
1. A new `ICardPicker` interface in `scripts/` with an `app/` implementation that calls the LLM.
2. `IScriptMessages.notify()` with a blocking response channel (same pattern as Feature 5).

Option 1 is cleaner. `ICardPicker` would look like:

```kotlin
// in scripts/
interface ICardPicker {
    /** Returns indices into cards (0-based). Called from the script thread. */
    fun pick(cards: List<ParsedCard>, npUsage: NPUsage, stage: Int, turn: Int): List<Int>?
    // null = use default FaceCardPriority fallback
}
```

The `app/` implementation does a blocking OkHttp call (using `execute()` not `enqueue()`), since it is called from the script thread which is not a coroutine.

**Card selection pipeline change in `Card.pickCards()`**:

```kotlin
// New optional path:
if (useAiCardPicker) {
    val aiPick = aiCardPicker.pick(cards, npUsage, state.stage, state.turn)
    if (aiPick != null) return aiPick.map { cards[it].card }
}
// fallback to existing priority logic
```

#### Files to change / create

| File | Change |
|------|--------|
| `scripts/…/modules/Card.kt` | Add optional `ICardPicker` injection; call in `pickCards()` before existing priority |
| `scripts/…/prefs/IBattleConfig.kt` | Add `val useAiCardPicker: Boolean` |
| `prefs/…/core/BattleConfigCore.kt` | Add `val useAiCardPicker = maker.bool("use_ai_card_picker")` |
| `prefs/…/BattleConfig.kt` | Delegate `override val useAiCardPicker by prefs.useAiCardPicker` |
| `scripts/…/ICardPicker.kt` (new) | Interface definition (pure JVM, no Android) |
| `app/…/llm/AiCardPicker.kt` (new) | Implements `ICardPicker`; blocking OkHttp call; formats ParsedCard list as JSON |
| `app/…/llm/LlmClient.kt` (new, shared with Feature 7) | Core HTTP client |
| `app/…/di/script/ScriptsModule.kt` | Provide `ICardPicker` binding |
| `app/…/ui/battle_config_item/BattleConfigScreen.kt` | Add toggle for AI card picker (shown only when LLM is configured) |
| `gradle/libs.versions.toml` | OkHttp (shared with Feature 7) |
| `app/src/main/AndroidManifest.xml` | `INTERNET` permission (shared with Feature 7) |

**What the LLM receives**: a JSON object containing the 5 parsed cards (type, affinity, servant slot), the NPs scripted this turn, the wave number, and turn number. The system prompt instructs it to return a JSON array of 3 card indices (0–4).

**Risk**: High. NP charge bars cannot be provided to the LLM (not read today), so the AI cannot make NP-charge-aware decisions. Enemy count is also unavailable. The AI can still make meaningful decisions from card type + affinity + servant priority, but it is limited compared to what a human would see. Recommend implementing with an explicit fallback to the existing priority system when the LLM call fails or times out.

**Test coverage**: The `scripts/` module is the only one with unit tests (`./gradlew :scripts:test`). `ICardPicker` is an interface, so it can be mocked with MockK in existing test infrastructure. `Card.pickCards()` is `private` — tests would need to exercise it through `Card.clickCommandCards()`.

---

### Feature 9 — Battle script generator UI

#### Finding

The existing "Command Editor" (SkillMakerActivity, `app/ui/skill_maker/`) is the interactive GUI for building the command string action by action. Users navigate skill → target screens and the result is assembled into the string format.

For the AI generator, the natural home is **inside `SkillCommandGroup.kt`** in `app/ui/battle_config_item/`. That composable already has:
- The parsed command summary display
- The terminal-icon button to open text editing
- A call to `openSkillMaker` to launch `SkillMakerActivity`

A third button ("AI ✨") would open a bottom sheet or dialog where the user describes their strategy in plain text and the AI returns the command string. This is the same flow as Feature 7's "NL → command string" capability — Feature 9 is the UI wrapper for it.

Additional "battle script generator" framing (entering quest node info + party) would be a separate screen accessible from `BattleConfigScreen`. Given that the SkillMaker already handles visual construction, the generator complements it by filling in the string from a description rather than replacing the SkillMaker.

#### Files to change / create

| File | Change |
|------|--------|
| `app/…/ui/battle_config_item/SkillCommandGroup.kt` | Add AI-generate button |
| `app/…/ui/battle_config_item/AiSkillGeneratorDialog.kt` (new, shared with F7) | Bottom sheet UI |
| `app/…/ui/battle_config_item/BattleConfigScreenViewModel.kt` | ViewModel method for LLM call |

This feature has no independent scripts/ or prefs/ changes beyond those introduced in Feature 7.

---

## Cross-Cutting: HTTP Client and LLM Infrastructure

### Current state

`gradle/libs.versions.toml` has no OkHttp, Retrofit, or Ktor entry. Coil 3 (`coil_version = "3.6.3"`) pulls OkHttp transitively, but it is not declared and cannot be reliably used without an explicit dependency declaration.

`AndroidManifest.xml` has no `INTERNET` permission. Features 7, 8, and 9 all require it.

### SmartSpend pattern adaptation

SmartSpend's `llm_service.dart` uses:
- An OpenAI-compatible POST to a configurable base URL (`AppConfig.groqBaseUrl`)
- A configurable API key and model name
- Auto-fallback across up to 16 providers on 401/429/timeout
- `temperature: 0.1` for deterministic output

The Kotlin equivalent should:
1. Use OkHttp `OkHttpClient` with a 20-second `callTimeout`.
2. Use `kotlinx-serialization-json` (already in catalog: `kotlinx-serialization-json`) for request/response bodies.
3. Store `llmBaseUrl`, `llmApiKey`, `llmModelName` in `PrefsCore` with defaults pointing to a free OpenAI-compatible endpoint (e.g. `https://api.groq.com/openai/v1/chat/completions`).
4. On HTTP 401/429, attempt a configurable secondary URL (or simply report the error to the user via `ScriptRunnerMessageBox`).

### New entries needed in `gradle/libs.versions.toml`

```toml
# [versions]
okhttp_version = "4.12.0"

# [libraries]
okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp_version" }
okhttp-logging = { group = "com.squareup.okhttp3", name = "logging-interceptor", version.ref = "okhttp_version" }
```

OkHttp 4.x targets Java 8 API, compatible with minSdk 24 and bytecode Java 11.

### Module placement

Per `AGENTS.md`: `scripts/` must remain Android-free and pure JVM. All HTTP calls must live in `app/`. Interfaces exposed to `scripts/` (`ICardPicker`, any future `ILlmCallback`) must be in `scripts/` as pure Kotlin interfaces with no Android types in their signatures.

---

## Build & Test Commands

```bash
# Compile check
./gradlew :app:compileDebugKotlin

# Unit tests (scripts/ module only)
./gradlew :scripts:test

# Lint
./gradlew lint

# Format before commit
./gradlew spotlessApply
```

There are no existing tests for `CESelection`, `SupportBoundsFinder`, `Battle`, `StageTracker`, or `AutoBattle` — these are Android-service-wired classes. `CardParser` and the attack handler classes in `scripts/modules/attack/` are testable but have no current test files. Any new logic added to `scripts/` for features 3, 7, and 8 should have unit tests added in `scripts/src/test/`.

---

## Conclusions and Recommendations

**Implement in this order** (each builds on or is independent of the previous):

1. **F1** (KR asset) — 30-minute fix, zero risk. Needs a Korean-server screenshot.
2. **F6** (Servant priority per-wave UI) — backend already done, UI-only change, very safe.
3. **F4** (Play button warning) — self-contained UI/overlay change.
4. **F2** (NP tap toggle) — small pref + one-line guard.
5. **F3** (MLB fallback) — localized to PreferredSupportSelection + prefs.
6. **F5** (Manual recovery) — requires the script-thread/coroutine bridge; needs careful testing.
7. **F7 + F9** (NL→command + generator UI) — implement together since they share `LlmClient` and `AiSkillGeneratorDialog`. Add OkHttp and INTERNET permission first.
8. **F8** (AI card picker) — most complex; depends on `LlmClient` from F7; recommend building only after F7 is working.

**What to do before starting F7/F8/F9**:
- Read `docs/agents/servers-and-assets.md` and `docs/agents/automation-scripts.md` for injection rules.
- Decide on a default free LLM provider URL to ship as the default (Groq's public endpoint requires a free API key; OpenRouter has a free tier).
- Consider a "LLM not configured" empty state in the UI that gracefully degrades to the existing behavior.
