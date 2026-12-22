# Silent auto-recovery instead of ManualRecoveryNeeded stop

When the preset AutoSkill command fails mid-run, the app previously consulted the AI skill fallback and, if that also came up empty, either showed the blocking ManualRecoveryNeeded dialog (pref on) or threw and stopped the run (pref off, the default). This change makes the pref-off path continue the turn skill-less: the failure is logged through a new `ScriptLog.AutoRecovered` entry that maps to `Timber.w` in the app layer, skill spam still runs, and face-card selection proceeds with `NPUsage.none`. The stuck-screen watchdog in AutoBattle gets the same treatment: its center-tap and Attack-button taps are unchanged, but a failed recovery attempt now only logs and resets the counters so the loop keeps retrying; the blocking dialog fires only after three consecutive failed recovery attempts. The pref default needed no change — `PrefsCore` defines `manual_recovery_on_script_failure` via `maker.bool(...)` with no default argument, and `PrefMaker.bool` defaults to `false`, so the dialog stays opt-in.

Watch for: a persistently broken skill command now farms skill-less for the whole run with only logcat warnings — there is no streak-based escalation like the one the AI planner paths already have (likely). The stuck watchdog never terminates a truly stuck run; it re-arms and shows the blocking dialog again roughly every three recovery cycles (likely). The three-attempt dialog threshold itself has no test coverage (confirmed).

**Verdict**: APPROVED

## High-level view

The AutoSkill failure path in `Battle.performBattle` keeps its decision ladder — preset command, optional support-override command, AI skill-fallback advisor — and only the terminal step changed. When nothing salvages the turn and `manualRecoveryOnScriptFailure` is off, the exception is swallowed after the abort/battle-exit signals are re-thrown, an `AutoRecovered` log is emitted, and the turn continues to spam, Attack click, and card selection with `NPUsage.none`. Because the silent path yields `NPUsage.none`, a run with Spam V2 enabled hands the failed turn to the AI turn planner — a broken preset can thereby shift the run onto AI planning with no user-visible signal.

The stuck watchdog in AutoBattle now tracks two counters: the pre-existing `stuckCounter` for unmatched loop iterations and a new `stuckRecoveryFailures` for recovery attempts whose center tap and Attack tap both failed to free the screen. Both reset whenever any known screen matches again. The blocking dialog — which parks the script thread in the message box until answered — now appears only on the third consecutive failed attempt instead of the first, and re-arms afterward, so a truly stuck run cycles through dialogs indefinitely rather than ever exiting on its own.

Recovery events reach logcat only, via `Timber.w`, with no toast — fine for transient self-healing, but it is the sole signal when failures persist for a whole run.

<details>
<summary>Issues (3)</summary>

1. **No escalation for repeated AutoSkill failures** — a skill command that fails every turn now logs warnings and farms skill-less indefinitely; add a consecutive-failure streak that toasts (like `AiPlannerUnavailable`) or stops the run after N turns.
2. **Stuck watchdog never terminates a hopeless run** — after the third failed recovery the dialog blocks, then both counters reset and the cycle repeats forever; consider a one-shot notify plus continued silent retry, or a terminal exit reason after several failed cycles.
3. **Stuck-dialog threshold untested** — `attemptStuckRecovery` and the `stuckRecoveryFailures` escalation are private to AutoBattle and have no unit test; extract the counter logic (or seam the notify) so the 1→2→dialog→reset progression is covered.

</details>

<details>
<summary>Details</summary>

### AutoSkill failure now degrades to a skill-less turn

The changed block sits inside the exception handler around preset command execution in `Battle.performBattle`. Abort and battle-exit exceptions still propagate out of every nested catch, including the advisor's defensive wrap, so a stop/pause request cannot be swallowed by the new silent path. With `manualRecoveryOnScriptFailure` true, the notify-and-rethrow sequence is intact: the dialog blocks and the original exception still ends the run. With the pref off, the previously unconditional `throw e` becomes an `AutoRecovered` log plus `NPUsage.none`, and the turn proceeds through skill spam, Attack click, shuffle check, and card selection.

The silent path returns `NPUsage.none`, which is also the trigger for Spam V2 to hand the turn to the AI turn planner. A preset that throws every turn on a Spam V2 run therefore ends up planned by the AI rather than left empty — consistent with the documented priority (AI fills only turns the preset does not cover), but a broken preset can silently shift the whole run onto AI planning without any user-visible signal (likely).

