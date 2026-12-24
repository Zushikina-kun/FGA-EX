# EX Stability Audit Report
**HEAD:** v3094-ex.7.1  
**Date:** Investigation complete (read-only, no code changed)

---

## Summary

**Question 1 — Safe always-on promotions:**  
Two candidates are genuinely safe to promote: `state.nextTurnWithOffset()` and `configTags`. Three others (`skillCooldownTracker.nextTurn/recordSkillUsed`, `_turnRecords`/`BattleHistoryManager`, `dpsNpLast`) require the guard they already have or a narrow per-feature guard that is not `useExFeatures`. Quest confirmation, the stuck watchdog, `startWave/startTurn` offset, and `ScriptLog.TurnComplete` are already always-on. `dpsNpLast` can be promoted with its own `battleConfig.dpsNpLast` guard applied unconditionally.

**Question 2 — EX Features ON stability:**  
EX-on is not yet reliable for farming. The LLM call is **synchronous and blocking** on the script thread with a 60-second read timeout per provider, up to 11 providers in the chain. `CalibrationService.estimateNpGaugePercent()` is a **stub that always returns null**, so NP gauge readings passed to the LLM are always null/unknown. `LaplaceService.fetchTeamComp/fetchQuestInfo` are both TODO stubs, unused. The fallback when the AI returns null is silent skill-less play for 3 consecutive turns before the user is notified. There is no UI warning that EX is on with no LLM key. The card-index contract in `AiCardPicker` is correct. The cooldown tracker is monotonically correct when EX is on.

---

## Question 1: Safe Always-On Promotions

### Candidate 1 — `skillCooldownTracker.nextTurn()` and `recordSkillUsed()`

**Currently gated:** `Battle.kt` lines 325 and 336 — both calls are inside `if (prefs.useExFeatures)`.

**Analysis:**
- `nextTurn()` increments a monotonic counter (`turnCounter`) in `SkillCooldownTracker`. `recordSkillUsed()` writes to `lastUsedTurn`. Neither call touches any value read by `autoSkill.execute`, `pickCards`, or `clickCommandCards` in the EX-off code paths — those paths never read from `skillCooldownTracker` at all.
- If promoted to always-on, the tracker stays current in EX-off mode. Nothing in the EX-off battle path reads from it, so no value that influences gameplay changes.
- However, there is no *benefit* to always-on `nextTurn()` in EX-off mode either, because `availableTokens()` and `isAvailable()` are only consumed by the AI planner path. The tracker would silently accumulate state that is never used when EX is off.
- **`shuffleCards()` in `Battle.kt` line 325:** calls `skillCooldownTracker.recordSkillUsed(Skill.Master.C.autoSkillCode)` only when `useExFeatures` is true, since master skill C is what shuffle uses. This is purely for AI-planner accuracy in EX-on and is correctly gated.

**Verdict:** Safe to promote as always-on, but there is **no benefit** to doing so in EX-off mode. The tracker data is consumed only by EX-on paths. Keeping the gate avoids accumulating stale state in a mode that never reads it. **Do not promote.**

### Candidate 2 — Battle history collection (`_turnRecords`, `TurnRecord`, `BattleHistoryManager`)

**Currently gated:** The `_turnRecords.add(...)` block at `Battle.kt` line ~248 is inside the EX-on path only. `BattleHistoryManager.record()` in `ScriptManager.kt` line 264 always passes `turnRecords = e.state.turnRecords` unconditionally — it passes whatever `battle.turnRecords` contains, which is an empty list in EX-off mode.

**Analysis:**
- `_turnRecords.add(...)` is wrapped in its own `try/catch` with the comment "History collection must never stop a run." — the exception is swallowed. It appends to an in-memory list; no I/O, no blocking, negligible CPU.
- Nothing in the EX-off battle path reads from `_turnRecords`.
- If promoted to always-on, runs with EX off would also emit turn records to the history JSONL file, providing useful data for diagnostics and future learning features.
- The `skillsUsed` field in `TurnRecord` calls `skillCooldownTracker.skillsUsedThisTurn()`, which would return an empty list in EX-off mode because `recordSkillUsed` is never called there. That is harmless — the field would simply be an empty list.

