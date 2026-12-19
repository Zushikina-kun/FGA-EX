# FGA-EX Investigation 2 — AI Recovery Gaps, Oversight Audit, Speed Optimizations

Generated from HEAD `eeb68c27` (commits `b1c0f93e`..`eeb68c27` above `origin/master`).

---

## Executive Summary

**Goal 1 (AI recovery gaps):** AutoSkill exceptions propagate through Battle.kt's catch block which notifies then re-throws, terminating the run as `Unexpected`. No hook point exists to let AI decide skills for a single turn. The state needed to generate a fallback command string *is* available at the exception site. NP gauge reading does not exist anywhere in the codebase; existing NP templates only identify NP *type* (Buster/Arts/Quick), not charge percentage.

**Goal 2 (Oversight audit):** Seven distinct issues found:  
1. `ICardPicker.pick()` validates indices against `0..4` in `AiCardPicker` but against `cards.indices` in `Card.kt` — these two checks are inconsistent and both required.  
2. `LlmClient` Gemini model names (`gemini-3.5-flash`, `gemini-3.5-flash-lite`) do not exist — will produce HTTP 404 for every Gemini call.  
3. Several Groq model IDs in `buildChain()` are unverifiable against public Groq docs and will silently fail.  
4. The `ManualRecoveryNeeded` `runBlocking{withContext(scope)}` path is safe against `Stop` but has a subtle freeze risk if the user presses Stop *while the dialog is open*.  
5. `tapDuringNpAnimation` defaults to `true` — existing BetterFGO users who never set this pref will get the same behavior as before (taps happen).  
6. `Support.kt` MLB fallback correctly propagates success via early `return`.  
7. `ScriptRunnerOverlay.restorePlayButtonLocation()` uses `display.metrics` which is live from the `WindowManager` — safe at any call time.

**Goal 3 (Speed optimizations):** Nine actionable speed-ups identified, totalling roughly 2–4 seconds per turn for fast devices. The largest individual gains are `waitBeforeCards` (2 s default, replaceable by `waitVanish`) and the `4 s + 5 s` fixed post-support wait.

---

## Goal 1 — AI Recovery Hook Points

### 1a. AI Skill Fallback

**Where AutoSkill can throw:**  
`Battle.performBattle()` calls `autoSkill.execute(state.stage, state.turn)` inside a `try/catch (e: Exception)`. When `autoSkill.execute()` throws (e.g. from `Caster.castServantSkill()` → `waitForAnimationToFinish()` failing, or from `AutoSkillCommand` returning no entry for the stage/turn), the catch block at `Battle.kt:85-93` fires:

```kotlin
} catch (e: Exception) {
    if (prefs.manualRecoveryOnScriptFailure) {
        messages.notify(ScriptNotify.ManualRecoveryNeeded("Unexpected battle state detected…"))
    }
    throw e          // ← re-throws, reaches AutoBattle.ExitReason.Unexpected
}
```

The re-throw propagates to `AutoBattle.script()` → `ExitReason.Unexpected(e)` → `ExitException`, which terminates the run entirely. There is no current path to continue the battle with AI-decided skills.

**State available at the catch site in `Battle.kt`:**

| Field | Source | Description |
|-------|--------|-------------|
| `state.stage` | `BattleState` | Current wave index (0-based) |
| `state.turn` | `BattleState` | Current turn within wave |
| `servantTracker.deployed` | `ServantTracker` | `Map<FieldSlot, TeamSlot>` of field slots |
| `servantTracker.deployed.size` | Same | How many servants on field |
| `caster` | `Caster` | Can cast skills/NPs directly |
| `autoSkill.skillCommand[stage, turn]` | `AutoSkillCommand` | Returns the failed command list |

**Recommended hook point:** Replace the `throw e` in `Battle.kt:92` with a call to an `IAiSkillAdvisor.decideFallback(stage, turn, deployed): AutoSkillCommand.Turn` that returns a single-turn command list (or null to skip). If non-null, execute it via `AutoSkill.execute()` or directly via `Caster`. If null, fall through to the existing throw. The interface should live in `scripts/` (pure JVM, like `ICardPicker`) and be implemented in `app/llm/`.

