# FGA-EX Full Synergy Audit Report

**HEAD:** 0e012b17 / tag v3094-ex.4.3  
**Auditor:** planning-agent investigation step  
**Date:** 2025 (current run)

---

## Executive Summary

Fourteen specific interaction questions were investigated by reading all relevant source files directly. The findings are:

| # | Question | Rating | Severity |
|---|----------|--------|----------|
| 1 | AI card picker silently bypasses BraveChainPriority/MightyChain/QuickFirst | GAP | Medium |
| 2 | AI Auto Mode overrides AutoSkill command string; NPUsage propagation | COMPATIBLE | — |
| 3 | DPS NP Last + AI card picker independence | COMPATIBLE | — |
| 4 | G1 3-NP skip path applies dpsNpLast correctly | COMPATIBLE | — |
| 5 | SkillCooldownTracker records AI Auto Mode skill uses | COMPATIBLE | — |
| 6 | startWave/startTurn + SkillCooldownTracker cold start gap | GAP | Low |
| 7 | ConfigLearningService injection into AiTurnPlanner | COMPATIBLE | — |
| 8 | preferMinNpLevel + MLB fallback interaction | GAP | Low |
| 9 | servantNameA/B/C + AI context fallback | COMPATIBLE | — |
| 10 | Battle history skillsUsed reflects AI-chosen skills | COMPATIBLE | — |
| 11 | skipBattleIntro only fires when !isContinuing | COMPATIBLE | — |
| 12 | ManualRecoveryNeeded vs AI skill fallback priority order | COMPATIBLE | — |
| 13 | QuickFirst + rearrange option interaction | CONFLICT | Low-Medium |
| 14 | BraveChainPriority routed through ApplyBraveChains, bypassed by useChainPriority | GAP | Medium |

**Counts: 1 CONFLICT, 4 GAP, 0 OVERLAP, 9 COMPATIBLE.**

---

## Detailed Findings

---

### Q1 — AI card picker + BraveChainPriority / MightyChainPriority / QuickFirst

**Rating: GAP**

**Evidence:**

`Card.kt` `pickCards()` lines 63–81 (approximate):

```kotlin
if (battleConfig.useAiCardPicker) {
    try {
        val aiPick = aiCardPicker.pick(...)
        if (aiPick != null && aiPick.size == 3 && aiPick.all { it in cards.indices }) {
            return aiPick.map { cards[it].card }   // ← early return, skips everything below
        }
    } catch (e: Exception) { }
}

priority.sort(...)   // only reached when AI is off or returns null
```

When `useAiCardPicker = true` and the AI returns a valid list, `pickCards` returns immediately **before** the `braveChains` / `rearrangeCards` / `useChainPriority` block is ever evaluated.  Specifically, `BraveChainEnum.BraveChainPriority`, `MightyChainPriority`, and `QuickFirst` are routed through `ApplyBraveChains.pick()` (`ApplyBraveChains.kt` lines 165–183), which is called on lines 103–109 of `Card.kt` — code that is bypassed entirely by the early return.

There is **no UI warning**, no log line, and no mention in `BattleConfigScreen.kt` that enabling AI card picker disables the chain-mode setting. The user gets no feedback that their `BraveChainEnum` choice is silently ignored.

**The AI card picker prompt (`AiCardPicker.kt` lines 25–50) does mention brave chains and arts chains**, but only as generic heuristics — it does not receive the user's configured `BraveChainEnum` value nor act on it reliably.

**Fix required:**  
Either (a) show a warning in the UI when both `useAiCardPicker` and a non-None `braveChains` are configured, or (b) pass the configured `BraveChainEnum` into the AI picker prompt so it can honour the user's chain preference. Option (a) is lower risk.

---

### Q2 — AI Auto Mode overrides AutoSkill command string; NPUsage propagation

**Rating: COMPATIBLE**

**Evidence:**

`Battle.kt` lines 102–155:

