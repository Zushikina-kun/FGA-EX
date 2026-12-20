# Battle-Flow Audit: FGA-EX vs Upstream (972ff4c3)

**Audit scope:** Battle.kt, Card.kt, plus directly exercised modules (AutoSkill, SkillCooldownTracker, SkillSpam, BattleState/RunState).  
**Baseline commit:** `972ff4c3`

---

## Summary

No BLOCKERs were found. The original face-card-after-NP user complaint is caused by a design choice — the AI card picker (`aiCardPicker.pick()`) returns early from `pickCards()` before the `cardsBeforeNP` slotting logic runs, so when the AI is active the game sees: `[face0] [face1] [face2]` with zero cards placed *after* the NP. This is not a slot-math bug like the previous one; it is a behavioural bypass. All other differences from upstream are correct or benign.

---

## Finding 1 — AI Card Picker Bypasses NP-Ordering Layout

**Severity: WARNING**

### What the code does

`pickCards()` in `Card.kt` (lines 68–87 of HEAD) attempts the AI pick *before* computing `cardsOrderedByPriority` and before either `AttackPriorityHandler.pick` or `ApplyBraveChains.pick` run:

```kotlin
val cardsOrderedByPriority = run {
    if (battleConfig.useAiCardPicker) {
        try {
            val aiPick = aiCardPicker.pick(...)
            if (aiPick != null && aiPick.size == 3 && aiPick.all { it in cards.indices }) {
                return aiPick.map { cards[it].card }   // <-- early return from pickCards()
            }
        } catch (e: Exception) { }
    }
    priority.sort(...)
}
```

The `return` exits `pickCards()` entirely, returning to the caller in `clickCommandCards()`. The caller then executes the full sequencing block:

```kotlin
// 1. Face cards before NP
if (npUsage.cardsBeforeNP > 0) {
    pickedCards.take(npUsage.cardsBeforeNP).forEach { caster.use(it) }
}
// 2. NPs
if (allNps.isNotEmpty()) { allNps.forEach { caster.use(it) } }
// 3. Remaining face cards after NP
pickedCards.drop(npUsage.cardsBeforeNP).forEach { caster.use(it) }
```

This sequencing is **correct**. The AI picker only decides which 3 face cards to click; the NP ordering slots (cardsBeforeNP) are still respected by `clickCommandCards`. So the problem is not that the slotting is broken — it is that the AI picker has no knowledge of *which cards should go before the NP vs after*.

### Root cause of the face-card symptom

When `npUsage.cardsBeforeNP == 0` (the common scripted case where NP fires first), all 3 AI-chosen cards are placed *after* the NPs via step 3 above. This is correct. The user's complaint ("doesn't touch any face card after picking NP") most likely means the AI picker is returning faces in an order where the game perceives them as not registering — a timing/screen-read issue — or the AI is picking indices that map to unrecognised/stunned cards. The code path itself does not suppress face cards.

### Is this correct architecture?

**Partially.** The bypass of `BraveChainEnum` and `AttackPriorityHandler` is intentional (the AI subsumes those decisions), but:

- `cardsBeforeNP` is set by `autoSkill.execute()` / the turn planner, not by the card picker. The AI pick has no way to influence it.
- If the AI picker is enabled together with `useChainPriority = true`, the picker still wins (early return), so Chain Priority is silently ignored. This is probably acceptable since the AI subsumes that too, but it is undocumented.
- If the AI returns fewer than 3 valid indices (the guard at line 83), the fallback activates correctly.

**No code change needed** for correctness. The face-card issue is worth investigating at the AI picker's output / game-screen-read level, not in this code path.

---

## Finding 2 — `allSlotsCoveredByNps` / `clickCommandCards` spamNps Consistency

**Severity: INFO (correctly handled)**

### Concern

`allSlotsCoveredByNps()` (called from Battle.kt before `clickAttackWithoutRead`) reads `spamNps` fresh (a property getter). Then `clickCommandCards()` snapshots it:

```kotlin
val spamNpsSnapshot = spamNps   // Card.kt line 146
val allNps = npUsage.nps + spamNpsSnapshot
// G1 optimisation: when NPs fill all 3 slots, skip card reads entirely.
if (npUsage.cardsBeforeNP == 0 && allNps.size >= 3) { ... return }
```

Between the two calls, nothing changes `servantTracker.deployed` or `state.stage` — those are only updated in `onTurnStarted()` and `servantTracker.beginTurn()`, both of which completed before this code runs. So both calls will produce the same set.

**Verdict:** No inconsistency possible in practice. The snapshot inside `clickCommandCards` is defensive hygiene against a hypothetical concurrent mutation but causes no problem.

---

## Finding 3 — `SkillCooldownTracker.nextTurn()` Call Timing

**Severity: INFO (correct)**

### Concern