**How to generate the command string for AutoSkill:**  
The LLM-based implementation would call `LlmClient.complete()` with a system prompt describing FGO turn structure and a user prompt encoding `stage`, `turn`, deployed servant slots and their known skills. The response would be a skill command string (e.g. `"a1b2"`) parsed by `AutoSkillCommand.parse()`. This is the same infrastructure used by `AiSkillGeneratorDialog` for pre-generating battle scripts, so the parsing path already exists.

### 1b. AI Anomaly Recovery (ManualRecoveryNeeded)

**Current path:**  
`Battle.performBattle()` catch block → `messages.notify(ScriptNotify.ManualRecoveryNeeded(description))` → `ScriptMessages.notify()` → `runBlocking { withContext(scope.coroutineContext) { messageBox.show(…) } }` (blocks the script thread until user dismisses the dialog).

The exception is then re-thrown, so the dialog is shown but the run exits immediately after dismissal. The user cannot actually "recover" — they only see a notification before the exit screen appears.

**Screen-readable state at failure:**  
At `Battle.kt:85`, the same state table as above applies. Additionally, the last screenshot is accessible via `IFgoAutomataApi.useSameSnapIn{}` / `getPattern()`. What is *not* readable without additional code: enemy HP bars, servant HP, NP gauge percentages.

**Recommended extension:** Before `throw e`, call an `IAiAnomalyAdvisor.suggest(description, stage, turn, deployed): AnomalyAction?` that can return `AnomalyAction.SkipTurn` (call `clickAttack()` and pick cards normally) or `AnomalyAction.RetrySkills(commandOverride)`. The interface lives in `scripts/`; the LLM impl in `app/llm/`. The existing `ManualRecoveryNeeded` path remains for when no AI key is configured.

### 1c. NP Gauge Reading

**What exists today:**  
- `np_buster.png`, `np_art.png`, `np_quick.png` in `app/src/main/assets/En/` are used in `ServantTracker.detectNpCardType()` to identify the **type** of an NP by matching the NP card splash in the servant details dialog. This runs off a screenshotted card region, not the NP gauge bar.
- `CommandCard.NP.A/B/C` click locations in `AttackScreenLocations.kt` are fixed coordinates for tapping NP cards. There is no region definition covering the NP charge percentage bar.
- `BattleScreenLocations.kt` and `AttackScreenLocations.kt` have no gauge-reading region at all.
- `IFgoAutomataApi` / `AutomataApi` expose `Region.detectText(upscale)` (Tesseract OCR) and `Region.getPattern()` (template match).

**What it would take to add NP% reading:**

The NP gauge bar in FGO runs horizontally under each servant's portrait. At 1440p, rough coordinates per slot (measured from the attack screen, before the face cards appear — the gauge is visible on the battle screen):

| Slot | Region (1440p, centered X) |
|------|---------------------------|
| A | approx. `Region(-580, 1230, 320, 20)` |
| B | approx. `Region(0, 1230, 320, 20)` |
| C | approx. `Region(580, 1230, 320, 20)` |

*(These would need to be measured from actual screenshots per the `docs/agents/coordinates.md` process.)*

**Method options:**

1. **Template matching (threshold):** Capture the gauge bar as a pattern and measure the width of the lit (yellow) portion vs. total bar width. This requires careful thresholding and would give a pixel ratio rather than a true percentage. Accuracy is affected by buffs that change the gauge colour.

2. **OCR:** The percentage number "100%" appears as a small digit above the gauge when it reaches 100%. Below 100% the bar only shows a visual fill. OCR is not useful unless a numerical readout is present.

3. **Pixel colour check (`isWhite`/`isBlack` as a proxy):** Check if the right end of the gauge bar is lit — a rough "is NP ≥ 90%" binary check. This is simpler than full percentage but still needs coordinates.

