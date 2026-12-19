# FGA-EX Audit Report

**Date**: 2025-07-14  
**Commits audited**: `b1c0f93e` through `fee790f7` (10 commits above `origin/master`)  
**Auditor**: Read-only code review against investigation report and agent guides

---

## Summary

The 10 commits implement 8 features (F1–F5, F7–F9, with F6 already done in base). The implementation is largely correct. There are **two BLOCKERs** and **five WARNINGs**, enumerated below.

The most critical issue is **hardcoded API keys shipped as `default` values** in `PrefsCore.kt` — real credentials committed to source code that will be scraped immediately if this repo becomes public. The second BLOCKER is an interface mismatch where `ILlmPreferences.llmBaseUrl` is in the interface and `PreferencesImpl` but the `LlmClient` and `ScriptsModule` no longer consume it at all, while legacy `llmApiKey` was removed but its absence leaves the `llmBaseUrl`+`llmModelName` legacy prefs serving no purpose.

---

## Finding Details

---

### BLOCKER-1: Hardcoded API keys in `PrefsCore.kt`

**File**: `prefs/src/main/java/io/github/fate_grand_automata/prefs/core/PrefsCore.kt`

Three live API keys are set as default values on shared-pref fields:

```kotlin
val llmOpenRouterKey = maker.string(
    "llm_openrouter_key",
    default = "[REDACTED — never commit real keys]",
)
val llmGeminiKey = maker.string("llm_gemini_key",
    default = "[REDACTED — never commit real keys]")
val llmGroqKey = maker.string("llm_groq_key",
    default = "[REDACTED — never commit real keys]")
```

These are not test keys — the formats match real OpenRouter (`sk-or-v1-…`), Gemini AI Studio (`AQ.…`), and Groq (`gsk_…`) credentials. Any provider that sees its key committed to a public repo can and will immediately revoke it. All users who install this build share the same keys; usage quota is exhausted collectively.

**Recommended fix**: Change all three defaults to `""`. Document in the LLM settings screen that the user must supply their own key. The `LlmClient.buildChain()` already skips providers with an empty key, so the empty-default behavior is already supported.

---

### BLOCKER-2: `LlmGroup.kt` does not expose the legacy `llmBaseUrl` / `llmApiKey` / `llmModelName` prefs — they are dead UI

**Files**: `app/.../ui/settings/LlmGroup.kt`, `scripts/.../prefs/ILlmPreferences.kt`, `prefs/.../core/PrefsCore.kt`, `prefs/.../PreferencesImpl.kt`

The `LlmGroup.kt` settings screen exposes the new multi-provider keys (`llmOpenRouterKey`, `llmGeminiKey`, `llmGroqKey`, `llmCustomUrl/Model/Key`). However `ILlmPreferences` still declares two legacy fields (`llmBaseUrl`, `llmModelName`) and `PrefsCore` still stores them. Neither `LlmClient`, `BattleConfigScreenViewModel.generateSkillCommand()`, nor `ScriptsModule.provideCardPicker()` reads `llmBaseUrl` or `llmModelName` anymore. The old `llmApiKey` pref that was added in the step-7 commit is gone entirely (not in `ILlmPreferences`, `PrefsCore`, or `PreferencesImpl`), so any user who set it previously has orphaned data.

This is a correctness gap, not just dead code: a user who sets `llmBaseUrl` in settings expecting it to be used will find it has no effect. Additionally, the `LlmGroup.kt` screen does not render `llmBaseUrl` and `llmModelName` at all, so their settings string keys `p_llm_base_url`, `p_llm_api_key`, `p_llm_model_name` defined in `localized.xml` reference UI that doesn't exist.

**Recommended fix**: Either (a) remove `llmBaseUrl` and `llmModelName` from `ILlmPreferences`, `PrefsCore`, and `PreferencesImpl`, and delete the now-unreachable string keys from `localized.xml`; or (b) wire them back through `LlmClient`'s `customUrl`/`customModel` path with an appropriate migration. Option (b) preserves backward compatibility if any user has existing prefs.

---

### WARNING-1: `skipNp()` with `tapDuringNpAnimation = false` creates a busy-polling loop during NP animations