**Verdict:** **Safe to promote to always-on.** No path reads from it, it cannot throw (swallowed), and it has no latency impact. The only change is that EX-off runs also produce turn records, which is additive and useful. `skillsUsed` will be empty in EX-off records, which is accurate.

### Candidate 3 — `ScriptLog.TurnComplete` in EX-off `clickCommandCards`

**Status: Already always-on.** Confirmed at `Card.kt` lines ~215 (EX-off return branch) and ~283 (EX-on branch) — both paths emit `ScriptLog.TurnComplete`. **No change needed.**

### Candidate 4 — Stuck-screen watchdog and silent auto-recovery

**Status: Already always-on.** `AutoBattle.kt` line 247: `else if (prefs.enableStuckDetection)` — gated only on the user's `enableStuckDetection` preference, not on `useExFeatures`. Quest confirmation auto-dismiss is in the same `screens` map (line 208) and is always evaluated. **No change needed.**

### Candidate 5 — Quest confirmation dialog auto-accept

**Status: Already always-on.** `AutoBattle.kt` line 208 includes `isInQuestConfirmationScreen()` → `dismissQuestConfirmation()` in the main loop's screen map, which is built unconditionally before the while(true) loop. **No change needed.**

### Candidate 6 — `state.nextTurnWithOffset()`

**Status: Already always-on.** `Battle.kt` `onTurnStarted()` always calls `state.nextTurnWithOffset()` — no `useExFeatures` gate. `BattleState.nextTurnWithOffset()` delegates to `runState.nextTurn()` and applies a `pendingTurnSeed` offset exactly once. When `startWave=0` and `startTurn=0` (the defaults), `pendingTurnSeed` is 0 and the call is identical to plain `nextTurn()`. **No change needed.**

### Candidate 7 — Config tags

**Status: Already always-on.** `configTags` is defined in `IBattleConfig`/`BattleConfigCore` with no `useExFeatures` gate. It is used by `BattleConfigListViewModel.matchesTag()` and `configTagsMatch()` for config filtering in the UI, which is entirely independent of battle execution. **No change needed.**

### Candidate 8 — `dpsNpLast` / `orderNpsForOvercharge`

**Currently gated:** `Card.kt` lines 192 and 245–248 — `orderNpsForOvercharge()` is only called in EX-on paths. The EX-off `clickCommandCards` path uses `allNps.toList()` directly (no reordering).

**Analysis:**
- `orderNpsForOvercharge()` is a pure function: given the same inputs it produces the same output with no side effects.
- The function's first line: `if (!dpsNpLast || allNps.size < 2) return allNps.toList()` — when `dpsNpLast=false` (the default), this is a no-op that returns the original list unchanged.
- The only risk is when `dpsNpLast=true` and the user is in EX-off mode. In that case, calling `orderNpsForOvercharge()` would reorder NPs in the EX-off path, which is a **behavioral change** relative to stock FGA (stock FGA fires NPs in natural order). This would not break a farming run but it changes which NP fires last (overcharge behavior), which the user may not expect when EX is off.
- There is an additional issue in the **G1 fast-path** (all 3 slots covered by NPs, `cardsBeforeNP == 0`): the EX-off G1 path at `Card.kt` line 192 already has `dpsNpLast` conditional: `if (prefs.useExFeatures) { orderNpsForOvercharge(...) } else { allNps.toList() }`. The EX-off non-G1 path at line 216 goes through a separate return branch that also avoids `orderNpsForOvercharge`.

**Verdict:** `dpsNpLast=true` is not a no-op for the user; it deliberately reorders NPs for overcharge. Promoting it to always-on with a guard of `battleConfig.dpsNpLast` would be **safe and correct** — the guard `if (!dpsNpLast || allNps.size < 2) return allNps.toList()` already makes `dpsNpLast=false` a no-op, so the default case is unaffected. For users who explicitly set `dpsNpLast=true`, promoting it makes the feature work even with EX off. **This is a viable promotion with the guard `battleConfig.dpsNpLast` applied unconditionally.**