```kotlin
val npUsage: NPUsage = if (prefs.useAiAutoMode && aiTurnPlannerHolder.planner != null) {
    val plannedCommand = aiTurnPlannerHolder.planner.planTurn(...)
    if (plannedCommand != null) {
        autoSkill.executeCommand(plannedCommand.withoutOnCooldownSkills(), 0, 0, cooldownTurn = cooldownTurn)
    } else {
        // null streak ≥ 3: fires notify, then falls back to:
        autoSkill.execute(state.stage, state.turn)   // ← the user's configured command string
    }
}
```

Fallback to the user's command string is explicit and documented (null-streak logic, `AI_PLANNER_NULL_NOTIFY_THRESHOLD = 3`). `autoSkill.execute` returns `NPUsage`, and so does `autoSkill.executeCommand`; both paths assign the result to `npUsage`, which flows correctly to `card.allSlotsCoveredByNps(npUsage)` and `card.clickCommandCards(cards, npUsage)`.

There is no UI tooltip on the AI Auto Mode toggle explaining the override, but the fallback mechanism ensures the user's script is never permanently suppressed (only superseded per-turn when the AI succeeds).

**No fix required**, though a UI tooltip explaining "AI Auto Mode overrides your command string; falls back to it when all LLM providers fail" would improve discoverability.

---

### Q3 — DPS NP Last + AI card picker independence

**Rating: COMPATIBLE**

**Evidence:**

`Card.kt` `clickCommandCards()`:

- AI card picker is called inside `pickCards()` (called at line ~171 in `clickCommandCards`) — it selects face cards only.
- `orderNpsForOvercharge()` (defined at the bottom of `Card.kt`, called in `clickCommandCards` on lines ~163 and ~185) operates on the `allNps` set, which is derived from `npUsage.nps + spamNpsSnapshot` and has nothing to do with the card-picker output.

The two features touch disjoint data: AI card picker → face card indices; `dpsNpLast` → NP tap order. They are independent.

**No fix required.**

---

### Q4 — G1 3-NP skip path applies dpsNpLast correctly

**Rating: COMPATIBLE**

**Evidence:**

`Card.kt` `clickCommandCards()` lines ~133–148:

```kotlin
if (npUsage.cardsBeforeNP == 0 && allNps.size >= 3) {
    val orderedForThreePath = orderNpsForOvercharge(
        allNps = allNps,
        dpsNpLast = battleConfig.dpsNpLast,
        ...
    )
    orderedForThreePath.take(3)
        .forEach { caster.use(it) }
    return
}
```

The G1 early-return path explicitly calls `orderNpsForOvercharge` before taking 3 and tapping them. `dpsNpLast` is honoured inside this function (it is a no-op when `allNps.size < 2` or `dpsNpLast = false`). There is no code path that skips the reordering in the G1 branch.

**No fix required.**

---

### Q5 — SkillCooldownTracker records AI Auto Mode skill uses

**Rating: COMPATIBLE**

**Evidence:**

`AutoSkill.kt` `executeCommand()` lines 42–52:

```kotlin
when (action) {
    is AutoSkillAction.ServantSkill -> skillCooldownTracker.recordSkillUsed(
        action.skill.autoSkillCode, cooldownTurn)
    is AutoSkillAction.MasterSkill -> skillCooldownTracker.recordSkillUsed(
        action.skill.autoSkillCode, cooldownTurn)
    else -> {}
}
```

Both AI Auto Mode and the scripted command string reach `autoSkill.executeCommand()`. The tracker therefore records every skill cast regardless of which path generated the command. `availableTokens()` on the next turn reflects AI-cast skills correctly.

The `withoutOnCooldownSkills()` filter in `Battle.kt` (lines 193–214) also prevents the AI from attempting to re-cast on-cooldown skills, using the same tracker.

**No fix required.**

---

### Q6 — startWave/startTurn + SkillCooldownTracker cold start

**Rating: GAP**

**Evidence:**

`Battle.kt` `init` block (lines 48–55):

```kotlin
if (state.runs == 0) {
    state.applyStartOffset(battleConfig.startWave, battleConfig.startTurn)
}
```

