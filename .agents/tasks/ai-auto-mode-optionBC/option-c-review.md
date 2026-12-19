# Passive auto-learning fix pass: badge reactivity wired to CompletedRunsHolder

This commit resolves the last blocking concern from the previous Option C review: the `refreshAiRunsLearned()` dead-code stub is eliminated and replaced with a `completedRunsHolder.completedRuns.collect` loop in the ViewModel `init` block. The badge now re-queries `ConfigLearningService.getRunCount` after every run because `CompletedRunsHolder` emits on each call to `updateCompletedRuns`, which `Battle.resetState()` calls on the main run-completion path. The other five issues from the prior review (stub schema fields, IO dispatch, stale-context documentation, `isCleanExit` redundancy) were addressed in the parent commit; this commit confirms they are still in place.

**Watch for:** `completedRuns` emits the *run count*, not a run-complete signal — the ViewModel reloads on every increment, which is the right trigger. No residual blocking concerns identified. (**confirmed**)

**Verdict**: APPROVED

## High-level view

The badge fix collects `completedRunsHolder.completedRuns` in a `Dispatchers.IO` coroutine and updates `_aiRunsLearned` on each emission; the Compose call site uses `collectAsState()`. `CompletedRunsHolder` emits in `Battle.resetState()` at the start of each new run, so the badge updates one run behind the history file — cosmetic only, since `ConfigLearningService.getSummary` reads the file independently at `@ScriptScope` construction time.

The five previously blocked issues — stub `skillsUsed`/`completedCleanly` fields, synchronous SAF I/O on the UI thread, `isCleanExit` double-counting, and the missing stale-context documentation — are confirmed resolved in this codebase state.

---

<details>
<summary>Issues (0)</summary>

No blocking concerns remain.

</details>

<details>
<summary>Details</summary>

### One-run badge lag

`updateCompletedRuns` fires in `resetState()` at the *start* of the next run, before `ScriptManager` writes the history file for the just-completed run. The badge therefore shows `n-1` runs until the next run begins. This is cosmetic: `ConfigLearningService.getSummary` reads the file independently at `@ScriptScope` construction time, so the AI context is always current regardless of what the badge displays.

</details>

---

<details>
<summary>File map</summary>

- `app/ui/battle_config_item/BattleConfigScreenViewModel.kt` — injects `CompletedRunsHolder`; replaces `refreshAiRunsLearned()` stub with a `collect` loop in `init`; removes the now-unreachable manual refresh method
- `.agents/tasks/ai-auto-mode-optionBC/option-c-review.md` — prior review document (updated to reflect fix-pass state)
- `.agents/tasks/ai-auto-mode-optionBC/option-c-review.json` — prior verdict file (updated)

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`

</details>