---

## Question 2: EX Features ON Stability Audit

### Issue 1 — LLM latency blocks the script thread

**Call path:** `EntryPoint.run()` (`libautomata/EntryPoint.kt` line 13) starts the script in a plain JVM `thread { scriptRunner() }`. There are no coroutines in this thread. `Battle.performBattle()` calls `aiTurnPlannerHolder.planner.planTurn(...)` which calls `LlmClient.complete(...)` which calls `httpClient.newCall(...).execute()` — a **synchronous blocking OkHttp call** on the script thread.

**Timeout math:** `LlmClient` is configured with `callTimeout(30, TimeUnit.SECONDS)` and `readTimeout(60, TimeUnit.SECONDS)`. With the default `readTimeout`, each provider attempt can block for up to 60 seconds. The chain has up to 11 providers (4 OpenRouter + 2 Gemini + 5 Groq when all keys are set). `MAX_PROVIDERS = 20`. In a worst-case total-outage scenario, the script thread blocks for up to `11 × 60 = 660 seconds` (11 minutes) per turn before giving up and returning null.

In a typical working scenario, the first responding provider answers in 1–3 seconds (OpenRouter free tier latency). But any network hiccup, rate-limit cascade, or temporary provider outage can cause multi-second stalls per turn. The game's attack animation + turn transition takes about 5–8 seconds; an LLM call that takes >3 seconds delays the next turn enough to be visually noticeable. FGA stock has no such delay.

**What happens on timeout:** `LlmClient.complete()` throws `LlmException`. `AiTurnPlanner.planTurn()` catches all `Exception` and returns `null`. `Battle.performBattle()` then increments `aiPlannerNullStreak` and fires `NPUsage.none` — skills and NPs are skipped that turn.

**Recommendation:** Move the LLM call to a background coroutine with a per-turn budget (e.g. 3–5 seconds total). Cache the last successful result as a fallback. Reduce `readTimeout` to 10 seconds per provider for the EX battle path.

### Issue 2 — No preset fallback when LLM is unavailable

**Current behavior:** When `aiTurnPlannerHolder.planner != null` but `planTurn()` returns null (LLM failure), the turn runs with `NPUsage.none`. `skillSpam.spamSkills()` still fires (spam config is applied regardless), but no autoSkill command runs and no NPs are requested. The face-card picker still runs. After `AI_PLANNER_NULL_NOTIFY_THRESHOLD = 3` consecutive null-plan turns, `ScriptNotify.AiPlannerUnavailable(3)` is sent once; after that, nothing further is sent until the counter resets on a successful plan.

**Impact:** For a 3-wave farm node: wave 1 and 2 skill-less turns are usually tolerable (NPs refill naturally). Wave 3 with a required boss-kill NP sequence will fail silently if the LLM is down at that specific turn — the script keeps clicking face cards and the wave eventually times out or fails to clear.

**No retry mechanism:** `LlmClient.complete()` does retry across the provider chain, but once the whole chain is exhausted there is no retry with backoff; the exception propagates to `planTurn()` which returns null immediately.

**No preset fallback:** The design comment in `Battle.kt` line 138 explicitly states "If the AI planner is unavailable or returns null, that turn runs skill-less. The two systems never mix." This is intentional. There is no fallback to the user's configured preset command.

**Recommendation:** Add a timeout-budget guard so only the first 3–5 seconds of the chain are tried per turn. After 3 null-plan turns, consider falling back to `autoSkill.execute()` (the preset path) for that turn, or at minimum notify the user with a persistent overlay rather than a one-shot log message.

### Issue 3 — AI card picker correctness