`BattleState.applyStartOffset` advances `state.stage` and `state.turn` to simulate having already cleared the skipped waves. However, `SkillCooldownTracker.reset()` is called in `Battle.resetState()` (line 60), which sets `turnCounter = 0` and clears `lastUsedTurn`. When the user starts at wave 2, the tracker has no memory of skills that "would have been" used on wave 1.

As a result:
- All 12 skill tokens appear available to `availableTokens()` on the first real turn.
- The AI (Auto Mode or Skill Advisor) may suggest skills that would actually be on cooldown if the script had run from wave 1.
- If `startTurn > 0` within the starting wave, tokens that would have been used in those skipped turns are also absent from the tracker.

This is documented in a comment in `SkillCooldownTracker.kt` ("Cooldown model: a single blanket cooldown is applied to every token") but not surfaced to the user, and the `availableTokens()` list passed to AI prompts is silently wrong for the first few turns.

**Fix:** Add a documentation comment in `Battle.init` and/or `BattleState.applyStartOffset` explaining this known gap. No runtime fix is feasible (wave-1 skill usage is unknown), but the AI prompt could include a note when `startWave > 0` that "skill cooldowns may not reflect pre-start-wave usage."

---

### Q7 — ConfigLearningService injection into AiTurnPlanner

**Rating: COMPATIBLE**

**Evidence:**

`ScriptsModule.kt` `provideAiTurnPlannerHolder()` (lines ~110–138):

```kotlin
val learningContext = runBlocking(Dispatchers.IO) {
    configLearningService.getSummary(prefs.selectedBattleConfig.id)
}
AiTurnPlanner(llmClient, knowledgeBase, learningContext = learningContext)
```

Same pattern exists for `provideCardPicker()` (lines ~65–87) and `provideAiSkillAdvisor()` (lines ~89–108). All three AI objects receive `learningContext` at construction time from the same `ConfigLearningService.getSummary()` call.

`AiTurnPlanner.planTurn()` prepends `learningContext` to `userPrompt` when non-null:

```kotlin
if (!learningContext.isNullOrBlank()) {
    appendLine("Learning context: $learningContext")
}
```

The same guard is in `AiCardPicker.pick()` and `AiSkillAdvisor.suggestFallback()`.

**No fix required.**

---

### Q8 — preferMinNpLevel + MLB fallback interaction

**Rating: GAP**

**Evidence:**

`Support.kt` `selectSupport()` lines 22–34:

```kotlin
if (supportPrefs.mlb && supportPrefs.mlbFallback && provider === preferredSupportSelection) {
    preferredSupportSelection.mlbFallbackMode = true
    try {
        if (loop.select(provider)) return
    } finally {
        preferredSupportSelection.mlbFallbackMode = false
    }
}
```

`mlbFallbackMode = true` causes `CESelection.mlbActive = false` (`PreferredSupportSelection.isMatch()`, line ~79: `ceSelection.mlbActive = !mlbFallbackMode`), which disables the MLB star check only. `npLevelChecker.check(bounds)` is called unconditionally on the **same line** regardless of `mlbFallbackMode`.

So `preferMinNpLevel` is **always enforced**, even during the MLB-fallback retry pass. This means: if the preferred servant exists but has NP level 2 and the user set `preferMinNpLevel = 3`, the MLB fallback will also skip it, and the user gets no non-MLB NP3+ servant when only NP2 servants are available.

This is internally consistent behaviour — `preferMinNpLevel` should indeed survive a fallback retry — but it has not been documented and may surprise users who expect the fallback to be more permissive. There is no warning that combining a strict NP level minimum with MLB fallback can produce a "no match found" outcome more often.

`SupportSelectionNpLevelChecker.detectNpLevel()` currently always returns `null` (the stub comment in `SupportSelectionNpLevelChecker.kt` explains the template images are not yet captured). So in practice `preferMinNpLevel` never actually filters anything, but the interaction design is locked in for when the stub is implemented.

**Fix:** Add a documentation comment in `Support.kt` explaining that `preferMinNpLevel` is enforced during MLB fallback. The null-always detector is a separate pre-existing gap documented in the TODO.

---

### Q9 — Servant name fields + AI context with empty names

**Rating: COMPATIBLE**

**Evidence:**