**Recommended approach:** Template matching with a width-ratio calculation. Add `NpGaugeRegion(slot: FieldSlot)` regions to `BattleScreenLocations.kt`, capture the region as a `Pattern`, and measure the lit proportion with a brightness threshold using the existing `Pattern.threshold()` method already used in `StageTracker`. Similarity thresholds used elsewhere (e.g. `minSimilarity` = 0.80) would apply; for colour-based detection `0.6` is typically sufficient.

**Rating: INFO** — NP% reading would meaningfully improve `AiCardPicker` prompts, but no existing code reads it and coordinates are unverified.

---

## Goal 2 — Oversight and Gaps Audit

### Finding 1: AiCardPicker index range mismatch — WARNING

**Files:** `app/llm/AiCardPicker.kt:32`, `scripts/modules/Card.kt:70`

`AiCardPicker.pick()` validates: `indices.all { it in 0..4 }` — always allows indices 0–4.  
`Card.kt.pickCards()` validates: `aiPick.all { it in cards.indices }` — only allows indices within the actual list length.

When the LLM returns an index (say `4`) and there are fewer than 5 cards on screen (can happen on some edge-case or test setups), the check in `AiCardPicker` passes (`4 in 0..4`) but `cards[4]` would throw `IndexOutOfBoundsException` in `Card.kt` at `aiPick.map { cards[it].card }` (line 71). The `try/catch (e: Exception)` around the AI picker in `Card.kt:63-74` catches this and falls back to priority logic, so it is not a crash but a silent AI bypass.

The `AiCardPicker` prompt also says `0-4` but face cards are always exactly 5 (positions 0–4), so in normal battle flow this is benign. The mismatch only matters if `cards.size < 5` for any reason (e.g. in tests or future changes). Both validations should use `cards.indices`.

### Finding 2: Gemini model names do not exist — BLOCKER

**File:** `app/llm/LlmClient.kt:65-66`

```kotlin
chain += Triple(GEMINI_URL, geminiKey, "gemini-3.5-flash")
chain += Triple(GEMINI_URL, geminiKey, "gemini-3.5-flash-lite")
```

The Gemini OpenAI-compatible endpoint at `generativelanguage.googleapis.com/v1beta/openai/chat/completions` supports `gemini-1.5-flash`, `gemini-1.5-pro`, `gemini-2.0-flash`, `gemini-2.0-flash-lite` (as of mid-2025). There is no model named `gemini-3.5-flash` or `gemini-3.5-flash-lite`. Every call to these models will return HTTP 404 or a model-not-found error. Since the error handling treats non-200 responses as non-fatal, the client will skip both Gemini entries silently and move on to Groq. The user's Gemini key is effectively unused despite being configured.

**Fix:** Change to `"gemini-2.0-flash"` and `"gemini-2.0-flash-lite"` (or `"gemini-1.5-flash"` / `"gemini-1.5-flash-8b"` for the lite variant).

### Finding 3: Several Groq model IDs are likely invalid — WARNING

**File:** `app/llm/LlmClient.kt:67-73`

```kotlin
chain += Triple(GROQ_URL, groqKey, "openai/gpt-oss-120b")
chain += Triple(GROQ_URL, groqKey, "qwen/qwen3.6-27b")
chain += Triple(GROQ_URL, groqKey, "qwen/qwen3.8-27b")
chain += Triple(GROQ_URL, groqKey, "groq/compound")
chain += Triple(GROQ_URL, groqKey, "groq/compound-mini")
```

Groq's public model list (as of mid-2025) uses IDs like `llama-3.3-70b-versatile`, `mixtral-8x7b-32768`, `gemma2-9b-it`, `qwen-qwq-32b`, `compound-beta`, `compound-beta-mini`. The IDs above do not match Groq's naming convention. `openai/gpt-oss-120b` is an internal OpenAI training model not served via Groq. `qwen/qwen3.6-27b` and `qwen/qwen3.8-27b` are non-standard. Each will produce HTTP 400/404 from Groq, be skipped silently, and exhaust the fallback chain before the keys are exhausted.

