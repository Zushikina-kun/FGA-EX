# Passive auto-learning: per-turn history recording + AI prompt enrichment

This change adds passive learning to every farming run. `Battle.performBattle()` now appends a `TurnRecord` after each set of command cards is tapped, `BattleHistoryManager` persists those records alongside the existing run-level data, and `ConfigLearningService` reads the last 20 runs at script-construction time and formats a compact summary (< 200 tokens) that all three AI components prepend to their prompts. A `BattleConfigScreen` chip shows how many runs have been recorded for the current config.

**Watch for:**
- `aiRunsLearned` is a plain `get()` property on the ViewModel, not a `StateFlow`. Compose reads it once during initial composition; the badge does not update live after a run completes. (**confirmed**)
- `countForConfig` and `readLastForConfig` each re-read the entire JSONL file from disk via SAF on every call; both are called on the main thread from the ViewModel and at DI construction time from `ScriptsModule`. (**confirmed**)
- `skillsUsed` is `listOf("ai_auto")` when `useAiAutoMode` is true, and `emptyList()` for all other modes — no actual skill tokens are recorded regardless of which skills were executed. `completedCleanly` is hardcoded `true` and can never be `false`. (**confirmed**)
- The learning summary is captured once at `@ScriptScope` construction time and is therefore stale for the entire session after the first run completes. (**confirmed**)

**Verdict**: NEEDS_CHANGES

---

## High-level view

`TurnRecord` lives in `scripts/` with no Android imports; the serializable `TurnRecordEntry` mirror lives in `app/`. The try/catch wrapper in `performBattle()` satisfies the hard requirement that history collection never breaks a run.

`ConfigLearningService` is `@Singleton`, so a single instance serves both the script run path (via `@ScriptScope` DI) and the ViewModel. The summary is fetched once at DI graph construction, so a session that runs 10 times in one play-button press sees the same context string all the way through.

The UI badge reads `configLearningService.getRunCount()` through a plain Kotlin property getter with no `StateFlow` or `remember`. Compose captures the value at composition time and never re-reads it. The badge shows the count at screen-open time only.

Both `countForConfig` and `readLastForConfig` parse the entire JSONL file on every call. With a large history file this becomes slow; worse, both are called on whatever thread happens to invoke them — the ViewModel's `aiRunsLearned` getter is called from the Compose composition thread, and the three `provideCard/SkillAdvisor/TurnPlannerHolder` Dagger `@Provides` methods run on the DI initialization thread (typically the main thread for the first access). There is no IO dispatcher wrapping either call site.

The `skillsUsed` field always records either `["ai_auto"]` or `[]`, not the actual skill tokens that were executed. `completedCleanly` is hardcoded `true` at every call site. Both fields are present in the schema but carry no meaningful per-turn signal.

---

<details>
<summary>Issues (6)</summary>

1. **Badge never updates** — `aiRunsLearned` is a plain `get()` property; Compose reads it once at composition time. Convert it to a `StateFlow<Int>` (or at minimum wrap it in a `derivedStateOf` / `produceState`) so the badge refreshes after a run completes.

2. **File I/O on composition/DI thread** — `countForConfig` and `readLastForConfig` parse the whole JSONL file synchronously. `aiRunsLearned` is read in the Compose composition pass; the three `@Provides` methods call `getSummary()` during DI graph construction. Both paths need to be moved to `Dispatchers.IO` (the ViewModel getter should be a `StateFlow` initialized in a coroutine; the `@Provides` methods already execute before the script thread starts but should still not block the main thread).

3. **Learning context is stale after the first run** — `getSummary()` is called once per `@ScriptScope` instance. A `@ScriptScope` component is created fresh per run (per `AutomationScripts.md`), so context refreshes between sessions; but within a multi-run session started from a single play button press, every run after the first uses the context from before run 1 completed. Document this limitation, or move `getSummary()` to a lazy per-turn call with a run-start snapshot.

4. **`skillsUsed` captures mode, not actions** — The field always contains `["ai_auto"]` or `[]`. The only information available to `ConfigLearningService` is whether the AI planner was active, not which skills were actually cast. Either populate the field with the tokens that were executed (they are available through `npUsage` and the AutoSkill command that ran), or remove the field from the schema until it carries real data to avoid misleading consumers.

5. **`completedCleanly` is always `true`** — The field exists on `TurnRecord` and `TurnRecordEntry` but is hardcoded at every call site. It was presumably intended to flag turns where the try/catch caught an error. Remove the field or set it to `false` when recording inside a catch path (which would require a separate record path for failed turns).