**File**: `scripts/.../entrypoints/AutoBattle.kt`

The changed `skipNp()`:

```kotlin
private fun skipNp() {
    if (prefs.tapDuringNpAnimation) {
        0.6.seconds.wait()
        locations.battle.battleSafeMiddleOfScreenClick.click(10)
    }
}
```

When the toggle is off, `skipNp()` returns immediately without sleeping. The main loop then hits the `0.5.seconds.wait()` call at the bottom of `loop()`, then re-evaluates `isStartingNp()` again. Since the NP animation is still playing (`npStartedRegion.isWhite()`), `skipNp()` is called again immediately. This creates a busy-polling loop at 2 Hz for the entire NP animation duration (~2–4 seconds), generating unnecessary screenshots and CPU load.

The existing behavior was correct: when the user has BetterFGO but wants FGA to do nothing during the animation, the script should still not spin-wait. The original code tapped 10 times with a 0.6 s initial wait; removing the taps but keeping the wait (or adding a fixed wait when the pref is false) would fix this.

**Recommended fix**: When `tapDuringNpAnimation` is false, replace the no-op body with a wait long enough to let the animation play through, e.g.:

```kotlin
private fun skipNp() {
    if (prefs.tapDuringNpAnimation) {
        0.6.seconds.wait()
        locations.battle.battleSafeMiddleOfScreenClick.click(10)
    } else {
        // Don't tap, but wait for the animation to pass rather than busy-polling.
        3.0.seconds.wait()
    }
}
```

**Default value audit**: The pref default is `true` (confirmed in `PrefsCore.kt`), which preserves existing BetterFGO behavior for all current users. This part is correct.

---

### WARNING-2: `ManualRecoveryNeeded` bridge — `runBlocking { withContext(scope.coroutineContext) }` has a subtle hang path

**File**: `app/.../util/ScriptMessages.kt`

The fix commit (515bbdc6) replaced a `Channel`-based bridge with:

```kotlin
is ScriptNotify.ManualRecoveryNeeded -> {
    runBlocking {
        withContext(scope.coroutineContext) {
            messageBox.show(title = ..., message = action.description)
        }
    }
}
```