**Fix:** Replace with verified Groq model IDs. Recommended chain additions: `"llama-3.3-70b-versatile"`, `"compound-beta"`, `"compound-beta-mini"`, `"qwen-qwq-32b"` (Groq does host Qwen models but under different IDs).

### Finding 4: LlmClient `response.use{}` body-closing — INFO

**File:** `app/llm/LlmClient.kt:163-182`

```kotlin
val response = httpClient.newCall(requestBuilder.build()).execute()
response.use { resp ->
    val bodyStr = resp.body?.string() ?: ""
    …
}
```

`response.use{}` calls `Response.close()` when the block exits, which closes both the response and its body. If `resp.body` is null, `bodyStr` is `""` and the parse throws `LlmException("Empty response…", fatal = false)` inside `use{}` — `close()` still runs because `use` calls it in `finally`. All paths are correct. No leak.

### Finding 5: ManualRecoveryNeeded + Stop interaction — WARNING

**File:** `app/util/ScriptMessages.kt:165-169`, `libautomata/ExitManager.kt`

```kotlin
is ScriptNotify.ManualRecoveryNeeded -> {
    runBlocking {
        withContext(scope.coroutineContext) {
            messageBox.show(title, message)   // suspends until dialog dismissed
        }
    }
}
```

`runBlocking{withContext(scope.coroutineContext){…}}` runs `messageBox.show()` on the service's coroutine scope. The script thread is blocked inside `runBlocking`. If the user presses **Stop** while the dialog is open:

1. `ScriptManager.stopScript()` calls `state.entryPoint.stop()` → `ExitManager.exit()` → `scope.cancel()`.
2. `ExitManager.exit()` cancels the `scope` inside `ExitManager`. That scope is *not* the service scope used by `ScriptMessages`.
3. The `withContext(scope.coroutineContext)` where `scope` is the `@ServiceCoroutineScope` has its coroutine context cancelled when the service scope is cancelled (service shutdown) — but *not* when only the script's `ExitManager.scope` is cancelled.

**Result:** Pressing Stop while the dialog is open will cancel `ExitManager.scope`, but `messageBox.show()` continues to block the script thread. The dialog remains visible. The script thread can only resume after the user dismisses the dialog, at which point the next `checkExitRequested()` (inside the next image search or wait) will throw `ScriptAbortException`. This is not a deadlock — the script does eventually exit — but the user must still dismiss the dialog manually before the stop takes effect. This was the original deadlock fixed in commit `515bbdc6`. The current behavior is acceptable but could be improved by cancelling the dialog coroutine when `ExitManager.exit()` is called.

### Finding 6: tapDuringNpAnimation default = true — INFO

**File:** `prefs/core/PrefsCore.kt:89`, `scripts/entrypoints/AutoBattle.kt:447-449`

```kotlin
val tapDuringNpAnimation = maker.bool("tap_during_np_animation", true)
```

`maker.bool` uses `FlowSharedPreferences.getBoolean(key, default)`. For users who have never set this key, `SharedPreferences.getBoolean("tap_during_np_animation", true)` returns `true`. The original behavior in vanilla BetterFGO was to always tap during NP animations (`locations.battle.battleSafeMiddleOfScreenClick.click(10)` unconditionally). With the toggle introduced in commit `ed7f8e07`, the default matches the original behavior. **Existing BetterFGO users will see no behavior change.** New users will also tap by default. This is correct.

### Finding 7: MLB fallback propagation — INFO

**File:** `scripts/modules/Support.kt:21-32`

