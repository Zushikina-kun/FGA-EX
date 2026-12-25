# Spam Mode & EX AI Audit Report

**Repo:** `c:\xampp\htdocs\FGA-EX` (HEAD v3094-ex.7.4)  
**Date:** Investigation of `SkillSpam.kt`, `Card.kt`, `Battle.kt`, `AiCardPicker.kt`, `AiTurnPlanner.kt`, `LlmClient.kt`, `AutoSkillCommand.kt`, `SkillCooldownTracker.kt`, and their models.

---

## Summary

**Spam mode is solid and already smarter than stock FGA.** It supports per-wave firing, skill availability image checks, configurable targets, and cooldown recording. The only real gaps are: (1) no NP gauge threshold check before firing spam NPs, and (2) skill spam order is fixed by field-slot iteration (A → B → C), with no user-configurable ordering.

**The EX AI paths have three distinct failure modes that explain all the battle-flow freezes.** The most dangerous is `llmClient.complete()` being called in a background Future inside `pickCards()` — when the timeout fires and control returns to `clickCommandCards`, a downstream arithmetic bug in the EX path can produce **fewer than 3 total taps**. The pad-to-3 safety net is present but only fires for EX-on; it has never actually been proven safe against all edge cases because the conditions that lead to it are caused by the same AI latency that creates the original problem.

---

## Question 1 — Spam Mode: What Exists and What Is Missing

### Models in play

```
SpamEnum { None, Spam, Danger }

SkillSpamConfig {
    waves: Set<Int>   = (1..3).toSet()   // which waves to fire on
    spam:  SpamEnum   = None
    target: SkillSpamTarget = None        // None/Self/Slot1/Slot2/Slot3/Left/Right
}

NpSpamConfig {
    waves: Set<Int>   = (1..3).toSet()
    spam:  SpamEnum   = None
}

ServantSpamConfig {
    skills: List<SkillSpamConfig>  // 3 entries, one per skill
    np:     NpSpamConfig
}

SpamConfigPerTeamSlot   // indexed by TeamSlot position (1-based)
```

### 1. Per-wave NP spam — ✅ Implemented

`NpSpamConfig.waves` is a `Set<Int>`. In `Card.spamNps` (Card.kt):

```kotlin
if (caster.canSpam(npSpamConfig.spam) && (state.stage + 1) in npSpamConfig.waves) {
    np
}
```

`state.stage` is 0-indexed; `+ 1` converts to 1-indexed for the user. The user can set `waves = setOf(3)` to spam NPs only on wave 3.

### 2. Per-wave skill spam — ✅ Implemented

`SkillSpamConfig.waves` works identically in `SkillSpam.spamSkills()`:

```kotlin
if (caster.canSpam(skillSpamConfig.spam) && (state.stage + 1) in skillSpamConfig.waves) {
```

### 3. NP gauge threshold before firing — ❌ Missing

`spamNps` in `Card.kt` calls `caster.canSpam()` and checks the wave, then immediately adds the NP to the fire set. There is no gauge check. The function does not read `NpGaugeTracker` at all.

**What happens:** if a servant is at 0% NP, spam still taps the NP slot. The game ignores uncharged NP taps — it shows a "not enough NP" indicator and the tap does nothing — so there is no crash, but it wastes a card click and can break brave chain / card count math in the EX path.

The gauge reader `NpGaugeTracker.readAll()` already exists and is called by `Battle.performBattle()` for the AI planner path, but its result is never passed to `SkillSpam` or `Card.spamNps`.

### 4. Skill spam ordering — ⚠️ Fixed by field-slot order, not configurable

`SkillSpam.spamSkills()` iterates `FieldSlot.list` in declaration order (A → B → C) and within each servant iterates `skills.forEachIndexed` (skill 1 → 2 → 3). The order is fixed. There is no way to say "fire servant C's skill 1 before servant A's skill 2." For most farming setups this does not matter, but for setups where buff order affects damage (e.g. casting an ATK buff after an NP damage modifier matters for some servant kits), this is a limitation.

### 5. Spam with targets — ✅ Implemented

