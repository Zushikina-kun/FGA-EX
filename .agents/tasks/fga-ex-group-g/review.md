# Review — Group G (G1 card-read skip + G2 start-at-wave/turn)

Commit: `22f923f4`  
Base: `83ebebe3`

## Verification evidence

The commit message records:
```
./gradlew spotlessApply && ./gradlew :scripts:test
Result: BUILD SUCCESSFUL, 309 tests passed (all new + pre-existing), 0 failures.
App Kotlin compilation (:app:compileDebugKotlin) also BUILD SUCCESSFUL.
```

Both required verification steps are present.

---

## G1 — Skip card reads when 3 NPs fill the turn

### Implementation

`Card.allSlotsCoveredByNps(npUsage)` returns `true` when
`npUsage.cardsBeforeNP == 0 && (npUsage.nps + spamNps).size >= 3`.
This matches the task spec exactly.

`Battle.performBattle()` calls `allSlotsCoveredByNps` before the attack click. When true it calls `clickAttackWithoutRead()` (tap Attack + wait, no `readCommandCards()`) and passes `emptyList()` to `clickCommandCards`. `clickCommandCards` has its own identical early-exit guard that taps up to 3 NPs and returns without calling `pickCards()` or `CardParser.parse()`. The double-check is correct: the outer guard prevents the card-screen read; the inner guard handles the case where the outer path is bypassed or `clickCommandCards` is called directly.

The `clickAttackWithoutRead()` helper replicates the Attack-click + `waitVanish` + `waitBeforeCards` sequence of `clickAttack()` without the `readCommandCards()` tail — correct.

### Tests

`ThreeNpSkipTest`: 5 cases. Covers `allSlotsCoveredByNps` true/false paths and verifies `parser.parse()` is not called with 3 scripted NPs. `BattleFallbackTest` updated to stub the new method so pre-existing tests still compile and pass.

No issues found.

---

## G2 — Start-at-wave/turn per battle config

### Prefs wiring

`IBattleConfig`: `startWave: Int`, `startTurn: Int` added.  
`BattleConfigCore`: `maker.int("start_wave", 0)` and `maker.int("start_turn", 0)` — 0-based, default 0.  
`BattleConfig`: both delegated via `by prefs.*`. All three layers consistent.

### Logic correctness

`applyStartOffset(startWave, startTurn)` in `BattleState`:

- Guarded by `startOffsetApplied` flag — fires once per `BattleState` instance. `BattleState` is `@ScriptScope`, so it is recreated per session; subsequent runs in the same session see unmodified state without offset.
- Stage pre-seeding: calls `runState.nextStage()` `startWave` times. Each call increments `stage` by 1 and resets `turn` to -1. `StageTracker.checkCurrentStage()` calls `state.nextStage()` only when the stage actually changes (`didStageChange()` returns true), so on the first real turn the stage advances once more from the pre-seeded value. The final stage index therefore equals `startWave`. Correct.
- Turn pre-seeding: `nextStage()` resets `turn` to -1, so turn cannot be seeded before stage advances. The pending seed is stored and drained in the first `nextTurnWithOffset()` call (which follows `checkCurrentStage()` in `onTurnStarted()`). After draining, `pendingTurnSeed` is reset to 0 and subsequent turns increment normally. Correct.

`Battle.init`: calls `applyStartOffset` guarded by `state.runs == 0`. At init time `resetState()` has already been called, but because `state.stage` is -1 at that point `resetState` does not call `nextRun()`, so `runs` stays 0 and the guard holds. Correct.

`onTurnStarted()`: uses `state.nextTurnWithOffset()` instead of `state.nextTurn()`. This is the only call site that needs the offset drain.

### UI

`StartWaveTurnGroup` composable displays wave (0–2 stored, "W1"–"W3" displayed) and turn (0–8 stored, "T1"–"T9" displayed) using `StepperPreference`. Added to both the vertical column and the lazy-column layout in `BattleConfigScreen`. String resources added to `localized.xml`.

### Tests

`StartOffsetTest`: 6 cases covering no-op, wave-only, turn-only, combined, idempotency, and seed-consumed-once. All assertions match the documented state transitions.

No issues found.

---

## Verdict

**APPROVED** — no blockers. Both G1 and G2 are correctly implemented, wire all required layers, and are covered by passing unit tests with recorded build evidence.
