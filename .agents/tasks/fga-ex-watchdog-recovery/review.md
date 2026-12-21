# Review — stuck-screen watchdog and self-recovery (commit 7bb2417a, diff 02549ee3..HEAD)

Reviewed diff covers exactly the files the brief names: `scripts/.../entrypoints/AutoBattle.kt`, `scripts/.../modules/Battle.kt`, `scripts/.../prefs/IPreferences.kt`, `prefs/.../core/PrefsCore.kt`, `prefs/.../PreferencesImpl.kt`, `app/.../ui/settings/BattleGroup.kt`, plus `app/src/main/res/values/localized.xml`. No unrelated production files changed.

## Requirement 1 — watchdog in AutoBattle.loop()

- The screens map (`AutoBattle.kt:213-234`) is unchanged in content and order; the watchdog wraps the existing branch dispatch. The old `actor?.invoke()` path is preserved exactly: the sequence still evaluates each validator inside `useSameSnapIn` (`AutoBattle.kt:222-227`) and invokes the matched action after the snapshot block (`AutoBattle.kt:230`), so existing branch behavior (first-match-wins, same snapshot for all validators) is intact.
- Counter reset on any branch match: `AutoBattle.kt:232`. Increment only on the no-match path and only when `prefs.enableStuckDetection` (`AutoBattle.kt:237-239`). Recovery fires at `stuckCounter >= prefs.stuckDetectionThreshold` (`AutoBattle.kt:240`). Default threshold is 10 via `PrefsCore.stuckDetectionThreshold = maker.int("stuck_detection_threshold", 10)` (`PrefsCore.kt` diff) — matching "after N iterations (default 10)".
- Recovery order matches the brief exactly (`AutoBattle.kt:259-287`): one `locations.battle.battleSafeMiddleOfScreenClick.click()` (a real location, `BattleScreenLocations.kt:135`, also used by the pre-existing death-animation/between-waves branches), `2.seconds.wait()`, fresh-screen re-check via `anyScreenMatched` (`AutoBattle.kt:293`, which runs only validators inside `useSameSnapIn`), then `locations.battle.attackClick.click()` (real location, `BattleScreenLocations.kt:89`) with a re-check, then `ScriptNotify.ManualRecoveryNeeded("App appears stuck — screen unchanged for $threshold consecutive checks. Please intervene.")`. `ScriptNotify.ManualRecoveryNeeded(val description: String)` exists (`IScriptMessages.kt:22`) and `messages.notify` is the same channel already used by `Battle.kt:287` for the pre-existing manual-recovery notify. Counter resets to 0 after every recovery exit, so the watchdog keeps watching instead of firing every iteration.
- The stuck iteration cadence is the loop's existing `0.5.seconds.wait()`, so 10 unmatched checks means ~5s of no recognized screen before recovery — reasonable and pref-tunable 1..60.
- No behavior added beyond the brief: unchanged branches, unchanged validators, no new exits thrown from the watchdog (it can only tap, wait, and notify).

## Requirement 2 — prefs chain

- `IPreferences.enableStuckDetection` / `stuckDetectionThreshold` added (`IPreferences.kt:64+` in diff). `PreferencesImpl` is the sole production implementer of `IPreferences` (verified by repo-wide search; app code only consumes the interface), so no other implementer was missed. Test fakes use `mockk(relaxed = true)`, which stubs the new properties; relaxed Boolean/Int defaults (`false`/`0`) mean the watchdog stays disabled in existing tests.
- `PrefsCore`: `maker.bool("enable_stuck_detection", true)` and `maker.int("stuck_detection_threshold", 10)` — defaults true/10 as required; `PrefMaker.bool/int` accept default parameters (`PrefMaker.kt:10,12`).
- BattleGroup UI: `SwitchPreference` for the toggle plus a `StepperPreference` (title from `R.string.p_stuck_detection_threshold`, `valueRange = 1..60`) nested via the `below = { AnimatedVisibility(...) }` slot (`BattleGroup.kt:166-187`). The `below` slot pattern matches existing precedent in the same file (`BattleGroup.kt:78`) and `SettingsEntries.item(below = ..., content = ...)` exists (`SettingsGrid.kt:32`). `Pref<Int>.StepperPreference(title, modifier, valueRange)` signature matches (`StepperPreference.kt:9-15`); `Icons.Default.TouchApp` import is already used by several items in this file. Strings exist exactly once in `values/localized.xml` (`localized.xml:769-771`); values-* copies intentionally omitted per repo translation policy.