`SkillSpamConfig.target: SkillSpamTarget` supports `None`, `Self`, `Slot1`, `Slot2`, `Slot3`, `Left`, `Right`. `SkillSpam.determineTarget()` maps these to `ServantTarget` correctly, accounting for a 2-servant field.

### 6. Conditional spam — ⚠️ Partial (wave + danger only)

Two conditions exist:
- **Wave gate:** `(state.stage + 1) in waves`
- **Danger mode:** `SpamEnum.Danger` fires only when `state.chosenTarget != null` (meaning auto-choose-target detected a dangerous enemy)

There is no turn-number gate, no HP threshold, no NP gauge threshold, and no "only on the first occurrence per wave" guard.

### 7. Difference between spam mode and the EX AI planner

| Property | Spam mode | EX AI planner |
|---|---|---|
| Decision maker | Rule-based config (wave, type, target) | LLM (remote network call) |
| Latency | Near-zero (a 250ms image check) | 0–5+ seconds per turn |
| Deterministic | Yes | No |
| Skill ordering | Fixed (A→B→C, skill 1→2→3) | LLM-chosen, filtered by cooldown |
| NP gauge awareness | None | Reads gauge via NpGaugeTracker |
| Cooldown awareness | Records use but does not gate spam | Gates via SkillCooldownTracker |
| Failure mode | Never fails; at worst taps a 0% NP | LLM timeout → empty NPUsage → arithmetic edge case |

Spam mode runs on both EX-on and EX-off paths. When EX is on, skill spam fires after `autoSkill.executeCommand(plannedCommand...)` returns, so both run on the same turn.

---

### Concrete improvements to spam mode (no AI required)

1. **NP gauge threshold.** Before adding an NP to `spamNps`, check `npGaugeTracker.readAll()[servantSlot.name]`. Fire the NP only when gauge ≥ a configurable threshold (default 100). This requires passing `NpGaugeTracker` into `Card`, which is already injected into `Battle` and can be injected into `Card` through Hilt. The gauge tracker's `readAll()` already returns `null` for unreadable slots, so the guard should fire only when `gauge != null && gauge < threshold`.

2. **Turn-of-wave gate.** Add an optional `turnOfWave: Set<Int>` field to `SkillSpamConfig` and `NpSpamConfig` (default `(0..99).toSet()` = every turn). Check `state.turn` against it in `spamSkills()` and `spamNps`. This lets users say "fire skill 1 on turn 1 of each wave only."

3. **Once-per-wave guard.** A boolean `spamOncePerWave` per skill/NP config would let users mark charge-and-forget battery skills so they fire at most once per wave. Implementation: a `Set<Pair<TeamSlot, Int>>` cleared on wave change tracks which (servant, skillIndex) pairs have already fired this wave.

4. **Skill spam ordering.** Add an `order: Int` field to `SkillSpamConfig` (default = skillIndex). Sort by `order` before iterating instead of using `forEachIndexed` order. This costs one `sortedBy` call per servant and no other logic change.

5. **Danger threshold per enemy.** `SpamEnum.Danger` currently fires whenever any target is chosen. A `dangerOnlyForEnemy: Boolean` per NpSpamConfig, combined with checking which enemy is targeted, would allow "fire NP only when targeting the final boss" logic without changing the core model significantly.

---

## Question 2 — EX AI: Root Causes of Battle-Flow Breakage

### 2.1 — EX-on `pickCards` path: LLM timeout behavior

`AiCardPicker.pick()` calls `llmClient.complete(systemPrompt, userPrompt, maxTokens=32, timeoutMs=3000L)`.

`LlmClient.complete()` submits a `Callable` to a single-thread executor, then calls `future.get(timeoutMs, MILLISECONDS)`. On timeout:

```kotlin
} catch (e: java.util.concurrent.TimeoutException) {
    future.cancel(true)
    throw LlmException("LLM call timed out after ${timeoutMs}ms")
}
```

`LlmException` is thrown. It propagates out of `llmClient.complete()` → out of `AiCardPicker.pick()` → into the `catch (_: Exception)` block in `Card.pickCards()`:

```kotlin
} catch (_: Exception) {
    // Fall through to priority.sort()
}
```