**Contract analysis (`AiCardPicker.kt`):**
- `pick()` returns `List<Int>?` — a list of **card indices** (0-based into the `cards: List<ParsedCard>` parameter), not `CommandCard.Face` objects.
- The validation at the end: `if (indices.size == 3 && indices.all { it in 0 until cards.size }) indices else null` — correctly validates against `cards.size`, not a hardcoded 4.
- In `Card.kt` line ~100: `if (aiPick != null && aiPick.size == 3 && aiPick.all { it in cards.indices })` — double-validates before use. When valid, maps indices → `ParsedCard` objects → then returns `(aiChosen + remaining).map { it.card }` which is a 5-element list (`3 chosen + 2 remaining`), satisfying the same contract as `ApplyBraveChains.pick()`.
- Out-of-range is impossible after the two-stage validation.
- When `pick()` returns null (LLM failure, empty response, bad parse, exception), `Card.kt` falls through to `priority.sort()` — the upstream FGA card picker. **This fallback is robust.**

**One gap:** `AiCardPicker` calls `llmClient.complete()` synchronously, also on the script thread. Same latency issue as `AiTurnPlanner`. When both `useAiAutoMode` and `useAiCardPicker` are on simultaneously, the script thread may make **two blocking LLM calls per turn** — one for skill planning, one for card picking.

**Verdict:** The contract is correct. Out-of-range cannot be returned. The null return is properly handled. The only issue is synchronous blocking on the script thread.

### Issue 4 — `skillCooldownTracker` accuracy in EX-on

**Write path:** `SkillCooldownTracker.recordSkillUsed()` is called by:
1. `AutoSkill.executeCommand()` — called from the EX-on path with `plannedCommand.withoutOnCooldownSkills()`.
2. `SkillSpam` — always called (`skillSpam.spamSkills()` runs in both EX-on and EX-off).
3. `Battle.shuffleCards()` — explicitly gated by `useExFeatures`.

**`withoutOnCooldownSkills()` filtering:** Correctly filters using `skillCooldownTracker.isAvailable(action.skill.autoSkillCode, turn)` before executing. The same `turn = skillCooldownTracker.currentTurn` snapshot is captured before `planTurn()` is called and passed to `executeCommand()`. This prevents the planner from attempting a skill that the tracker believes is on cooldown.

**Monotonicity:** `skillCooldownTracker.nextTurn()` is called in `onTurnStarted()` only when `useExFeatures` is true. The monotonic counter never resets mid-run (only in `reset()` at the start of each new run). Wave boundaries do not reset it — the counter advances exactly once per `onTurnStarted()` call. **This is correct.**

**Known limitation (from code comments):** The tracker uses a single blanket cooldown of 8 turns (`TYPICAL_COOLDOWN_MAX`) for all skills. Real FGO cooldowns range from 5–9 turns per skill rank. Short-cooldown skills are withheld longer than necessary; very long cooldown skills may be re-offered slightly early at max rank. This is a known accuracy trade-off, documented in `SkillCooldownTracker.kt`.

**Verdict:** Monotonically correct, reads and writes are consistent, `withoutOnCooldownSkills()` is applied correctly. The only inaccuracy is the blanket cooldown constant, which the code acknowledges and conservatively errs toward withholding.

### Issue 5 — NP gauge reading reliability

**Two separate implementations exist:**

**A) `NpGaugeTracker.kt` (scripts module):** Used by `Battle.kt` line ~175 (`val npGauges = npGaugeTracker.readAll()`). This implementation calls `region.getPattern("NP-GAUGE-${slot.name}")` via the `IFgoAutomataApi` interface, which routes to `StandardAutomataApi.getPattern()` → `screenshotManager.getScreenshot()`. It then slices the region into 20 vertical strips and checks `threshold(BRIGHTNESS_THRESHOLD).isWhite()` per slice. This **does take a live screenshot** and does real pixel analysis. However:
  - Coordinates are from `BattleScreenLocations.npGaugeRegionA/B/C` — the same coordinate system as all FGA template matching (1440p logical, scaled for the device). These coordinates are taken as implemented but have not been verified against real device screenshots in this audit.
  - Returns `null` on any exception (out-of-bounds region, servant not deployed, etc.).
  - Returns 0–100 percent as an integer.