```kotlin
fun selectSupport(selectionMode: …) {
    val provider = decider.decide(selectionMode)
    if (!loop.select(provider)) {
        if (supportPrefs.mlb && supportPrefs.mlbFallback && provider === preferredSupportSelection) {
            preferredSupportSelection.mlbFallbackMode = true
            try {
                if (loop.select(provider)) return    // ← early return propagates success
            } finally {
                preferredSupportSelection.mlbFallbackMode = false
            }
        }
        val fallback = decider.decide(supportPrefs.fallbackTo)
        if (!loop.select(fallback)) {
            ManualSupportSelection.select()
        }
    }
}
```

The `if (loop.select(provider)) return` on the MLB fallback path correctly returns from `selectSupport()` when the fallback retry succeeds. `SupportSelectionLoop.select()` itself calls `matched.click()` and returns `true` when done. The result is propagated correctly up to `AutoBattle.support()`.

### Finding 8: ScriptRunnerOverlay play button location — INFO

**File:** `app/runner/ScriptRunnerOverlay.kt:60-61`, `app/util/DisplayHelper.kt:11-13`

```kotlin
init {
    …
    val m = display.metrics           // called in init block
    scriptCtrlBtnLayoutParams.y = maxOf(m.widthPixels, m.heightPixels)
}
```

`DisplayHelper.metrics` is a `val` with a getter that calls `display.getRealMetrics(it)` fresh each time. `Display.getRealMetrics()` reads from the `WindowManager`'s `defaultDisplay`, which is available as soon as the `WindowManager` service exists (before any view is attached). The `init` block runs when the `ScriptRunnerService` is created and injects `DisplayHelper` via Hilt, by which point `WindowManager` is a system service that always exists. `restorePlayButtonLocation()` is called from `show()`, which is also after service creation. No timing hazard.

### Finding 9: Pref chain completeness for new prefs — INFO

All new prefs introduced in commits `b1c0f93e`..`eeb68c27` follow the full chain:

| Pref | PrefsCore | IPreferences | PreferencesImpl | UI |
|------|-----------|--------------|-----------------|-----|
| `tapDuringNpAnimation` | `PrefsCore.kt:89` | `IPreferences.kt` | `PreferencesImpl.kt` | implied via `BattleConfigScreen` toggle |
| `manualRecoveryOnScriptFailure` | `PrefsCore.kt:91` | `IPreferences.kt` | `PreferencesImpl.kt` | implied |
| `llmOpenRouterKey`/`llmGeminiKey`/`llmGroqKey` | `PrefsCore.kt:93-96` | `ILlmPreferences.kt` → `IPreferences.llm` | `PreferencesImpl.kt:llm` object | `LlmGroup.kt` |
| `useAiCardPicker` | `BattleConfigCore.kt` | `IBattleConfig.kt` | `BattleConfig.kt` | `BattleConfigScreen.kt` |

No broken link found.

### Finding 10: Hilt binding for Card + ICardPicker — INFO

**File:** `app/di/script/ScriptsModule.kt:provideCardPicker()`, `scripts/modules/Card.kt`

`Card` is `@Inject constructor(…, private val aiCardPicker: ICardPicker)`. `ScriptsModule.provideCardPicker()` is a `@Provides` method in the `@ScriptScope` component. It returns either an `AiCardPicker` instance or a no-op lambda object. Hilt resolves `ICardPicker` from this provider correctly. No `@Binds` for `ICardPicker` exists (would conflict with `@Provides`). The `@ScriptScope` annotation ensures one instance per script run. This is correct.

---

## Goal 3 — Speed Optimizations

All times are **wall-clock per occurrence** at default settings. The `waitMultiplier` pref (default 100 = 1×) applies to all `.wait()` calls via `RealWaiter`, so actual device times may differ.

### Tier 1: Safe to reduce or replace with event-driven checks

#### S1 — `waitBeforeCards` (2 000 ms) — OPTIMIZATION