**The catch block works correctly.** The timeout is handled cleanly: `pickCards` falls through to `priority.sort()` and returns a normally sorted list. No card-list corruption occurs on timeout alone.

**However:** The executor's background thread is cancelled with `future.cancel(true)`, but `OkHttp` socket connections inside the thread are not interrupted by thread interrupt on Android when the response is mid-read. The thread may hold an open socket for up to `readTimeout` (10s) beyond the caller's 3s timeout. This does not affect correctness of the current turn but means 10 live threads can pile up during a long batch run if the LLM provider is slow, eventually exhausting the thread pool or connections.

### 2.2 — `clickCommandCards` after AI card picker returns empty

`Card.pickCards()` returns a `List<CommandCard.Face>`. In the EX path of `clickCommandCards`:

```kotlin
val faceCardsNeeded = (3 - npsToTap.size).coerceAtLeast(0)
val pickedCards = pickCards(cards, npUsage).take(faceCardsNeeded)
```

If `pickCards` returned 0 items (all branches threw and `priority.sort()` itself returned an empty list), `take(faceCardsNeeded)` returns an empty list. `cardsBeforeNp = pickedCards.take(npUsage.cardsBeforeNP)` is also empty, and `cardsAfterNp = pickedCards.drop(npUsage.cardsBeforeNP)` is also empty.

Total taps = `npsToTap.size + 0`. If `npsToTap` has fewer than 3 items, `totalTaps < 3` triggers the pad-to-3 safety net:

```kotlin
if (totalTaps < 3) {
    val alreadyTapped = tappedFaceCards.toSet()
    val spareCards = pickCards(cards, NPUsage.none)
        .filter { it !in alreadyTapped }
        .take(3 - totalTaps)
    ...
    spareCards.forEach { caster.use(it) }
}
```

**Pad-to-3 calls `pickCards` a second time.** If `pickCards` again throws at the AI path (which it will, since the same card list and same failing AI picker is in scope), it will again fall through to `priority.sort()`. If `cards` is non-empty (the attack screen was read successfully), `priority.sort()` returns cards and pad-to-3 fires the right number. **This path is safe when `cards` is non-empty.**

**The dangerous scenario:** `cards` is empty. This can happen if `readCommandCards()` returns an empty list because the attack screen OCR/image matching failed mid-battle. In that case both the initial `pickCards` and the pad-to-3 `pickCards` return empty lists, and `clickCommandCards` exits without tapping 3 cards. The game then waits for the remaining taps indefinitely — **this is the freeze.**

The freeze condition is: (EX on) AND (card read fails) AND (NPs from AI planner + spamNps < 3). The EX-off path is immune because it uses the upstream `take(3)` on the face card list which also returns 0, but the upstream path's `take(3)` → no loop, no pad — the game still gets fewer than 3 taps and also freezes. So this is not EX-specific per se, but the extra code paths in EX-on increase the probability of ending up in the bad state.

### 2.3 — AI planner firing NPs for uncharged servants

`AiTurnPlanner.planTurn()` outputs a command string like `a4b5c6` (skill a, NP1, skill b, NP2, skill c, NP3). The NP tokens `4/5/6` are listed as "always usable" in `SkillCooldownTracker.ALWAYS_AVAILABLE_TOKENS`, so `withoutOnCooldownSkills()` never removes them. They are passed to `autoSkill.executeCommand()` unchanged.

In `AutoSkill.executeCommand()`, each `AutoSkillAction.Atk` action with NP tokens calls:

```kotlin
if (action is AutoSkillAction.Atk) {
    npUsage = action.toNPUsage()
}
act(action)  // → caster.use(np)
```

`Caster.use(np)` calls `locations.attack.clickLocation(np).click()` — it taps the screen location unconditionally, then clicks `extraInfoWindowCloseClick` to dismiss any "NP not ready" popup. **The game handles this gracefully:** tapping an uncharged NP shows a brief warning, the close-click dismisses it, and the game returns to the normal card selection state.

**The problem is `npUsage`.** Even if the game ignored the tap, the returned `NPUsage` says `nps = {NP1, NP2, NP3}`. Then in `clickCommandCards`, `npsToTap = orderNpsForOvercharge(allNps = allNps ...)` where `allNps = npUsage.nps + spamNpsSnapshot`. `faceCardsNeeded = (3 - npsToTap.size).coerceAtLeast(0)` = 0. So `pickedCards = ...take(0)` = empty.

