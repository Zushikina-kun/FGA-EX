# Spam V2: AI planner fallback for uncovered AutoSkill turns

When a user's AutoSkill command string has no entry for the current turn — a 3-wave script on a 4-wave node, or any extra turn — the battle previously did nothing (NPUsage.none). This change adds an opt-in fallback: if `useSpamV2` is true and an AI planner is provisioned, `planTurn()` runs for those silent turns. The planner reuses the same `IAiTurnPlanner` instance already built for AI Auto Mode, gated by an `OR` on `shouldUseAiTurnPlanner`. The toggle is global (not per-config), hidden behind `AnimatedVisibility` when no LLM key is configured.

**Watch for:** The `AiPlannerUnavailable` notification fires with the same message text as AI Auto Mode — a user debugging Spam V2 failures sees "AI Auto Mode: the AI planner failed…" even when `useAiAutoMode` is false (confirmed). Both null-streak counters (`aiPlannerNullStreak`, `spamV2PlannerNullStreak`) are never reset between runs, so a streak started in run N can suppress the threshold notification in run N+1 (likely — same behavior as the existing AI Auto Mode counter, so this is a pre-existing design choice carried into Spam V2).

**Verdict**: APPROVED

---

## High-level view

The gating change in `ScriptsModuleGating.shouldUseAiTurnPlanner` is the structural linchpin: before this PR, `useSpamV2=true` without `useAiAutoMode=true` would leave `aiTurnPlannerHolder.planner` as null and the entire Spam V2 block would silently do nothing. The second commit fixes exactly this — the planner is now provisioned whenever either flag is on.

The fallback block in `Battle.performBattle()` sits entirely inside the `else` branch (non-AI-Auto-Mode), so the two paths are mutually exclusive at the per-turn level. Spam V2 only activates when `autoSkillResult == NPUsage.none`, meaning any turn the existing command string covers is left untouched.

The `AiPlannerUnavailable` notification reuse means Spam V2 failure notifications carry misleading text. This is a UX issue, not a logic bug, but it may confuse users who have only Spam V2 enabled.

---

<details>
<summary>Issues (2)</summary>

1. **Misleading failure notification** — `ScriptNotify.AiPlannerUnavailable` and its string resource say "AI Auto Mode: the AI planner failed…" even when only Spam V2 is enabled. Add a source field (or a separate `ScriptNotify.SpamV2PlannerUnavailable`) so the message names the right feature.

2. **Null-streak counter not reset between runs** — `spamV2PlannerNullStreak` is a Battle-scoped field reset only on planner success, never in `resetState()`. If the LLM is unreachable during run N, the streak count carries into run N+1 and may suppress the threshold notification. This matches how `aiPlannerNullStreak` works, so it is a pre-existing design choice — but it means consecutive failed runs never re-notify after the first threshold.

</details>

<details>
<summary>Details</summary>

### Misleading failure notification for Spam V2 outages

`Battle.kt` fires `ScriptNotify.AiPlannerUnavailable(spamV2PlannerNullStreak)` after three consecutive null returns from the Spam V2 planner path. The string resource bound to this notification reads: *"AI Auto Mode: the AI planner failed for %d turns in a row, so the configured AutoSkill script is being used instead."* That text is accurate for AI Auto Mode (which does fall back to `autoSkill.execute`) but wrong for Spam V2, which falls back to doing nothing (NPUsage.none). A user running only Spam V2 and no AI Auto Mode will see a notification that names the wrong feature and describes the wrong fallback behavior. `ScriptNotify.AiPlannerUnavailable` has no source discriminator; either add one or introduce `ScriptNotify.SpamV2PlannerUnavailable` with its own string.

### Null-streak counter not reset between runs

`resetState()` resets `skillCooldownTracker` and `_turnRecords` but not `spamV2PlannerNullStreak` (or the pre-existing `aiPlannerNullStreak`). If the LLM is unreachable for threshold-many turns across run N, the counter enters run N+1 at or above the threshold. The notification fires only when the streak *reaches* the threshold (checked with `==`, not `>=`), so it never re-fires in subsequent runs even if the outage persists. Worth noting explicitly as a known limitation of the design.

### Test coverage

Six tests in `BattleFallbackTest` cover the main paths: planner called on NPUsage.none + useSpamV2=true, planner skipped when useSpamV2=false, planner skipped when autoSkill returns a non-none result, null-planner holder fallback, NP usage forwarded from planner result, and AI Auto Mode priority over Spam V2. Not tested: the null-streak threshold notification path (spamV2PlannerNullStreak reaching `AI_PLANNER_NULL_NOTIFY_THRESHOLD`), and the case where `executeCommand` throws a non-fatal exception inside the Spam V2 block.

</details>

---

<details>
<summary>File map</summary>

- `scripts/src/main/java/.../prefs/IPreferences.kt` — adds `useSpamV2: Boolean` to the preferences interface
- `prefs/src/main/java/.../prefs/core/PrefsCore.kt` — adds `maker.bool("use_spam_v2", false)` backing pref
- `prefs/src/main/java/.../prefs/PreferencesImpl.kt` — delegates `useSpamV2` to PrefsCore
- `scripts/src/main/java/.../modules/Battle.kt` — captures `autoSkillResult`, adds Spam V2 fallback block and `spamV2PlannerNullStreak` counter
- `app/src/main/java/.../di/script/ScriptsModuleGating.kt` — extends `shouldUseAiTurnPlanner` to OR-in `useSpamV2`
- `app/src/main/java/.../di/script/ScriptsModule.kt` — passes `prefs.useSpamV2` to the updated gating function
- `app/src/main/java/.../ui/settings/BattleGroup.kt` — adds Spam V2 toggle, hidden unless LLM key is configured
- `app/src/main/res/values/localized.xml` — adds `use_spam_v2` and `use_spam_v2_summary` strings
- `scripts/src/test/java/.../scripts/BattleFallbackTest.kt` — new test class, 6 test cases

Full diff: `git -C c:\xampp\htdocs\FGA-EX\.worktrees\fga-ex-remaining diff master...HEAD -- scripts/ prefs/ app/`

</details>