There is also an asymmetry inside this same file: the AI Auto Mode and Spam V2 paths count planner null streaks and fire a toast at three consecutive misses, while the new skill-less continuation has no equivalent streak counter (confirmed — no counter touches the AutoSkill failure branch). A config error such as a mistyped skill code used to stop the run with the exception message in the exit toast; now it logs to logcat only, where the user has already said they are not looking. A streak-based toast mirroring `AiPlannerUnavailable` would close that gap without reintroducing a blocking dialog.

### Stuck watchdog escalation moved from first failure to third

`AutoBattle.attemptStuckRecovery` keeps its two tap-based recovery steps and both post-tap screen re-checks; each success resets both counters. The failure branch now increments `stuckRecoveryFailures` instead of notifying immediately, logs an `AutoRecovered` warning naming the attempt number against the threshold, and resets `stuckCounter` so the loop waits a full threshold of unmatched iterations before the next recovery attempt. Only at the third consecutive failure does `ScriptNotify.ManualRecoveryNeeded` fire, after which the counter resets to re-arm the escalation.

Two behavioral edges follow. First, the dialog still parks the script thread until answered (`ScriptMessages` wraps `messageBox.show` in `runBlocking`), so a run left unattended on a genuinely unrecoverable screen pauses inside the dialog rather than aborting — and once dismissed, the same three-attempt cycle begins again (likely). The run never exits on its own from this state, in contrast to the AutoSkill-failure path that at least ended the run before this change. A bounded number of cycles before a terminal `ExitReason.Unexpected`, or a non-blocking toast after the first dialog, would make an unattended stuck run fail fast instead of looping dialogs. Second, "consecutive" is defined against screen matches anywhere in the loop's detector map, not against battle progress: any known screen appearing between attempts resets the failure count. That suits transient freezes, but a run oscillating between an unhandled stuck screen and a handled one (for example the death-animation tap) never escalates at all (possible — would need a run log to confirm such oscillation occurs in practice).

### Recovery logging and the pref default

`ScriptLog.AutoRecovered(reason)` crosses the module boundary through `messages.log` and lands as `Timber.w` in the app-side dispatch, so recovery events survive release-build log filtering — but there is no toast counterpart, which is what makes the persistent-failure cases above invisible to anyone not reading logcat. On the pref itself, `PrefsCore` declares it with `maker.bool(...)` and `PrefMaker.bool` defaults to `false` (confirmed), so fresh installs get silent recovery. Existing installations that previously enabled the toggle keep their stored true value and therefore keep the dialog-plus-rethrow behavior — worth remembering when reproducing "the dialog still pops up" reports on a long-lived device.

### Test coverage

`BattleFallbackTest` pins the new contract from both directions: null advisor advice with the pref off produces an `AutoRecovered` log, no dialog, and card clicks, while pref on still notifies and rethrows with no card clicks; the suggested-command-fails and disabled-fallback tests were retargeted from rethrow assertions to skill-less-continuation assertions. Not tested: the AutoBattle watchdog. The `stuckRecoveryFailures` progression (log, log, dialog, reset) and the reset-on-screen-match behavior are private to `AutoBattle` with no seam, so the threshold this fix centers on is verified only by reading, not by a failing-capable test (confirmed). Extracting the counter/threshold decision into a small testable unit would catch a regression in the escalation logic without an Android harness.

</details>

<details>
<summary>Files changed</summary>

- `scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/Battle.kt` — AutoSkill failure terminal branch: silent `NPUsage.none` continuation with `AutoRecovered` log when manual recovery is off; dialog plus rethrow kept when on.
- `scripts/src/main/java/io/github/fate_grand_automata/scripts/entrypoints/AutoBattle.kt` — new `stuckRecoveryFailures` counter and threshold constant; failed stuck recovery logs and retries, dialog only after three consecutive failures.
- `scripts/src/main/java/io/github/fate_grand_automata/scripts/IScriptMessages.kt` — new `ScriptLog.AutoRecovered` variant carrying a recovery reason.
- `app/src/main/java/io/github/fate_grand_automata/util/ScriptMessages.kt` — app-side dispatch of `AutoRecovered` to `Timber.w`.
- `scripts/src/test/java/io/github/fate_grand_automata/scripts/modules/BattleFallbackTest.kt` — two rethrow assertions replaced by skill-less-continuation assertions; new null-advice-with-pref-off test.

Full diff: `git diff HEAD~1...HEAD`

</details>
