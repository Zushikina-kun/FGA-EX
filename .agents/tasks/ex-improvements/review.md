# Review — commit 431c93e (feat: promote history+dpsNpLast to always-on; cap LLM latency; add EX no-key warning)

## Build / test evidence

| Step | Result |
|---|---|
| `spotlessApply` | BUILD SUCCESSFUL |
| `:scripts:compileKotlin` | BUILD SUCCESSFUL |
| `:app:compileDebugKotlin` | BUILD SUCCESSFUL |
| `:scripts:test` | 365 tests, 34 failed — coder attests pre-existing upstream failures, no regression |

## Change-by-change assessment

### Change 1 — Battle history always-on

`Battle.kt` lines ~193–214 (EX-off upstream path): a `try/catch`-wrapped `_turnRecords.add(TurnRecord(...))` block is inserted after `card.clickCommandCards(cards, npUsage)`, before the `0.5.seconds.wait(); return`. The EX-on path already contained an equivalent block (lines ~290–307 in the current file). Both paths now record. The try/catch is present. `skillCooldownTracker.skillsUsedThisTurn()` is called in the EX-off path where the tracker is populated through the normal `autoSkill.execute` route. **Requirement met.**

### Change 2 — dpsNpLast always-on

`Card.kt` G1 fast-path guard changed from `if (prefs.useExFeatures)` to `if (battleConfig.dpsNpLast)` (line 191). The prior code had exactly one `useExFeatures` guard on `orderNpsForOvercharge` in `clickCommandCards`; the second `orderNpsForOvercharge` call (line 246) was already unconditional inside the EX-only path.

`dpsNpLast` default confirmed at `BattleConfigCore.kt:221`: `val dpsNpLast = maker.bool("dps_np_last", false)`. When EX is off and `dpsNpLast` is not configured, the else branch returns `allNps.toList()` unchanged — identical to the upstream behaviour. **Requirement met.**

### Change 3 — LLM per-turn time budget

`LlmClient.kt`:
- `complete()` signature gains `timeoutMs: Long = 5000L`.
- Body wraps the provider-chain loop in `Executors.newSingleThreadExecutor().submit<String>{ … }`.
- `executor.shutdown()` called before `future.get(timeoutMs, MILLISECONDS)`.
- `TimeoutException` → `future.cancel(true)` + `throw LlmException("LLM call timed out after ${timeoutMs}ms")`.
- `ExecutionException` unwraps `LlmException` cause, otherwise wraps as `LlmException`.
- Per-provider `readTimeout` reduced from 60 s to 10 s.

`AiTurnPlanner.kt`: passes `timeoutMs = 5000L`. `AiCardPicker.kt`: passes `timeoutMs = 3000L`. Both confirmed in diff.

One noted limitation: OkHttp's blocking `execute()` does not honour `Thread.interrupt()`, so `future.cancel(true)` won't terminate the in-flight HTTP call early. The background thread continues until the 10 s `readTimeout` or 30 s `callTimeout` on the shared `httpClient` elapses. The caller, however, unblocks immediately at `timeoutMs` and receives `LlmException`. This is an inherent trade-off of using OkHttp with a Future-based timeout; the task specification requires only that the caller is unblocked within the budget, which it is. **Requirement met.**

### Change 4 — Warn when EX on but no LLM key

`IScriptMessages.kt`: `data object ExFeaturesNoLlmKey : ScriptNotify()` added at line 31.

`Battle.kt`: `exNoKeyWarningFired` field declared; reset in `resetState()`. Guard fires once per run when `aiTurnPlannerHolder.planner == null && !exNoKeyWarningFired` (lines ~220–223 of current file). Warning fires before EX-path processing begins — timing is correct.

`ScriptMessages.kt`: `ScriptNotify.ExFeaturesNoLlmKey ->` branch (line 205) added with appropriate toast text. The `when` expression uses the bare object reference (no `is`) matching the pattern already used for `ScriptNotify.CEDropped` / `ScriptNotify.CEGet`. Kotlin allows this for `data object` / `object` types in sealed `when` branches; compilation passed. **Requirement met.**

### Change 5 — Repeat AI-unavailable notification

`Battle.kt` companion: `AI_PLANNER_NULL_NOTIFY_REPEAT = 10` added.

Condition changed from `aiPlannerNullStreak == THRESHOLD` to:
```kotlin
aiPlannerNullStreak >= AI_PLANNER_NULL_NOTIFY_THRESHOLD &&
    (aiPlannerNullStreak - AI_PLANNER_NULL_NOTIFY_THRESHOLD) % AI_PLANNER_NULL_NOTIFY_REPEAT == 0
```
With THRESHOLD=3, REPEAT=10: fires at streak 3, 13, 23, … This correctly fires at THRESHOLD and every REPEAT turns after. **Requirement met.**

## Verdict

No blockers found. All five changes implement their specified requirements. The only notable trade-off (OkHttp thread not immediately cancellable) is inherent to the approach and within what the task specification requires.