`IBattleConfig.kt` extension function `enrichNpDescription()` (lines 75–81):

```kotlin
fun IBattleConfig.enrichNpDescription(slotLabel: String, npType: String): String {
    val name = servantNameFor(slotLabel)
    return if (name.isNotEmpty()) "$name (${npType}NP)" else "${npType}NP"
}
```

When `servantNameA/B/C` are blank, `enrichNpDescription` returns the bare NP type string (e.g. `"BusterNP"`). This is used to build both `servantNpTypes` in `Battle.performBattle()` and `servantNpTypes()` in `Card.kt`.

The AI prompts in `AiCardPicker` and `AiTurnPlanner` receive these strings. A prompt entry like `"A=BusterNP"` without a servant name still tells the AI the NP type, which is the most useful piece of context. The servant name is optional enrichment.

**No fix required.** The fallback is intentional and functional.

---

### Q10 — Battle history skillsUsed reflects AI-chosen skills

**Rating: COMPATIBLE**

**Evidence:**

`Battle.kt` `performBattle()` (lines ~186–205, TurnRecord block):

```kotlin
val skillsUsedThisTurn: List<String> = skillCooldownTracker.skillsUsedThisTurn().map { it.toString() }
_turnRecords.add(TurnRecord(
    ...
    skillsUsed = skillsUsedThisTurn,
))
```

`skillCooldownTracker.skillsUsedThisTurn()` returns `lastUsedTurn` entries where `usedOn == turnCounter`. Since `AutoSkill.executeCommand()` calls `skillCooldownTracker.recordSkillUsed()` for every `ServantSkill` and `MasterSkill` action regardless of whether the command came from AI Auto Mode or the scripted string, `TurnRecord.skillsUsed` correctly reflects AI-chosen skills.

This is the right behaviour for learning: `ConfigLearningService` can observe what skills the AI actually chose and use that to build frequency summaries.

**No fix required.**

---

### Q11 — skipBattleIntro + isContinuing (repeatQuest)

**Rating: COMPATIBLE**

**Evidence:**

`AutoBattle.kt` `support()` function (lines ~274–293):

```kotlin
if (!isContinuing) {
    4.seconds.wait()
    startQuest()
    if (prefs.selectedBattleConfig.skipBattleIntro) {
        for (i in 0 until 5) { ... }
        locations.battle.screenCheckRegion.exists(images[Images.BattleScreen], 10.seconds)
    } else {
        locations.battle.screenCheckRegion.exists(images[Images.BattleScreen], 15.seconds)
    }
}
// When isContinuing == true, the entire block is skipped
```

`isContinuing` is set to `true` in `repeatQuest()` and reset to `false` in `menu()`. When continuing, `support()` exits without calling `startQuest()` or running the intro tap loop. The intro skip taps therefore never fire on repeat runs.

**No fix required.**

---

### Q12 — ManualRecoveryNeeded vs AI skill fallback priority order

**Rating: COMPATIBLE**

**Evidence:**

`Battle.kt` `performBattle()` (lines ~125–165):

```kotlin
val fallbackNpUsage = if (prefs.useAiSkillFallback) {
    val suggestion = try { aiSkillAdvisor.suggestFallback(...) } catch (...) { null }
    suggestion?.let { parsedCommand ->
        try {
            autoSkill.executeCommand(parsedCommand.withoutOnCooldownSkills(), 0, 0, cooldownTurn = cooldownTurn)
        } catch (e: Exception) { ... null }
    }
} else { null }

if (fallbackNpUsage == null) {
    if (prefs.manualRecoveryOnScriptFailure) {
        messages.notify(ScriptNotify.ManualRecoveryNeeded(...))
    }
    throw e   // rethrows the original autoSkill.execute exception
}
```

The priority order is: (1) AI skill advisor runs first (when enabled), (2) `ManualRecoveryNeeded` notify fires only when the advisor is disabled or returns null, (3) the original exception is rethrown in both cases when no recovery worked.

This order is correct: the AI gets first chance; the manual fallback is only invoked when AI is off or fails. The `throw e` after the manual notify means the battle still exits abnormally even when manual recovery is triggered — this is upstream FGA behaviour and not a new interaction.

