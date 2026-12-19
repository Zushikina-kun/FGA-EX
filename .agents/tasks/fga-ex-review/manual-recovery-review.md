# Review: ManualRecoveryNeeded feature (ede71daa + 515bbdc6)

## Scope

Two commits reviewed as a unit:
- `ede71daa` feat: F5 manual recovery prompt on script failure
- `515bbdc6` fix: prevent deadlock in ManualRecoveryNeeded thread bridge

Combined diff covers 8 files, 51 net additions.

---

## Checklist findings

### (1) No spin-wait in the thread bridge

**PASS.** The final implementation in `app/util/ScriptMessages.kt` uses:

```kotlin
runBlocking {
    withContext(scope.coroutineContext) {
        messageBox.show(title = ..., message = action.description)
    }
}
```

`messageBox.show()` uses `suspendCancellableCoroutine` internally and only resumes when the user dismisses the dialog. There is no polling loop.

### (2) Channel not leaked if coroutine or dialog fails

**PASS.** The Channel-based approach from the original feature commit was replaced entirely by `withContext`. There is no `Channel` to leak. If `messageBox.show()` throws (e.g., overlay permission denied mid-show), the exception propagates through `runBlocking` normally and the script thread unblocks with that exception. The `suspendCancellableCoroutine` inside `ScriptRunnerMessageBox.show()` is cancellation-safe.

Cancellation path: when `scope.cancel()` fires (service destroyed via `onDestroy()` → `scope.cancel()` in `ScriptRunnerServiceController`), `withContext(scope.coroutineContext)` throws `CancellationException`, unblocking the script thread. This is the same pattern used by `ExitManager.runBlockingOnScope`.

**Minor behavior note (not a blocker):** When Stop is pressed, `ExitManager.exit()` cancels the ExitManager's own scope (separate from ServiceCoroutineScope). The script thread blocked on `runBlocking { withContext(scope.coroutineContext) { ... } }` is NOT unblocked by ExitManager's scope cancel — it remains blocked until the user dismisses the ManualRecovery dialog. After dismissal, the rethrown original exception propagates and the next `ExitManager.checkExitRequested()` call converts it to `ScriptAbortException`, resulting in a clean abort. This is consistent with the feature's intent (require the user to manually dismiss before resuming). Service destruction (scope.cancel) does unblock it immediately.

If `scope.cancel()` fires while the dialog is open, `CancellationException` escapes Battle.kt's `catch (e: Exception)` block (since `notify()` is called inside `catch`, not inside `try`) and propagates to `AutoBattle.script()`'s `catch (e: Exception)` → `ExitReason.Unexpected(e)`. However, `onScriptExit` runs via `scope.launch { ... }` and since scope is already cancelled at service destruction time, the launch is a no-op. No spurious error dialog appears. Acceptable.

### (3) Pref default is false

**PASS.** `PrefsCore.kt`:
```kotlin
val manualRecoveryOnScriptFailure = maker.bool("manual_recovery_on_script_failure")
```
`PrefMaker.bool()` without a default argument defaults to `false` (consistent with all other boolean prefs in `PrefsCore` that use the same pattern, e.g. `storySkip`, `withdrawEnabled`). Existing users are unaffected.

### (4) No Android types in scripts/

**PASS.** `scripts/` changes are limited to:
- `IScriptMessages.kt`: adds `data class ManualRecoveryNeeded(val description: String)` — pure Kotlin, no Android imports
- `IPreferences.kt`: adds `val manualRecoveryOnScriptFailure: Boolean` — pure Kotlin interface property
- `modules/Battle.kt`: uses `ScriptNotify`, `prefs`, `messages` — all scripts-module types, no Android dependencies

---

## Additional verification

**`messages` reference in `Battle.kt`:** `Battle` delegates `IFgoAutomataApi by api`, which provides both `prefs: IPreferences` and `messages: IScriptMessages`. Access is correct.

**`prefs.manualRecoveryOnScriptFailure` wiring:**
- `IPreferences` ← `PreferencesImpl` ← `PrefsCore` chain is complete and consistent.
- `PreferencesImpl` uses `by prefs.manualRecoveryOnScriptFailure` (read-only delegate, `val`). Correct.

**Settings UI:**
- `BattleGroup.kt` adds the `SwitchPreference` using `prefs.manualRecoveryOnScriptFailure` (the `PrefsCore` `Pref<Boolean>`, which provides the `SwitchPreference` extension). Correct.
- Both string resources (`p_manual_recovery_on_script_failure`, `p_manual_recovery_on_script_failure_summary`, `manual_recovery_title`) are present in `localized.xml`.

**Exception scope in `Battle.kt`:**
The `try/catch` wraps only `autoSkill.execute(state.stage, state.turn)`. The catch fires on any exception from that call (including stage-mismatch scenarios that cause IndexOutOfBoundsException, NullPointerException, etc.), calls `notify` if pref is enabled, then rethrows the original exception. The description is a hardcoded string — appropriate since the description comes from the exception's context which is not inspected here.

**Test evidence:** Both commit messages record `:scripts:test PASSED`. `:app:compileDebugKotlin` was skipped (no Android SDK on the build machine) — this is an accepted constraint noted in the codebase.

---

## Verdict

**APPROVED** — no blockers. All four required properties are satisfied. The thread bridge is deadlock-free, channel-leak-free, pref-defaulting correctly, and contains no Android types in `scripts/`.
