# Passive auto-learning fixes: schema cleanup, IO dispatch, and badge reactivity

This commit is a fix pass on the original Option C implementation. It removes two stub fields (`skillsUsed`, `completedCleanly`) from `TurnRecord` and `TurnRecordEntry`, converts the UI badge from a plain getter to a `StateFlow<Int>` loaded on `Dispatchers.IO`, wraps the three `@Provides` calls to `getSummary()` in `runBlocking(Dispatchers.IO)`, removes the redundant `isCleanExit` double-count, and adds a KDoc note to `getSummary()` documenting the stale-context limitation.

**Watch for:**
- `refreshAiRunsLearned()` is defined but never called — the badge still won't update during a live session. (**confirmed**)

**Verdict**: NEEDS_CHANGES

---

## High-level view

The badge fix converts `aiRunsLearned` to a `MutableStateFlow<Int>` populated in an `init { viewModelScope.launch(Dispatchers.IO) }` block, and the Compose call site switches to `collectAsState()`. However, `refreshAiRunsLearned()` — the only way to push a new count into the flow — is never wired to any event. The count is read once when the ViewModel is created and never again. The badge shows the count at screen-open time only.

The stale-context limitation (learning context captured once at `@ScriptScope` construction) is now documented in the KDoc. All iterations within a single multi-run session share the context from before the session started; the documentation makes this explicit without fixing it.

---

<details>
<summary>Issues (1)</summary>

1. **`refreshAiRunsLearned()` is dead code** — The method is defined but no call site exists. The ViewModel has no observer on `CompletedRunsHolder.completedRuns` (the `StateFlow<Int>` that increments after each run) and nothing in the app calls it. The badge loads once at screen-open and stays frozen. Wire `refreshAiRunsLearned()` to `completedRunsHolder.completedRuns` in `init`, or replace the manual refresh pattern with a `flatMapLatest` on that flow.

</details>

<details>
<summary>Details</summary>

### Badge update path remains broken

`refreshAiRunsLearned()` is the only way to push a new count into `_aiRunsLearned`. The fix added the method and changed the Compose call site to `collectAsState()`, which addresses the composition-thread read. But `collectAsState()` on a `StateFlow` that never emits a second value is equivalent to reading the initial value once — the badge is still frozen after the first composition.

The existing infrastructure for this problem is `CompletedRunsHolder`, a `@Singleton` `StateFlow<Int>` that `Battle.performBattle()` updates after every completed run via `prefs.updateCompletedRuns(state.runs)`. `BattleConfigScreenViewModel` could observe it:

```kotlin
init {
    viewModelScope.launch(Dispatchers.IO) {
        completedRunsHolder.completedRuns.collect {
            _aiRunsLearned.value = configLearningService.getRunCount(battleConfig.id)
        }
    }
}
```

This requires injecting `CompletedRunsHolder` into the ViewModel and removing the now-unreachable `refreshAiRunsLearned()` stub, or wiring the stub as the collect body.

</details>

---

<details>
<summary>File map</summary>

- `scripts/models/TurnRecord.kt` — removes `skillsUsed` and `completedCleanly`; adds KDoc explaining the removals
- `scripts/modules/Battle.kt` — removes the `skillsUsed` derivation and `completedCleanly = true` from the `TurnRecord` constructor call
- `app/util/BattleHistoryManager.kt` — removes `skillsUsed` and `completedCleanly` from `TurnRecordEntry` and the mapping block
- `app/learning/ConfigLearningService.kt` — adds stale-context KDoc; removes redundant `LimitRuns` exact-match from `cleanRuns` count
- `app/di/script/ScriptsModule.kt` — wraps three `getSummary()` calls in `runBlocking(Dispatchers.IO)`
- `app/ui/battle_config_item/BattleConfigScreenViewModel.kt` — replaces plain getter with `MutableStateFlow<Int>` + `init` block; adds `refreshAiRunsLearned()`
- `app/ui/battle_config_item/BattleConfigScreen.kt` — switches badge read from plain property to `collectAsState()`

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`

</details>