**File:** `Battle.kt:66` — `prefs.waitBeforeCards.wait()` after `waitVanish(BattleScreen, 5s)`  
**What it waits for:** Card images to fully render after the attack screen appears.  
**Current:** 2 000 ms (user-configurable, default 2 s).  
**Risk:** Reducing this causes cards to be read before they fully appear, causing misidentification. The `waitVanish(BattleScreen, 5s)` already waits for the battle UI to disappear, but cards render slightly after that.  
**Recommendation:** Add a `waitAppear` on the first face card region (e.g. `locations.attack.affinityRegion(CommandCard.Face.A).exists(images[Images.SomeFaceCard], 2.seconds)`) and reduce the default to 500 ms as a floor. This would shave up to 1 500 ms per turn on fast devices. Add a user note in the pref description.

#### S2 — `0.5 seconds.wait()` after `clickCommandCards` (Battle.kt:102) — OPTIMIZATION

**File:** `Battle.kt:102`  
**What it waits for:** Card tap animations to register before the main loop re-checks the screen.  
**Risk:** Low — the main loop immediately tries to match the battle screen again; if cards were misregistered the loop catches it on the next iteration.  
**Recommendation:** Reduce to 0.3 s (saves ~200 ms per turn).

#### S3 — BetterFGO `skipNp()` 0.6 s wait — OPTIMIZATION

**File:** `AutoBattle.kt:448`  
**What it waits for:** A fixed delay before tapping the screen to trigger NP skip. The comment implies a settle time.  
**Recommendation:** Reduce to 0.3 s. The 10 rapid taps that follow cover any animation timing variance.

#### S4 — `SupportSelectionLoop` 0.5 s delay before first search — OPTIMIZATION

**File:** `SupportSelectionLoop.kt:23`  
**What it waits for:** "Delay to prevent early refresh in the first search" — presumably to let the support list finish loading.  
**Current:** `screen.delay(0.5.seconds)` (not multiplied, via `duration.wait(false)`).  
**Current guard:** `waitForSupportScreenToLoad()` runs first, which calls `waitTillListLoads()` which polls until `noSupportsPresent() || someSupportsPresent()`.  
**Recommendation:** This 0.5 s is redundant if `waitTillListLoads()` has already confirmed the list is loaded. Remove it or reduce to 0.1 s. Saves 0.5 s per support screen visit.

#### S5 — `SupportSelectionLoop` scroll wait 0.3 s — OPTIMIZATION

**File:** `SupportSelectionLoop.kt:46`  
**What it waits for:** Screen to settle after a scroll before the next check.  
**Recommendation:** Reduce to 0.15 s. The polling loop in `waitTillListLoads` already handles unloaded states; a shorter scroll wait has negligible risk.

#### S6 — `SupportScreen.refresh()` 1 s wait after clicking Update — OPTIMIZATION

**File:** `SupportScreen.kt:46` (inside `refresh()`)  
**What it waits for:** The confirmation dialog to appear after the Update button is clicked.  
**Current:** `1.seconds.wait()` then click `updateYesClick`.  
**Recommendation:** Replace with `locations.support.updateYesClick.exists(images[Images.Yes], 2.seconds)` and click when visible. Saves up to 1 s per refresh. If that check is impractical, reduce to 0.5 s.

### Tier 2: Technically reducible but device-dependent

#### S7 — `Caster.openMasterSkillMenu()` 1.5 s wait — OPTIMIZATION

**File:** `Caster.kt:196`  
**What it waits for:** Master skill menu to open and render (comment: "Increased from 0.5 to 1.5 seconds for slower devices").  
**Recommendation:** Keep at 1.5 s as the floor but add a `waitAppear` on the first master skill button region. Add a faster path: `exists(images[Images.MasterSkill], 1.5s)` — exits as soon as the menu appears. Saves ~0.5–1 s per master skill use on fast devices.

#### S8 — `Caster.castSkill()` command-spell 0.5 s waits — OPTIMIZATION

**File:** `Caster.kt:75`, `Caster.kt:83`  
**What they wait for:** Command spell menu animation.  
**Recommendation:** Replace with `waitAppear` on `confirmCommandSpellRegion` for the first 0.5 s and `extraInfoWindowCloseClick` region for the second. Command spells are rare so the absolute saving is small.