This correctly propagates scope cancellation (Stop pressed) as a `CancellationException` into `runBlocking`, unblocking the script thread. However there is an edge case: if `messageBox.show()` suspends (waiting for user to tap OK) and the service is destroyed (not just the coroutine cancelled, but the process itself or the service scope's `SupervisorJob` completing), `withContext` may complete with `CancellationException`, which `runBlocking` will rethrow. The script thread catches it as a generic `Exception` in `Battle.performBattle()`:

```kotlin
} catch (e: Exception) {
    if (prefs.manualRecoveryOnScriptFailure) {
        messages.notify(ScriptNotify.ManualRecoveryNeeded(...))  // ← this call
    }
    throw e
}
```

The `notify()` call is `synchronous` from the script thread's perspective. If `runBlocking` throws `CancellationException`, it propagates out of `notify()`, then out of the catch block (since `CancellationException` is a subclass of `Exception`, it is caught by the catch block, then `throw e` re-throws it). This path eventually surfaces as `ExitReason.Unexpected(CancellationException)` in `AutoBattle.script()`. That is not dangerous (the script will exit cleanly), but it is the wrong exit reason. Additionally, `ExitManager.runBlockingOnScope` is the established pattern for this kind of blocking — using it instead would make the bridge consistent.

There is no actual deadlock in the current code; the fix commit did resolve the original deadlock. This is a code quality concern.

---

### WARNING-3: `AiCardPicker` JSON parsing is fragile for LLM responses that include prose

**File**: `app/.../llm/AiCardPicker.kt`

The index extraction uses:

```kotlin
val jsonContent = trimmed.substringAfter('[').substringBefore(']')
val indices = jsonContent.split(',').map { it.trim().toInt() }
```

This correctly strips markdown fences and extracts content between `[` and `]`. However if the LLM returns a response like `"The best cards are [0, 2, 4] because..."` (trailing prose after the closing bracket), `substringBefore(']')` takes the content up to the first `]`, which is `"0, 2, 4"`. That parses correctly. But if the LLM returns `"I'll choose cards 0, 1, 2"` (no brackets), `substringAfter('[')` returns the full string (no `[` found), and `substringBefore(']')` likewise returns the full string. The subsequent `split(',').map { it.trim().toInt() }` will throw a `NumberFormatException` because `"I'll choose cards 0"` is not a valid integer.

The outer `catch (e: Exception)` catches this and returns `null`, so it cannot throw. The fallback to FaceCardPriority is correctly invoked. This is not a crash risk but it wastes an LLM call and the system prompt should be more explicit.

**Note on index range**: The check `indices.all { it in 0..4 }` is correct because `CardParser.parse()` always iterates `CommandCard.Face.list` (a fixed 5-element list), so `cards.size` is always 5 and indices 0–4 are always valid. Card.kt's additional guard `aiPick.all { it in cards.indices }` provides a redundant but safe second layer.

---

### WARNING-4: `SupportSelectionTest` mock of `ISupportPreferences` does not stub `mlbFallback` — existing tests likely fail to compile

**File**: `scripts/src/test/java/io/github/fate_grand_automata/scripts/SupportSelectionTest.kt`

The commit that added `mlbFallback: Boolean` to `ISupportPreferences` (cf0fd597) did not update `SupportSelectionTest.kt`. That test uses `mockk<ISupportPreferences>()` with explicit `every { supportPrefs.alsoCheckAll } returns ...` stubs, but does not stub `mlbFallback`. Any code path that reaches `supportPrefs.mlbFallback` without a stub configured will throw `io.mockk.MockKException: no answer found for ...`. 

In the current test code, `SupportSelectionTest` does not exercise `Support.selectSupport()` directly (it tests `SupportSelectionLoop` via `FakeSupportSelectionProvider`), so `mlbFallback` is never called through the test path. The existing tests likely still pass. However, the unstubbed mock is a latent failure: any future test that creates an `ISupportPreferences` mock must remember to stub this new field, and the tests give no coverage of the fallback behavior itself.

No test was added for the MLB fallback retry logic in `Support.kt` or the `mlbActive` toggle in `CESelection.kt`.

---

### WARNING-5: Hardcoded BetterFGO detection in `BattleGroup.kt` uses fragile string contains

**File**: `app/.../ui/settings/BattleGroup.kt`

```kotlin
val isBetterFgo = gameServerRaw == PrefsCore.GAME_SERVER_AUTO_DETECT ||
    gameServerRaw.contains("BFGO")
```

The serialized form of `GameServer.En.BetterFGO` is `"En BFGO"` and `GameServer.Jp.BetterFGO` is `"Jp BFGO"` (from `GameServerEnum.kt`'s `serialize()` which appends `" BFGO"`). The `contains("BFGO")` check correctly matches both. Auto-detect (`"auto_detect"`) is included because BetterFGO auto-detected users need the toggle too. This logic is correct for the two existing BetterFGO servers (EN, JP).

The issue is that `"BFGO"` is a string literal repeated outside the `GameServer` class, creating a maintenance hazard. If a future KR or CN BetterFGO server were added with a different suffix, this check would silently fail to show the pref. The robust approach is to deserialize `gameServerRaw` to a `GameServer` and check `.betterFgo`, or at minimum define the suffix as a constant reference.

**Severity**: WARNING (not BLOCKER) because there are currently only two BetterFGO servers and the string matches them both correctly.

---

## Checklist Answers

1. **Correctness**: The MLB fallback logic in `Support.kt` and `PreferredSupportSelection.kt` is correct. The `try/finally` block in `Support.selectSupport()` correctly resets `mlbFallbackMode = false` in all paths including exceptions. `CESelection.check()` correctly gates the MLB filter on `!supportPrefs.mlb || !mlbActive`.

2. **Prefs chain completeness**:
   - `tapDuringNpAnimation`: ✅ in `IPreferences`, `PrefsCore`, `PreferencesImpl`, `BattleGroup` UI.
   - `manualRecoveryOnScriptFailure`: ✅ complete.
   - `mlbFallback`: ✅ in `ISupportPreferences`, `SupportPrefsCore`, `SupportPreferences`, `PreferredSupportScreen` UI.
   - `useAiCardPicker`: ✅ in `IBattleConfig`, `BattleConfigCore`, `BattleConfig`, `BattleConfigScreen` UI.
   - LLM keys: ✅ in `ILlmPreferences`, `PrefsCore`, `PreferencesImpl`, `LlmGroup` UI. ⚠ Dead legacy fields (`llmBaseUrl`, `llmModelName`) remain (see BLOCKER-2).

3. **Hilt wiring**: `ICardPicker` is provided in `ScriptsModule.provideCardPicker()` with `@ScriptScope`, matching the scope of all other per-run bindings. The scope is correct. The no-op fallback lambda is properly returned when LLM is not configured. The `ICardPicker` interface is in `scripts/` (pure JVM). `AiCardPicker` and `LlmClient` are in `app/llm/` (Android layer). Module placement is correct.

4. **scripts/ purity**: `ICardPicker.kt` and `ILlmPreferences.kt` are in `scripts/` with no Android, OkHttp, or non-JVM imports. `LlmClient.kt` and `AiCardPicker.kt` are correctly in `app/llm/`. ✅

5. **LlmClient robustness**: The current `LlmClient.kt` (after the multi-provider update) handles HTTP 4xx/5xx with `response.use { }` via OkHttp's `use {}` extension, which closes the response body in all code paths including exceptions. `parseContent()` handles empty body, empty content, and JSON parse errors (each throws a non-fatal `LlmException` triggering the next provider). The `callTimeout(30s)` / `readTimeout(60s)` covers timeout. Response body is closed via `response.use { resp -> ... }`. ✅

6. **AiCardPicker safety**: Every code path returns `null` or a valid list. The outer `try/catch (e: Exception)` wraps the entire logic. The validation `indices.size == 3 && indices.all { it in 0..4 }` gates the return. `NumberFormatException`, `IndexOutOfBoundsException`, and `LlmException` all fall into the catch and return `null`. Cannot throw. ✅ (See WARNING-3 for a prose-response edge case that is handled but sub-optimal.)

7. **AutoSkillPromptBuilder grammar completeness**: The token grammar covers `a-i`, `j/k/l`, `o`, `4/5/6`, `t1/t2/t3`, `x+start+sub`, `n+digit`, `0`, `(targets)`, `,`, `,#,`. The three examples are syntactically valid per `WaveTurn.Wave.code = ",#,"` and `WaveTurn.Turn.code = ","`. Missing from the prompt: `[Ch2A]`-style special targets and the `n` face-cards-before-NP token is mentioned in the grammar but not shown in any example. The special targets (`[...]` bracket syntax) are uncommon; their omission from examples is acceptable. The `n` token's absence from examples is a minor gap; an LLM that generates `n2456` for "2 face cards before NP" won't do so unless prompted with an example.

8. **ManualRecoveryNeeded bridge**: See WARNING-2. No deadlock in the current code. Edge case with `CancellationException` propagation exists but results in a clean (if misclassified) exit, not a hang.

9. **MLB fallback try/finally**: `Support.selectSupport()` wraps the fallback retry in `try { ... } finally { preferredSupportSelection.mlbFallbackMode = false }`. This correctly resets the flag on exception. `CESelection.mlbActive = !mlbFallbackMode` is set inside `isMatch()` which is called per-entry, ensuring it is correct for each evaluation even if the outer flag changes mid-loop. ✅

10. **NP tap toggle default**: Default is `true` in `PrefsCore.kt` (`maker.bool("tap_during_np_animation", true)`). This preserves existing behavior for all current BetterFGO users. ✅ See WARNING-1 for the busy-poll issue when the toggle is turned off.

11. **Play button warning heuristic**: `location.x > screenWidth / 2` triggers when the button is in the right half. The check uses `display.metrics.widthPixels` which is the actual display width regardless of density or tablet aspect ratio. On landscape tablets the right half of the screen may still be a valid non-attack zone (the attack button is in the lower-right, not the entire right half). This can produce false positives on wide tablets. The warning is dismissible (the UI shows an `onDismissWarning` callback), so a false positive is not harmful — the user taps dismiss and continues. Acceptable, with the caveat documented in WARNING-5.

12. **String resources**: All new string keys referenced in code are present in `localized.xml`. The legacy `p_llm_base_url`, `p_llm_api_key`, `p_llm_model_name` keys are defined but their strings still appear (now labeled "Legacy") in the XML, which is accurate since the UI renders them. The LlmGroup no longer renders them but they remain harmless dead XML. ✅

13. **Unit tests**: No new tests were added in any of the 10 commits. The existing test suite (241 tests confirmed passing per commit messages) was not broken. The following new code paths in `scripts/` have no test coverage:
    - `Support.selectSupport()` MLB fallback retry path
    - `CESelection.check()` with `mlbActive = false`
    - `Card.pickCards()` with a mock `ICardPicker` returning valid, partial, or null results
    
    These are all testable because they are in pure-JVM `scripts/`. Not blocking but a gap.

14. **Missing features**: All 8 features from the investigation report (F1–F5, F7–F9) are implemented. F6 (servant priority per-wave) was correctly identified as already complete in the base and skipped. No features are partially implemented. The KR support_region_tool.png is replaced with the JP copy (88×42) as an acknowledged placeholder — `docs/agents/servers-and-assets.md` was updated to document this. The LlmGroup UI is registered in `SettingsTab.Llm` and is reachable from the main settings navigation via the tab bar. ✅

15. **Card.kt constructor and existing tests**: `Card.kt` now has `ICardPicker` as the last constructor parameter. The class is `@ScriptScope` and `@Inject`-annotated; Hilt generates its factory. `Card` is not directly instantiated in any test; existing tests that use `CardParser`, `FaceCardPriority`, and `AttackPriorityHandler` do not construct `Card`. The added constructor parameter does not break existing tests because tests access the pipeline at a lower level. ✅

---

## Prioritized List of Blockers and Warnings

### BLOCKERs (fix before merge/publish)

| # | Finding | File | Description |
|---|---------|------|-------------|
| B1 | **Hardcoded API keys** | `prefs/core/PrefsCore.kt` | Real OpenRouter, Gemini, and Groq credentials shipped as `default` pref values. Keys will be scraped and revoked. Change all three defaults to `""`. |
| B2 | **Dead legacy LLM prefs** | `ILlmPreferences.kt`, `PrefsCore.kt`, `PreferencesImpl.kt` | `llmBaseUrl` and `llmModelName` are in the interface and stored in prefs but never consumed by `LlmClient` or any call site. Users who set them get no effect. Remove from interface and prefs or rewire to the custom-endpoint path. |

### WARNINGs (fix before next release)

| # | Finding | File | Description |
|---|---------|------|-------------|
| W1 | **skipNp() busy-poll** | `AutoBattle.kt` | With `tapDuringNpAnimation = false`, the main loop polls at 2 Hz for the entire NP animation duration. Add a wait (~3 s) in the else branch. |
| W2 | **ManualRecovery CancellationException** | `ScriptMessages.kt` | If the service scope is cancelled while the dialog is showing, `CancellationException` propagates through `Battle.performBattle()`'s catch block and surfaces as `ExitReason.Unexpected` instead of `ExitReason.Abort`. Low real-world impact (script exits cleanly) but wrong exit classification. |
| W3 | **AiCardPicker fragile JSON parse** | `AiCardPicker.kt` | LLM responses with no brackets cause `substringAfter('[')` to return the full string, eventually reaching `NumberFormatException` caught by the outer try/catch. Already safe (returns null), but wastes the LLM call and silently degrades. Add a check for `'['` presence before parsing. |
| W4 | **SupportSelectionTest missing mlbFallback stub** | `SupportSelectionTest.kt` | MockK will throw on any test that calls `supportPrefs.mlbFallback` without an explicit stub. Current test paths don't trigger it, but no test covers the new MLB fallback logic at all. |
| W5 | **BetterFGO detection string literal** | `BattleGroup.kt` | `gameServerRaw.contains("BFGO")` duplicates the private `BETTER_FGO_SUFFIX` constant from `GameServerEnum.kt`. Correct today but a maintenance hazard. |