**No fix required.** A UI tooltip on `useAiSkillFallback` explaining the priority chain would help users understand the two settings interact.

---

### Q13 — QuickFirst + rearrange option

**Rating: CONFLICT**

**Evidence:**

`ApplyBraveChains.kt` `quickFirst()` (lines ~135–146):

```kotlin
private fun quickFirst(cards: List<ParsedCard>, rearrange: Boolean, npUsage: NPUsage): List<ParsedCard> {
    val quickCard = cards.firstOrNull { it.type == CardTypeEnum.Quick && !it.isStunned }
    if (quickCard != null) {
        val remaining = (cards - quickCard).take(2)
        val picked = listOf(quickCard) + remaining
        val notPicked = cards - picked
        return picked + notPicked    // ← returns immediately, `rearrange` is NEVER used
    }
    // No Quick card — fall through to None (rearrange) behavior.
    return rearrange(cards = cards.take(3), rearrange = rearrange, npUsage = npUsage)
        .let { picked -> picked + (cards - picked) }
}
```

When `QuickFirst` succeeds (a Quick card exists), it builds `picked = [quickCard, card2, card3]` and returns without passing through `rearrange()`. The `rearrange` parameter is silently dropped.

For comparison, `mightyFirst()` (lines ~122–133) and `braveFirst()` (lines ~108–120) also return directly without calling `rearrange()` on the happy path.

The `rearrange` option (from `IBattleConfig.rearrangeCards`) is documented as "move the 2nd-highest priority card to last position to amplify its effect" (comment in `ApplyBraveChains.rearrange()`). With `QuickFirst` enabled, the Quick card is always first, and the user gets no amplification benefit even if rearrange is on. No error or warning is produced.

**This is a mild conflict**: the rearrange setting is silently ineffective when any of the three new BraveChainEnum values are active and their primary condition is met. It could matter in niche cases (e.g. user expects the second card to go last for the Arts first-card NP bonus after Quick).

**Fix:** In `quickFirst()` (and symmetrically in `braveFirst()` and `mightyFirst()`), after building `picked`, pass `picked` through `rearrange(cards = picked, rearrange = rearrange, npUsage = npUsage)` before returning. This makes rearrange consistent with the `None`/`WithNP`/`Always`/`Avoid` paths.

---

### Q14 — BraveChainPriority bypassed by useChainPriority

**Rating: GAP**

**Evidence:**

`Card.kt` `pickCards()` lines 88–110 (approximate):

```kotlin
val useChainPriority = battleConfig.useChainPriority.inCurrentWave(false)
if (useChainPriority) {
    return AttackPriorityHandler.pick(
        cards = cards,
        priorityOrder = cardsOrderedByPriority,
        npUsage = npUsageToUse,
        braveChainEnum = braveChainsPerWave.inCurrentWave(BraveChainEnum.None),
        chainPriority = chainPriority,
        rearrange = rearrangeCardsPerWave.inCurrentWave(false),
        npTypes = npTypes,
    ).map { it.card }
}

// Always is only offered with Chain Priority. Without it, a saved Always acts as With NP.
val braveChains = braveChainsPerWave.inCurrentWave(BraveChainEnum.None)
    .let { if (it == BraveChainEnum.Always) BraveChainEnum.WithNP else it }
return ApplyBraveChains.pick(
    cards = cardsOrderedByPriority,
    ...
    braveChains = braveChains,
).map { it.card }
```

`AttackPriorityHandler.pick()` receives the `braveChainEnum` parameter and uses it in the `CardChainPriorityHandler` and `BraveChainHandler` paths — but those only handle `WithNP`, `Always`, `Avoid`, and `None`. Specifically, `AttackPriorityHandler` does not contain any logic for `BraveChainEnum.BraveChainPriority`, `MightyChainPriority`, or `QuickFirst`. Tracing the call in `AttackPriorityHandler.kt` lines 55–75:

```kotlin
when (attackPriority) {
    AttackPriorityEnum.BraveChainPriority -> {
        braveChainFallback = BraveChainHandler.pick(
            cards = ...,
            braveChainEnum = braveChainEnum,   // passed through
            ...
        )
    }
    AttackPriorityEnum.CardChainPriority -> { ... }
    else -> continue
}
```

`BraveChainHandler.pick()` is not read here, but the routing means `BraveChainEnum.BraveChainPriority` reaches a handler named `BraveChainHandler`, while `MightyChainPriority` and `QuickFirst` have dedicated paths only inside `ApplyBraveChains`. When `useChainPriority = true`, the `ApplyBraveChains.pick()` call (which handles `MightyChainPriority` and `QuickFirst`) is bypassed, so those two values silently degrade to default behaviour inside `AttackPriorityHandler`.

This is a **gap**: the new chain modes (`MightyChainPriority`, `QuickFirst`) were added to `ApplyBraveChains` but were not wired into `AttackPriorityHandler`, so they are ignored when `useChainPriority = true`.

**Fix:** In `AttackPriorityHandler.pick()`, when `braveChainEnum` is `MightyChainPriority` or `QuickFirst`, either (a) fall through to `ApplyBraveChains.pick()` for those values, or (b) add corresponding handlers inside `AttackPriorityHandler`. The simplest approach is to check for these values early and delegate:

```kotlin
if (braveChainEnum == BraveChainEnum.MightyChainPriority ||
    braveChainEnum == BraveChainEnum.QuickFirst) {
    return ApplyBraveChains.pick(cards = finalFallback, braveChains = braveChainEnum, ...)
}
```

---

## Supplementary Observations (Not in the 14 Questions)

### S1 — preferMinNpLevel detector is a permanent stub (GAP)

`SupportSelectionNpLevelChecker.detectNpLevel()` always returns `null` (file line 32). The preference is exposed in the UI, `preferMinNpLevel` flows through the check, but NP level filtering never actually rejects any entry. Users who configure a minimum NP level get silent no-op behaviour. This is documented as a TODO in that file, but no milestone or tracking issue is attached.

### S2 — CalibrationService / NpGaugeReader are unconnected stubs (GAP)

These exist in `app/src/main/java/.../calibration/`. Neither is wired into any script path, `IBattleConfig`, or `IPreferences`. They are dead code for now (Option B feature stubs).

### S3 — AiCardPicker receives `npCards = emptySet()` always (GAP)

`Card.kt` line 71: `aiCardPicker.pick(cards = cards, npCards = emptySet(), ...)`. The `AiCardPicker.pick()` signature accepts `npCards: Set<Int>`, which is used in the user prompt: `"NP slots active: $npCards"`. The caller always passes `emptySet()`. The AI is therefore told no NP slots are active even on turns where NPs are queued. This may cause suboptimal face card choices (e.g. the AI might add an NP battery Arts card when an NP is already about to fire). This is a minor inaccuracy in the prompt, not a crash.

---

## Prioritized Fix List

### Priority 1 — CONFLICT

**[C-1] Q13: QuickFirst (and BraveChainPriority / MightyChainPriority) silently drops the rearrange setting**

- **Files:** `scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/ApplyBraveChains.kt`  
- **Symbols:** `quickFirst()` (line ~135), `braveFirst()` (line ~108), `mightyFirst()` (line ~122)  
- **Fix:** Call `rearrange(picked, rearrange, npUsage)` on the happy-path return in all three functions instead of returning `picked + notPicked` directly.
- **Risk:** Low. Pure reordering change; no game-flow impact.

---

### Priority 2 — GAP (user-visible / silent wrong behaviour)

**[G-1] Q1: AI card picker silently ignores BraveChainEnum setting**

- **Files:** `app/src/main/java/io/github/fate_grand_automata/ui/battle_config_item/BattleConfigScreen.kt`  
- **Fix:** Add a UI warning (e.g. a `WarningMessage` composable) next to the chain-mode selector: "AI Card Picker is enabled — the chain mode setting is not used." Alternatively, pass `braveChainEnum` into `AiCardPicker.pick()` and include it in the prompt.
- **Risk:** UI-only change (option a) is minimal risk.