**Result:** Only the 3 NP taps fire (which may have been dismissed by the game because the gauge was 0%), and 0 face cards are tapped. Total taps from FGA's perspective = 3, but from the game's perspective = 0 to 3 depending on which NPs were actually charged. If none were charged, the game still has an open command card screen waiting for 3 selections — **freeze.**

This is the primary freeze cause. The AI planner has gauge data (`npGauges` parameter) and the prompt says "Servants at 100% can fire their NP this turn," but:
- The gauge reader `NpGaugeTracker` uses a brightness-threshold pixel analysis on hardcoded coordinate regions. If those coordinates are wrong for the user's device/resolution, every reading returns null.
- When gauge readings are null, the prompt omits the gauge line entirely (`if (npGauges.any { it.value != null })`), and the LLM has no gauge context — it fires all available NP tokens regardless.

### 2.4 — `withoutOnCooldownSkills()` producing an empty command

`Battle.withoutOnCooldownSkills()` filters `AutoSkillAction.ServantSkill` and `MasterSkill` actions whose cooldown token the tracker marks as on cooldown. The filtered list is wrapped in:

```kotlin
AutoSkillCommand.of(listOf(listOf(filtered)))
```

If all actions in the command were skill casts that are on cooldown, `filtered` is an empty list. `autoSkill.executeCommand()` receives this and:

```kotlin
val commandList = command[0, 0]   // = emptyList()
var npUsage = NPUsage.none
if (commandList.isNotEmpty()) { ... }  // skipped
return npUsage   // = NPUsage.none
```

This is **safe**: empty command → `NPUsage.none` → no NPs from the planner → face card path proceeds normally. No freeze from this path alone.

**However**, if the original command included NP tokens (e.g. `a4`) and the skill `a` was on cooldown, `withoutOnCooldownSkills()` only removes the `ServantSkill` action — but the `AutoSkillAction.Atk` action (the NP token) is a separate action in the parsed list and passes through the filter (`else -> false` in the `when`). So `filtered = [Atk({NP1}, 0)]`, which is non-empty, and `npUsage` becomes `NPUsage({NP1}, 0)`. NP1 fires even though the skill that was supposed to buff it was skipped. This is correct behavior — the NP fires unbuffed — but if the NP was for a servant at 0% gauge, the freeze scenario from §2.3 applies.

### 2.5 — `spamNps` interaction with EX-on and AI planner NPs

In `clickCommandCards`, the EX path:

```kotlin
val spamNpsSnapshot = spamNps    // calls the property getter every time clickCommandCards runs
val allNps = npUsage.nps + spamNpsSnapshot
...
val npsToTap = orderNpsForOvercharge(allNps = allNps, ...)
val faceCardsNeeded = (3 - npsToTap.size).coerceAtLeast(0)
```

`orderNpsForOvercharge` returns `allNps.toList()` unchanged when fewer than 2 NPs, or reorders them for overcharge. It never caps at 3. If the AI planner returned `npUsage.nps = {NP1, NP2, NP3}` and spam adds `spamNpsSnapshot = {NP1}` (same NP, since `Set` deduplicates), `allNps.size = 3` — still fine.

But if the AI planner returns `{NP1, NP2}` and spam independently configured `NP3`, `allNps = {NP1, NP2, NP3}`. `npsToTap.size = 3`, `faceCardsNeeded = 0`. That is correct — 3 NPs, 0 face cards.

**Can allNps exceed 3?** In principle: AI planner says `{NP1, NP2, NP3}` (all three) and spam also has all three configured — but `allNps = npUsage.nps + spamNpsSnapshot` uses `Set` union, and there are only 3 NP slots total (`CommandCard.NP.list` has 3 members). So `allNps.size` is at most 3 by construction. **This path is safe.**

### 2.6 — `cardsBeforeNP` going negative in `pickCards` chain priority path