6. **`isCleanExit` double-counts `LimitRuns`** — The `cleanRuns` count in `getSummary` matches entries where `exitReason == "LimitRuns(${e.runsCompleted})"` **or** `isCleanExit(e.exitReason)` is true, but `isCleanExit` itself starts with `exitReason.startsWith("LimitRuns")`. An entry with any `LimitRuns(N)` exit will satisfy both conditions, so it is counted once (Kotlin `count` doesn't double-count), but the intent is obscured. Simplify by removing the duplicate prefix check from the top-level condition, since `isCleanExit` already handles it.

</details>

<details>
<summary>Details</summary>

### skillsUsed signal loss

In `Battle.performBattle()`, the `skillsUsed` list is derived from a single `useAiAutoMode` flag check:

```kotlin
val skillsUsed: List<String> = when {
    prefs.useAiAutoMode -> listOf("ai_auto")
    else -> emptyList()
}
```

The actual skills executed — the tokens in the `AutoSkillCommand` that ran — are not captured. For the preset path the list is always empty; for AI Auto Mode it is always `["ai_auto"]`. `ConfigLearningService` does not use `skillsUsed` at all in the current summary computation, so the field is recorded but never read. The field should either carry real data or be removed until it does.

### completedCleanly is effectively a stub

`TurnRecord.completedCleanly` is typed `Boolean` and documented as a learning signal, but every call site passes `true`. The try/catch block that wraps the recording code silently swallows exceptions and does not write a record with `completedCleanly = false` for the failed turn. There is no code path that ever produces `false`.

### Stale context across a multi-run session

`getSummary()` is called in the three `@Provides` methods in `ScriptsModule`. Each call site reads the history file synchronously and builds a string. That string is passed into the AI component constructors and is captured by value for the lifetime of the `@ScriptScope` instance.

If `@ScriptScope` is recreated per run (as described in `docs/agents/automation-scripts.md`), the context refreshes between play-button presses but not between iterations of the multi-run loop within a single session. Run 2's context reflects only what was recorded before run 1 started. With typical farming nodes doing 100+ runs per session, this means the AI sees context from before the session started for essentially the entire session.

### File read on composition thread

`countForConfig` opens an `InputStream` via SAF, reads all lines, and deserializes each one:

```kotlin
lines.count { line ->
    json.decodeFromString<BattleHistoryEntry>(line).configId == configId
}
```

This is called from `aiRunsLearned` in `BattleConfigScreenViewModel`, which is a plain `get()` read during Compose recomposition. With a battle history file that has grown over months of use, this is a synchronous file parse on the UI thread.

### UI badge does not update

`aiRunsLearned` is defined as:

```kotlin
val aiRunsLearned: Int
    get() = configLearningService.getRunCount(battleConfig.id)
```

Compose captures this during the initial composition of `CommandCard`. Because it is not a `State<T>`, `StateFlow`, or `remember`ed derived state, Compose has no mechanism to trigger a recomposition when the count changes. The badge will show 0 (hidden) or the count at screen-open time, and will not reflect runs completed during the current app session until the user navigates away and back.

### isCleanExit redundancy

```kotlin
val cleanRuns = entries.count { e ->
    e.exitReason == "LimitRuns(${e.runsCompleted})" ||  // exact match
        isCleanExit(e.exitReason)                        // includes startsWith("LimitRuns")
}
```

The first condition is a strict subset of `isCleanExit`'s `startsWith("LimitRuns")` check. The result is correct (no double-counting), but the first clause is dead code. Removing it makes the intent clear.

</details>

---

<details>
<summary>File map</summary>

- `scripts/models/TurnRecord.kt` — new pure-JVM data class capturing one battle turn
- `scripts/modules/Battle.kt` — appends `TurnRecord` after `clickCommandCards`; exposes `turnRecords` list; clears it in `resetState`
- `scripts/entrypoints/AutoBattle.kt` — adds `configId` and `turnRecords` to `ExitState`; populates them in `makeExitState`
- `app/util/BattleHistoryManager.kt` — adds `TurnRecordEntry`, `configId` field on `BattleHistoryEntry`, `readLastForConfig`, `countForConfig`; maps `TurnRecord` → `TurnRecordEntry` on record
- `app/learning/ConfigLearningService.kt` — new `@Singleton`; computes success rate, avg duration, per-wave NP rate, anomaly rate; returns a < 200-token summary string
- `app/di/script/ScriptsModule.kt` — injects `ConfigLearningService` into all three AI component providers; calls `getSummary` at construction time
- `app/llm/AiCardPicker.kt` — prepends `learningContext` to user prompt when non-null
- `app/llm/AiSkillAdvisor.kt` — prepends `learningContext` to user prompt when non-null
- `app/llm/AiTurnPlanner.kt` — prepends `learningContext` to user prompt when non-null
- `app/runner/ScriptManager.kt` — passes `configId` and `turnRecords` from `ExitState` to `BattleHistoryManager.record`
- `app/ui/battle_config_item/BattleConfigScreen.kt` — shows `AssistChip` badge when `aiRunsLearned > 0`
- `app/ui/battle_config_item/BattleConfigScreenViewModel.kt` — adds `aiRunsLearned` property; injects `ConfigLearningService`
- `app/res/values/localized.xml` — adds `ai_runs_learned` string resource

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`

</details>