**B) `NpGaugeReader.kt` (app module) + `CalibrationService.kt`:** A separate implementation used for the calibration flow. `CalibrationService.estimateNpGaugePercent()` **always returns null** — it is explicitly marked `// TODO: implement real gauge reading`. `NpGaugeReader.readGauges()` calls it, so it always returns `{"A": null, "B": null, "C": null}`.

**Which one does the EX-on path use?** `Battle.kt` injects `NpGaugeTracker` (the scripts-module version), not `NpGaugeReader`. So the calibration stub is **not in the battle hot path**. The `NpGaugeTracker` does attempt real screen reads.

**Risk:** The LLM prompt (`AiTurnPlanner.kt` line ~54) only includes NP gauge data `if (npGauges.any { it.value != null })`. When all three return null (servant not deployed, region mismatch, etc.), the gauge section is omitted from the prompt and the AI makes conservative decisions. This is the designed safe fallback. However, if `npGaugeRegionA/B/C` coordinates are off for the user's device (a real possibility given the aspect-ratio and screen-size variation documented in `docs/agents/coordinates.md`), all three gauges return null every turn and the AI never knows NP charge state.

**Verdict:** The active battle path uses `NpGaugeTracker`, which does real screen reads. `CalibrationService.estimateNpGaugePercent()` is a stub but is not in the battle path. Coordinate accuracy for `npGaugeRegionA/B/C` is unverified and is the main reliability risk.

### Issue 6 — EX-on with no LLM key configured

**What happens:** `ScriptsModuleGating.shouldUseAiTurnPlanner()` returns `false` when `hasKey=false`. Hilt injects `AiTurnPlannerHolder(planner = null)`. In `Battle.performBattle()`: `if (aiTurnPlannerHolder.planner != null)` is false → the entire AI block is skipped → `npUsage = NPUsage.none`. Skills never fire, NPs never fire, face cards are picked by `priority.sort()` with servant priorities from the config. Spam config still applies.

**UI warning:** There is no UI warning or toast when `useExFeatures=true` but no LLM key is set. `LlmGroup.kt` shows key fields in settings but provides no indicator that the AI is inactive. `BattleGroup.kt` shows the EX toggle and sub-options but nothing connects them to the key requirement. **The user has no way to know the AI is silently inactive.**

**Verdict:** Functionally safe (EX-on with no key degrades to spam-only face-card play), but the user experience is broken — EX appears to be "on" while the AI is entirely inactive. A warning in `BattleGroup.kt` or at script start would be a minimal required fix.

### Issue 7 — Chain priority modes in EX-on

**Interaction path:** In `Card.pickCards()` (EX-on path), the AI planner's `npUsage` is passed through. `useChainPriority` is checked. When chain priority is on, `npUsageToUse` is computed by merging `npUsage.nps + spamNps.detected()` and capping at `(3 - npUsage.cardsBeforeNP).coerceAtLeast(0)`.

**Potential misinterpretation:** The AI planner (`AiTurnPlanner`) returns an `AutoSkillCommand`, not an `NPUsage` directly. The `NPUsage` returned by `autoSkill.executeCommand()` reflects which NPs the command string requested (NP tokens `4`, `5`, `6` in the command). The chain priority handler then uses this `npUsage` to determine how many face cards slot before/after the NPs. If the AI returns a skill-only command (no NP tokens), `npUsage = NPUsage.none` and the chain priority handler picks face cards with `cardsBeforeNP = 0` and no NPs from the planner's output — consistent behavior.

**New chain modes:** `BraveChainPriority`, `MightyChainPriority`, `QuickFirst` are EX additions in `ApplyBraveChains`. They are only reached when `effectiveBraveChain` matches one of those values and `useChainPriority` is true. These modes only change face-card ordering, not which NPs fire. They cannot misinterpret `npUsage`.

**Verdict:** No misinterpretation risk identified. The chain priority modes operate on `cardsOrderedByPriority` (already sorted by the AI or `priority.sort()`), and `npUsage` is passed through consistently.

### Issue 8 — TODOs, stubs, and incomplete implementations in EX-on paths