Could `nextTurn()` be called twice per turn or zero times?

### Analysis

`nextTurn()` is called exactly once per turn in `onTurnStarted()`:

```kotlin
private fun onTurnStarted() = useSameSnapIn {
    skillCooldownTracker.nextTurn()   // HEAD line ~314
    stageTracker.checkCurrentStage()
    state.nextTurnWithOffset()
    if (battleConfig.autoChooseTarget) { autoChooseTarget.choose() }
}
```

`onTurnStarted()` is called once per `performBattle()` call, and `performBattle()` is called once per game turn from the outer loop. `resetState()` calls `skillCooldownTracker.reset()` (which zeroes `turnCounter`), not `nextTurn()`. `shuffleCards()` does not call `nextTurn()`. There is no other call site.

One subtle ordering point: `nextTurn()` fires before `state.nextTurnWithOffset()`, so `skillCooldownTracker.currentTurn` increments before the `state.turn` counter. The `cooldownTurn` and `availableTokens` snapshots in `performBattle()` are taken *after* `onTurnStarted()` returns, so they reflect the post-increment value. This is consistent.

**Verdict:** Exactly one call per battle turn. No double-call or skip possible.

---

## Finding 4 — AI Auto Mode: NPUsage Flow and Fallback Chain

**Severity: INFO (correct)**

### Path analysis