## Requirement 3 — documented priority vs actual execution order

`Battle.kt:136-154` documents the five-tier order. Verified against the implementation, which is unchanged in this commit:

1. AI Auto Mode replaces the preset entirely: `Battle.kt:183` (`prefs.useAiAutoMode && aiTurnPlannerHolder.planner != null`) executes the planner command; on planner null it falls back to `autoSkill.execute(stage, turn)` after the null-streak notify (`Battle.kt:206-220`), so an LLM outage cannot disable skills — matching the documented "preset takes back over".
2. Preset command string runs when AI Auto Mode is off: the `else` branch runs the support-override command when present, otherwise `autoSkill.execute` (`Battle.kt:221-229`).
3. Spam V2 only when the preset returned `NPUsage.none`: `Battle.kt:301` (`prefs.useSpamV2 && autoSkillResult == NPUsage.none && planner != null`).
4. AI skill fallback only on preset exception: guarded inside the `catch` under `prefs.useAiSkillFallback` (`Battle.kt:243-244`), rethrows the original error when the advisor cannot help (`Battle.kt:283-290`); abort/battle-exit exceptions always propagate on every path.
5. AI card picker runs after skills/NPs are decided: `card.clickCommandCards(cards, npUsage)` at `Battle.kt:357`, after `skillSpam.spamSkills()` and the attack/card-read flow; the picker invocation lives in `Card.pickCards` behind `battleConfig.useAiCardPicker` with a null/error fallback to the existing FaceCardPriority logic (`Card.kt:70-96`).

Documented order and executed order agree, so no behavioral fix was required — consistent with the commit's claim.

## Requirement 4 — AI card picker gating

Verified in the current tree (unchanged by this commit, as the commit message states):

- `ScriptsModuleGating.shouldUseAiCardPicker(hasKey, useAiCardPicker) = hasKey && useAiCardPicker` (`ScriptsModuleGating.kt`) — requires `hasLlmKey` in addition to the pref.
- `ScriptsModule.provideCardPicker` computes `hasKey` from all four llm pref fields and returns the null-returning no-op `ICardPicker` whenever `shouldUseAiCardPicker` is false, i.e. when LLM keys are absent regardless of the pref value (`ScriptsModule.kt:71-110`). The picker call site also catches any exception and falls back to the deterministic priority (`Card.kt:93-95`).

Requirement satisfied; no change was needed.

## Requirement 5 — scripts purity and formatting

The AutoBattle/Battle/IPreferences changes use only `scripts`/`libautomata` APIs (`Location.click`, `Duration.wait`, `useSameSnapIn`, `messages.notify`, `kotlin.time`), no Android imports. Recorded evidence in the commit message: `spotlessApply` exit 0, `:app:compileDebugKotlin` exit 0 (covers app+scripts+prefs Kotlin compile), and `:scripts:test` targeted at `*BattleFallbackTest` and `*ChainPriorityTest` green twice (once after edits, once after the comment-only tweak).

## Verification evidence relied on

Per instruction, the recorded commit-message commands and results above were used; suites were not re-run. A narrow spot-check was performed only on source facts (location/notify/pref/composable signatures and gating code), not on builds or tests.

## Non-blocking notes

- `AutoBattle.kt:105` `lastScreenHash` is assigned (`AutoBattle.kt:233`) but never read; it adds no behavior but is dead state that can be dropped in a later pass.
- The scripts test run covered the battle-priority classes rather than the full `:scripts:test` suite; existing tests consume `IPreferences` through relaxed mocks, so the new properties cannot break them, but full-suite coverage was not recorded.