| File | Location | Status |
|------|----------|--------|
| `CalibrationService.kt` | `estimateNpGaugePercent()` | **Stub — always returns null.** Not in battle path (only via `NpGaugeReader`). |
| `CalibrationService.kt` | `detectEnemyClass()` | **Stub — always returns null.** Not consumed by any battle path. |
| `LaplaceService.kt` | `fetchTeamComp()` | **Stub — always returns null.** `LaplaceService` is not injected anywhere in the battle path. |
| `LaplaceService.kt` | `fetchQuestInfo()` | **Stub — always returns null.** Same as above. |
| `LlmGroup.kt` | "Fetch team comp" preference | **Disabled in UI** (`enabled = false`). |
| `NpGaugeTracker.kt` | `npGaugeRegionA/B/C` | Coordinates exist but are unverified against real device screenshots. |
| `Card.kt` line 302 | `// TODO: Use this to filter NPs for chain planning...` | `NPUsage.detected()` exists but is not used in the chain planning path. |
| `LlmClient.kt` | Model IDs (Groq, Gemini) | Comments reference "verified Sep 2026" and "Dec 2026" dates — these are future-dated comments that may indicate speculative model names not yet live. |

---

## Conclusions and Recommendations

### Promotions to always-on (safe)

| Feature | Action |
|---------|--------|
| `_turnRecords` / `BattleHistoryManager` turn records | **Promote.** Move the `_turnRecords.add(...)` block outside the EX-only path so EX-off runs also emit history. `skillsUsed` will be empty in EX-off records (accurate). |
| `dpsNpLast` / `orderNpsForOvercharge` | **Promote with its own guard.** Replace the `if (prefs.useExFeatures)` guard on the G1 fast-path and the main NP-ordering call with `if (battleConfig.dpsNpLast)`. The function already no-ops when `dpsNpLast=false`. |
| `skillCooldownTracker.nextTurn()` / `recordSkillUsed()` | **Keep gated.** No consumer in EX-off mode; promoting adds state accumulation with no benefit. |

### EX-on required fixes before it is reliable for farming

**P0 — Blocking LLM call on script thread:**  
The synchronous OkHttp call in `LlmClient.complete()` blocks the script thread. Per-turn budget should be enforced (3–5 seconds). Implement using `Thread.interrupt()` or a `Future.get(timeout)` wrapper around `httpClient.newCall().execute()`, or move AI planning to a concurrent thread with a result cache.

**P1 — No LLM key / no AI active — no user warning:**  
When `useExFeatures=true` and no key is configured, the AI is silently inactive. Add a warning at script start (via `messages.notify`) and/or a UI indicator in `BattleGroup.kt`.

**P1 — After 3 null-plan turns, only one notification fires:**  
The `AI_PLANNER_NULL_NOTIFY_THRESHOLD = 3` check fires `AiPlannerUnavailable` once and then resets on the next success. If the LLM stays down for an entire farming session, only the first notification fires. Consider repeating the notification every N turns while the streak continues.

**P2 — NP gauge coordinates unverified:**  
`BattleScreenLocations.npGaugeRegionA/B/C` need screenshot verification per `docs/agents/coordinates.md`. Until verified, all gauge reads return null and the AI plans without charge data.

**P2 — `CalibrationService.estimateNpGaugePercent()` stub:**  
Not in the battle hot path, but it blocks the calibration flow from being useful. Should be implemented before the calibration UI is exposed.

**P3 — LLM model names are speculative:**  
`LlmClient.kt` has comments saying model IDs were "verified Sep 2026" and "Dec 2026" — these appear to be future-dated speculative entries (the audit is prior to those dates). Model availability should be verified against live provider documentation before shipping.

**P3 — `LaplaceService` stubs:**  
Both methods always return null and are not wired into the battle path. The UI preference is disabled. No action needed for farming stability, but the disabled UI preference creates user confusion if visible.

**Not a blocker:**  
The AI card picker contract (`AiCardPicker.kt`) is correct. Chain priority modes do not misinterpret `npUsage`. The `SkillCooldownTracker` is monotonically correct with the documented blanket-cooldown trade-off.