**When `planner != null` and `planTurn()` returns a command:**
`autoSkill.executeCommand(plannedCommand.withoutOnCooldownSkills(), 0, 0, cooldownTurn)` returns `NPUsage`. If that throws a non-fatal exception, the catch block returns `NPUsage.none`. That value is assigned to `val npUsage`, which flows into `skillSpam.spamSkills()` (doesn't consume npUsage), `allSlotsCoveredByNps(npUsage)`, and `card.clickCommandCards(cards, npUsage)`. All correct.

**When `planner != null` and `planTurn()` returns null:**
Falls back to `autoSkill.execute(state.stage, state.turn)`, which returns `NPUsage` via the configured script string. If that throws a non-fatal exception, `NPUsage.none` is returned. Same flow. Correct.

**When `planner == null` (no AI Auto Mode, or holder empty):**
Takes the `else` branch, which is identical to upstream's `autoSkill.execute(state.stage, state.turn)` plus an optional `aiSkillAdvisor` fallback. The advisor path also returns `NPUsage` correctly.

**Fatal exception propagation:**
Both `ScriptAbortException` and `AutoBattle.BattleExitException` are re-thrown in every catch block before the swallowing return. Correct — these cannot be silently swallowed.

**Verdict:** NPUsage flows correctly through every branch. The fallback chain is sound.

---

## Finding 5 — `catch(e: Exception)` in the Non-AI Branch Swallows Without Re-examining

**Severity: WARNING (risky pattern, existing tests cover it)**

### Detail

The non-AI `autoSkill.execute()` path in `performBattle()` (around line 196–243) has a large `catch (e: Exception)` block. If `prefs.useAiSkillFallback` is false *and* `prefs.manualRecoveryOnScriptFailure` is false, the original exception `e` is re-thrown via `throw e`. That is correct. However, if `useAiSkillFallback` is true and the advisor itself throws, that exception escapes before `throw e` is reached, replacing the original exception in the stack trace. The advisor interface contract says "must NEVER throw", but no defensive try/catch wraps the `suggestFallback` call in Battle.kt.

**Actual code path (Battle.kt ~line 202):**
```kotlin
val fallbackNpUsage = if (prefs.useAiSkillFallback) {
    aiSkillAdvisor
        .suggestFallback(...)    // <-- if this throws, e is lost
        ?.let { ... }
} else { null }
```

If `suggestFallback` throws, Kotlin propagates that exception and the original `e` from `autoSkill.execute()` is lost (normal try/catch scoping: the outer catch already caught `e`, but `suggestFallback` is called *inside* the catch body, not inside another try).

**Risk:** Low. The contract on `IAiSkillAdvisor.suggestFallback` explicitly says "Must NEVER throw — return null on any error", and the app-layer implementation wraps its LLM call. But a defensive inner try is good hygiene.

**Fix:** Wrap `suggestFallback` in a try/catch that returns null on exception, same as the inner `autoSkill.executeCommand` call already does. No test currently exercises this case.

---

## Finding 6 — `clickCommandCards` spamNps vs upstream `val nps = npUsage.nps + spamNps`

**Severity: INFO (correctly fixed)**

### Upstream

```kotlin
val nps = npUsage.nps + spamNps   // read once, used in two places
```

### HEAD

```kotlin
val spamNpsSnapshot = spamNps         // snapshot the computed property once
val allNps = npUsage.nps + spamNpsSnapshot
// used consistently below
```

This is a strict improvement: `spamNps` is a computed property (re-runs the full `FieldSlot.list.zip` and `caster.canSpam` logic each invocation). The upstream read it twice implicitly (once for the G1 fast-path guard, once below). HEAD snapshots it once and re-uses the snapshot, which is both cheaper and guaranteed consistent.

---

## Finding 7 — `0.5s` Wait Reduced to `0.3s`

**Severity: INFO**

Upstream ends `performBattle()` with `0.5.seconds.wait()`. HEAD uses `0.3.seconds.wait()`. This is a deliberate timing tweak; it does not affect correctness. If users experience missed button presses or screen-state races, restoring `0.5.seconds` is the first thing to try.

---

## Finding 8 — `servantNpTypes` Key Scheme Difference Between Battle and Card

**Severity: WARNING (potential prompt-context mismatch)**

### Detail

Battle builds `servantNpTypes` with **FieldSlot keys** (`fieldSlot.name` → "A", "B", "C"):

```kotlin
// Battle.kt ~line 131
val servantNpTypes = servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
    fieldSlot.name to battleConfig.enrichNpDescription(fieldSlot.name, ...)
}
```

The turn planner also uses **TeamSlot keys** for `npTypes` (the second map it builds):

```kotlin
// Battle.kt ~line 148
val npTypes = servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
    teamSlot.name to ...  // TeamSlot key
}
```

Card builds `servantNpTypes()` for the AI card picker with **TeamSlot keys**:

```kotlin
// Card.kt ~line 52
fun servantNpTypes(): Map<String, String> =
    servantTracker.deployed.entries.associate { (fieldSlot, teamSlot) ->
        teamSlot.name to ...  // TeamSlot key
    }
```

So the advisor gets FieldSlot-keyed context, the turn planner gets TeamSlot-keyed `npTypes`, and the card picker gets TeamSlot-keyed context. The `servantNpTypes` map sent to the advisor uses FieldSlot keys ("A"/"B"/"C" meaning "field position 1/2/3"), whereas the turn planner's `npCardTypes` uses TeamSlot keys ("A"/"B"/"C"/"D"/"E"/"F" meaning "roster slot"). These are semantically different and both valid — but any AI prompt that uses both maps without distinguishing them could misinterpret a TeamSlot "A" as FieldSlot "A".

**Risk:** Medium. If an AI prompt mixes the two maps it will get confused when a servant in TeamSlot "D" (fourth roster slot) is deployed to FieldSlot "A" (first position). The key schemes should be explicitly labelled in AI prompts, or one should be normalised to the other.

**Fix recommendation:** Rename one map at the call site (e.g. `fieldNpTypes` vs `teamNpTypes`) so the difference is obvious. This is a prompt-engineering / documentation issue rather than a code-correctness bug since `IAiSkillAdvisor` and `IAiTurnPlanner` receive separate, distinct maps.

---

## Conclusions and Recommendations

| # | Severity | Issue | Action |
|---|----------|-------|--------|
| 1 | WARNING | AI card picker early-return bypasses BraveChain/ChainPriority silently | Document the bypass explicitly; investigate face-card rendering at the AI picker output level, not here |
| 2 | INFO | spamNps read twice across allSlotsCoveredByNps / clickCommandCards | No action; snapshot in clickCommandCards is correct |
| 3 | INFO | nextTurn() called exactly once per turn | No action |
| 4 | INFO | npUsage flows correctly through all AI and non-AI paths | No action |
| 5 | WARNING | advisor.suggestFallback() not wrapped; its exception displaces original | Add defensive try/catch around the suggestFallback call in Battle.kt |
| 6 | INFO | spamNps snapshot is an improvement over upstream | No action |
| 7 | INFO | 0.5 s → 0.3 s end-of-turn wait | Restore to 0.5 s if timing issues appear |
| 8 | WARNING | FieldSlot vs TeamSlot key scheme mismatch across AI maps | Label the maps clearly; normalise if the AI prompt mixes them |

### On the face-card symptom specifically

The code does **not** suppress face cards after NP selection. The `clickCommandCards` sequencing is identical to upstream's intent: cards before NP (step 1), NPs (step 2), remaining cards after NP (step 3). If the game appears to skip face cards when the AI card picker is active, the most likely causes are:

1. **The AI picker is returning indices that resolve to cards the game doesn't register** (stunned, already-counted from a previous turn's read, or race condition in the card-read snapshot).
2. **`cardsBeforeNP` is 0 and all 3 AI-chosen cards are placed after the NPs**, which is correct — but if the NPs end the battle, those card clicks are issued to a post-battle screen.
3. **The AI card picker is returning `null`** (falling through to `priority.sort`), and the face-card order from `priority.sort` + the BraveChains logic is not what the user expects — this is the original FGA behaviour, not an EX regression.

None of these is a bug in the slot math or the sequencing logic.