#### S9 — `AutoBattle.support()` fixed 4 s + 5 s — OPTIMIZATION

**File:** `AutoBattle.kt:411,417`  
**What they wait for:**  
- 4 s: party selection screen to appear after support selection.  
- 5 s: battle intro to finish so the main loop can detect the battle screen.  
**Current cost:** 9 s every first run (not on `isContinuing` = `repeatQuest` paths).  
**Recommendation:** Replace the 5 s with `locations.battle.screenCheckRegion.exists(images[Images.BattleScreen], 15.seconds)` — exits as soon as the battle starts. The 4 s before `startQuest()` could become `waitAppear` on the Start Quest button (or simply reduce to 2 s). Combined saving: 2–5 s per new run. The comment "Uses less battery" is valid; a battery-saving mode could keep the fixed wait behind a pref.

### Tier 3: Do not reduce

| Location | Why |
|----------|-----|
| `Caster.orderChange()` 0.3 × 3 + 15 s | The 15 s `waitForAnimationToFinish` handles the Order Change cutscene; the 0.3 s gaps are UI settle times for a multi-step dialog. Reducing risks misclicks. |
| `AutoBattle.afterSelectingQuest()` 2.5 s | Comment: "delay so refill with copper is not disturbed." Copper refill dialog timing is device-dependent and the safety margin is intentional. |
| `ConnectionRetry.retry()` 2 s | Server response time for connection retry. No image event to wait for. |
| `Caster.waitForAnimationToFinish()` 2 s vanish + 5 s exist | These are timeouts for real in-game animations, not arbitrary delays. Reducing the timeout increases false-positive animation-missed errors. |
| `AutoBattle.support()` 4 s before `startQuest()` | Only safe to convert to `waitAppear`; not safe to cut unconditionally. |

---

### Complete Hardcoded Duration Inventory (battle automation path only)

| File | Line | Value | Waiting For | Safe to Reduce? |
|------|------|-------|-------------|-----------------|
| `Battle.kt` | 64 | `5.seconds` (waitVanish timeout) | Attack button disappear | No — timeout |
| `Battle.kt` | 66 | `prefs.waitBeforeCards` (2 000 ms default) | Cards to render | Yes → event-driven (S1) |
| `Battle.kt` | 72 | `prefs.waitBeforeTurn` (500 ms default) | Turn start settle | Marginal — user-configurable |
| `Battle.kt` | 102 | `0.5 s` | Post-card animation | Yes → 0.3 s (S2) |
| `AutoBattle.kt` | 207 | `0.5 s` | Bond screenshot settle | Low priority |
| `AutoBattle.kt` | 268 | `0.5 s` | Story skip dialog | No — dialog timing |
| `AutoBattle.kt` | 283 | `0.5 s` | Story skip yes dialog | No — dialog timing |
| `AutoBattle.kt` | 411 | `4 s` | Quest start screen | Yes → waitAppear (S9) |
| `AutoBattle.kt` | 417 | `5 s` | Battle intro | Yes → event-driven (S9) |
| `AutoBattle.kt` | 429 | `0.5 s` | Story skip confirmation | No |
| `AutoBattle.kt` | 448 | `0.6 s` | BetterFGO NP skip settle | Yes → 0.3 s (S3) |
| `AutoBattle.kt` | 465 | `2 s` | Quest entry after refill | Marginal — refill timing |
| `AutoBattle.kt` | 488 | `2.5 s` | Copper refill settle | No — explicit comment |
| `Caster.kt` | 75 | `0.5 s` | Command spell menu | Yes → waitAppear (S8) |
| `Caster.kt` | 83 | `0.5 s` | Command spell confirm | Yes → waitAppear (S8) |
| `Caster.kt` | 183 | `0.5 s` | Enemy target settle | Yes → 0.3 s (marginal) |
| `Caster.kt` | 196 | `1.5 s` | Master skill menu open | Yes → waitAppear (S7) |
| `Caster.kt` | 213 | `0.3 s` | Order change target select | No |
| `Caster.kt` | 218 | `0.3 s` | Order change target select | No |
| `Caster.kt` | 223 | `0.3 s` | Order change dialog close | No |
| `Caster.kt` | 238 | `0.5 s` | Enemy target extra menu | Yes → 0.3 s (marginal) |
| `ConnectionRetry.kt` | 16 | `2 s` | Server response | No |
| `SupportSelectionLoop.kt` | 23 | `0.5 s` | Support list settle | Yes → remove (S4) |
| `SupportSelectionLoop.kt` | 46 | `0.3 s` | Scroll settle | Yes → 0.15 s (S5) |
| `SupportScreenRefresher.kt` | 61 | `1 s` (dialog wait) | Dialog close | Marginal |
| `SupportScreenRefresher.kt` | 21 | `0.5 s` (poll interval) | Refresh availability | Marginal |
| `SupportScreen.kt` | 46 | `1 s` | Update dialog appear | Yes → waitAppear (S6) |
| `SkillSpam.kt` | 24 | `0.25 s` | Skill icon load | Yes → 0.1 s (marginal) |
| `AutoChooseTarget.kt` | 26 | `0.5 s` | Target selection settle | Yes → 0.3 s (marginal) |
| `FirstSupportSelection.kt` | 14 | `0.5 s` | Support list settle | Marginal — before click |
| `Caster.kt` | 45 | `2 s` (waitVanish) | Skill animation check | No — timeout |