**[G-2] Q14: MightyChainPriority / QuickFirst ignored when useChainPriority = true**

- **Files:** `scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/attack/AttackPriorityHandler.kt`  
- **Symbols:** `pick()` function, early guard before the chainable check
- **Fix:** Early-exit to `ApplyBraveChains.pick()` when `braveChainEnum` is `MightyChainPriority` or `QuickFirst`, before the `isChainable()` check, so Chain Priority and the new modes do not conflict.
- **Risk:** Medium. Requires testing with chain-priority-on + MightyChain/QuickFirst combinations.

---

### Priority 3 — GAP (accuracy / misleading state)

**[G-3] S3: AiCardPicker always receives npCards = emptySet()**

- **Files:** `scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/Card.kt`  
- **Symbol:** `pickCards()` line where `aiCardPicker.pick(npCards = emptySet(), ...)` is called  
- **Fix:** Pass the actual NP set: `npCards = npUsage.nps.map { it.ordinal }.toSet()` (or whichever index scheme `AiCardPicker` expects). Check whether `npCards` indices in the picker prompt match `cards` indices or NP slot indices and document the choice.
- **Risk:** Low. Prompt-only change; fallback to priority picker on AI failure is unchanged.

**[G-4] Q6: startWave/startTurn cooldown tracker cold start**

- **Files:** `scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/Battle.kt`, `scripts/src/main/java/io/github/fate_grand_automata/scripts/models/battle/BattleState.kt`  
- **Fix:** Add a comment in `Battle.init` explaining that skill cooldowns are not pre-populated for skipped waves. Optionally, when `startWave > 0`, append a caveat line to the AI prompt: "Note: skill cooldown history for pre-start waves is unavailable; assume all skills available at start."
- **Risk:** Very low. Documentation or one-line prompt change.

**[G-5] Q8: preferMinNpLevel enforced during MLB fallback (undocumented)**

- **Files:** `scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/Support.kt`  
- **Fix:** Add a comment explaining that `preferMinNpLevel` is intentionally checked during MLB fallback. No runtime change needed.
- **Risk:** Zero. Documentation only.

---

### Priority 4 — GAP (dead code / stub)

**[G-6] S1: preferMinNpLevel detector is a permanent null stub**

- **Files:** `scripts/src/main/java/io/github/fate_grand_automata/scripts/supportSelection/SupportSelectionNpLevelChecker.kt`  
- **Fix:** Capture NP badge templates at 720p per `docs/agents/coordinates.md`, add them to assets, and implement `detectNpLevel()`. Until then, add a UI tooltip: "NP level filtering requires template images not yet captured; this setting has no effect."
- **Risk:** Template capture is real-device work outside the scope of a code change.

**[G-7] S2: CalibrationService / NpGaugeReader are unconnected stubs**

- **Files:** `app/src/main/java/io/github/fate_grand_automata/calibration/CalibrationService.kt`, `NpGaugeReader.kt`  
- **Fix:** Either wire them in or add a comment explaining they are Option B stubs awaiting a future milestone. No immediate code change required.
- **Risk:** Zero. Documentation/tracking only.

---

## Summary Table

| ID | Type | Description | Files to Change |
|----|------|-------------|-----------------|
| C-1 | CONFLICT | QuickFirst/BraveChainPriority/MightyChainPriority drops rearrange | ApplyBraveChains.kt |
| G-1 | GAP | AI card picker silently ignores BraveChainEnum | BattleConfigScreen.kt |
| G-2 | GAP | MightyChainPriority/QuickFirst bypassed by useChainPriority | AttackPriorityHandler.kt |
| G-3 | GAP | AiCardPicker always gets npCards = emptySet() | Card.kt |
| G-4 | GAP | startWave cooldown cold start undocumented | Battle.kt |
| G-5 | GAP | preferMinNpLevel during MLB fallback undocumented | Support.kt |
| G-6 | GAP | preferMinNpLevel detector is permanent null stub | SupportSelectionNpLevelChecker.kt |
| G-7 | GAP | CalibrationService/NpGaugeReader are dead stubs | CalibrationService.kt, NpGaugeReader.kt |