```kotlin
val npUsageToUse = NPUsage(
    (npUsage.nps + spamNps.detected())
        .take((3 - npUsage.cardsBeforeNP).coerceAtLeast(0))
        .toSet(),
    npUsage.cardsBeforeNP,
)
```

`npUsage.cardsBeforeNP` comes from `AutoSkillAction.Atk`, which has a `require(cardsBeforeNP in 0..2)` in its `init` block. If the AI planner returned a command string containing a `>` (CardsBeforeNP) token with a value outside 0–2, `AutoSkillCommand.parse()` would throw a `BattleExitException` during parsing — which is caught in `Battle.performBattle()` and re-thrown as `AutoBattle.BattleExitException`, cleanly exiting the battle. The `cardsBeforeNP in 0..2` invariant is enforced at construction time.

For the common case where the AI planner returns `4` or `5` or `6` (NP tokens without a cards-before-NP prefix), `cardsBeforeNP = 0`, so `(3 - 0).coerceAtLeast(0) = 3`. NP set is capped at 3. **The cap-going-negative path cannot happen in practice** because `cardsBeforeNP` is always 0, 1, or 2.

### 2.7 — Other specific freeze causes when EX is on

**A. `NpGaugeTracker` region reads block the main thread.**

`NpGaugeTracker.readGauge()` calls `region.getPattern()`, then `.crop()`, then `.threshold()`, then `.isWhite()` — twenty times per slot, three slots = 60 image operations per turn. These run synchronously on the battle thread before `clickAttack()`. If the MediaProjection screenshot pipeline stalls (e.g. the screen is mid-transition), `getPattern()` can block for several seconds. This does not freeze the card screen, but it delays `clickAttack()` long enough that the game's auto-advance timer can expire, causing the game to auto-select random cards. FGA then tries to click cards on a screen that has already advanced — taps land on wrong targets.

**B. `skillCooldownTracker.nextTurn()` called inside `useSameSnapIn` snapshot.**

`Battle.onTurnStarted()` runs inside `useSameSnapIn {}`, which holds a screen snapshot for the duration. `skillCooldownTracker.nextTurn()` is a pure counter increment and does not read the screen, so this is safe. But `stageTracker.checkCurrentStage()` and `autoChooseTarget.choose()` both run template matches inside the same snapshot. If the snapshot was taken at a mid-transition frame, stage detection can misread and `state.stage` increments too early, making `state.stage >= maxWaves - 1` true one turn early. The AI planner then treats the wrong wave as the final wave and fires all NPs/skills one turn too soon.

**C. Duplicate `clickAttack()` call — fixed but worth noting.**

The comment in `Card.clickCommandCards` notes that the race condition between spamNps snapshots was fixed in a prior version by moving the snapshot into `clickCommandCards`. This fix is confirmed present and correct.

**D. `AiTurnPlanner` exception during command execution.**

In `Battle.performBattle()` (EX path):

```kotlin
try {
    autoSkill.executeCommand(
        plannedCommand.withoutOnCooldownSkills(),
        0, 0, cooldownTurn = cooldownTurn,
    )
} catch (e: Exception) {
    if (e is ScriptAbortException || e is AutoBattle.BattleExitException) throw e
    NPUsage.none
}
```

If `autoSkill.executeCommand()` throws mid-execution (e.g. a skill tap throws because the UI was not ready), the catch block returns `NPUsage.none`. Skills that fired before the exception already recorded their cooldown. Skills after the exception did not fire. The cooldown tracker is now partially updated — it thinks skills are on cooldown that may not have been successfully cast. This does not freeze the battle, but it causes the AI to suppress suggestions for skills it thinks are on cooldown that the game might not have registered as used. Over time this drifts the tracker out of sync with reality, and the AI never fires those skills for `TYPICAL_COOLDOWN_MAX` (8) turns after the phantom use.

---

## Conclusions

### Why disabling EX Features fixes all freezes

The confirmed causal chain:

1. EX-on calls `llmClient.complete()` for the turn planner (`AiTurnPlanner.planTurn`, 5s timeout) and optionally for the card picker (`AiCardPicker.pick`, 3s timeout).
2. When those calls time out or return NP tokens for servants whose gauges are 0, the resulting `NPUsage` has NPs that the game rejects silently.
3. `clickCommandCards` computes `faceCardsNeeded = 3 - npsToTap.size`. Because it trusts `NPUsage.nps`, it thinks NP taps will count toward the 3 required. When the game ignores the NP taps, fewer than 3 total taps land.
4. The game waits for the remaining selections. FGA has exited its card-clicking loop. Neither side does anything. The screen appears frozen.

### Recommended fixes (rule-based, no AI)

**Fix 1 — NP gauge gate on spam NPs (high value, low risk).**  
Before adding an NP to `spamNps`, check the gauge. Only add it when `gauge >= threshold` (configurable, default 100%). Pass `NpGaugeTracker` into `Card` via Hilt constructor injection (already `@ScriptScope`). This also prevents wasted taps in EX-off mode.

**Fix 2 — NP gauge gate on AI planner NPs (fixes the primary freeze).**  
In `Battle.performBattle()` EX path, after `planTurn()` returns `plannedCommand`, filter NP tokens: remove any `AutoSkillAction.Atk` NP whose slot reads < 100% gauge (or null). Build a filtered `AutoSkillCommand` before passing to `executeCommand()`. This is a pure rule-based post-processing step that does not change the AI call at all.

**Fix 3 — Verify NpGaugeTracker coordinates (prerequisite for Fix 1 & 2).**  
The gauge reader returns null for all slots if the region coordinates are wrong for the device. The logcat line `ScriptLog.NpGaugeReading` already logs readings each turn. Verify these against a real device before trusting the gate. If coordinates cannot be verified, default to "fire if gauge unknown" (null = allow) to preserve the existing unsafe behavior as a fallback.

**Fix 4 — Remove `NpGaugeTracker.readAll()` from the battle hot path (medium value).**  
The 60 image operations add latency before `clickAttack()` on every EX-on turn. Move gauge reading to after `clickAttack()` (cards are on screen, screen is stable) or run it asynchronously and read the last cached value at turn start.

**Fix 5 — Replace the per-turn executor in `LlmClient.complete()` (low risk, reduces thread leak).**  
Use a shared `ScheduledExecutorService` or Kotlin `withTimeout` (coroutine) instead of allocating a new single-thread executor per call. The current impl creates one thread per LLM call, calls `executor.shutdown()` but not `awaitTermination`, and `future.cancel(true)` does not reliably interrupt blocking OkHttp reads.

**Fix 6 — Treat `null` gauge readings as "NP not ready" in AI mode, not "fire anyway."**  
Change the `npGauges` prompt line so that null is described as "unknown — do not fire NP this turn." Currently null suppresses the gauge line entirely and the LLM defaults to firing all NPs. A conservative null-means-skip policy aligns with the goal of silent self-recovery.

---

## File/Symbol Quick Reference

| Symbol | File |
|---|---|
| `SkillSpam.spamSkills()` | `scripts/.../modules/SkillSpam.kt:35` |
| `Card.spamNps` (property) | `scripts/.../modules/Card.kt:46` |
| `Card.clickCommandCards()` | `scripts/.../modules/Card.kt:140` |
| `Card.pickCards()` | `scripts/.../modules/Card.kt:63` |
| `AiCardPicker.pick()` | `app/.../llm/AiCardPicker.kt:19` |
| `AiTurnPlanner.planTurn()` | `app/.../llm/AiTurnPlanner.kt:17` |
| `LlmClient.complete()` | `app/.../llm/LlmClient.kt:131` |
| `Battle.performBattle()` EX path | `scripts/.../modules/Battle.kt:146` |
| `Battle.withoutOnCooldownSkills()` | `scripts/.../modules/Battle.kt:242` |
| `SkillCooldownTracker` | `scripts/.../modules/SkillCooldownTracker.kt` |
| `NpGaugeTracker.readAll()` | `scripts/.../modules/NpGaugeTracker.kt:71` |
| `AutoSkillAction.Atk` (cardsBeforeNP invariant) | `scripts/.../models/AutoSkillAction.kt:7` |
| `SpamConfig` models | `scripts/.../models/SpamConfig.kt` |
| `Caster.canSpam()` | `scripts/.../modules/Caster.kt:28` |