---

## Prioritized Action List

| Priority | Severity | Item | File(s) | Expected Gain |
|----------|----------|------|---------|---------------|
| 1 | BLOCKER | Fix Gemini model names (`gemini-3.5-flash` → `gemini-2.0-flash`, `gemini-3.5-flash-lite` → `gemini-2.0-flash-lite`) | `LlmClient.kt:65-66` | Gemini key starts working |
| 2 | WARNING | Fix Groq model IDs to use verified names from Groq's model list | `LlmClient.kt:67-73` | LLM fallback chain works |
| 3 | WARNING | Add AI skill fallback hook in `Battle.kt:92` — interface + no-op default | `Battle.kt`, new `IAiSkillAdvisor` in `scripts/` | Anomaly recovery path |
| 4 | WARNING | AiCardPicker: validate indices against `cards.indices` not `0..4` | `AiCardPicker.kt:32` | Consistent range check |
| 5 | OPTIMIZATION | Replace `waitBeforeCards` (2 s) with event-driven `waitAppear` on first card region | `Battle.kt:66` | Up to 1.5 s/turn |
| 6 | OPTIMIZATION | Replace `support()` 5 s fixed wait with `exists(BattleScreen, 15s)` | `AutoBattle.kt:417` | Up to 5 s/run |
| 7 | OPTIMIZATION | Replace `openMasterSkillMenu()` 1.5 s with `waitAppear` | `Caster.kt:196` | Up to 1 s/master skill use |
| 8 | OPTIMIZATION | Remove redundant 0.5 s in `SupportSelectionLoop` before first search | `SupportSelectionLoop.kt:23` | 0.5 s/support screen |
| 9 | OPTIMIZATION | Replace `SupportScreen.refresh()` 1 s with `waitAppear` on Yes button | `SupportScreen.kt:46` | Up to 1 s/refresh |
| 10 | OPTIMIZATION | Reduce `skipNp()` 0.6 s → 0.3 s | `AutoBattle.kt:448` | 0.3 s/NP animation |
| 11 | INFO | Add NP gauge reading capability (coordinates, threshold-based % estimation) | New regions in `BattleScreenLocations.kt` | AI picker quality |
| 12 | INFO | ManualRecoveryNeeded Stop behavior: document that Stop requires dialog dismiss | `ScriptMessages.kt` | UX clarity |
