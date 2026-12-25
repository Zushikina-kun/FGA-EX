# Review — v3094-ex.7.5

## Evidence summary

| Check | Result |
|---|---|
| Tag `v3094-ex.7.5` | ✅ present, pushed (HEAD on master) |
| `:scripts:compileKotlin` | ✅ BUILD SUCCESSFUL (commit record) |
| `:app:compileDebugKotlin` | ✅ BUILD SUCCESSFUL (commit record) |
| `:scripts:test` | ✅ 365 tests, 34 failures — all pre-existing ColorChainTest/MightyChainTest |
| `spotlessApply` | ✅ BUILD SUCCESSFUL (commit record) |

## Code review

### Task 1 — `filterUnchargedNps` on AI planner NPs (`Battle.kt`)

`NPUsage.filterUnchargedNps(npGauges)` is correctly called after `npGaugeTracker.readAll()` in the EX-on path only (lines 300–304). `NP_GAUGE_FIRE_THRESHOLD = 100` is defined in the companion object. Conservative null-pass-through is correct (`gauge == null || gauge >= threshold`). `gatedNpUsage` is passed to `card.clickCommandCards` and also used for `TurnRecord`. ✅

An overload `AutoSkillCommand.filterUnchargedNps(npGauges)` is defined (line 363) but never called. It is dead code. If it were called it would also only inspect `this[0, 0]` and miss NPs in commands with multiple waves or turns. The dead code does not cause a runtime failure but should be noted.

### Task 2 — NP gauge gate on spam NPs (`Card.kt`)

The gauge check is added inside the `spamNps` getter (lines 53–55). `NP_GAUGE_FIRE_THRESHOLD = 100` defined in companion. Conservative null-pass-through is correct. ✅

**BLOCKER — gauge gate runs on EX-off path.**  
`spamNps` has no `useExFeatures` guard. `clickCommandCards` is called on the EX-off path (Battle.kt line ~195) and immediately reads `spamNpsSnapshot = spamNps` (Card.kt line 198). For any user who has NP spam configured (`SpamEnum.Spam` or `SpamEnum.Danger`), `npGaugeTracker.readGauge(servantSlot)` is now called, and a non-null return value below 100 will suppress that spam NP — behaviour that did not exist before this commit. The stated verification requirement is "EX-off path is untouched"; this violates it.

**Correction:** add `if (!prefs.useExFeatures) return@mapNotNull np` immediately before the gauge read inside the `if` block in `spamNps`, or move the entire gauge block to the EX-on code path.

### Task 3 — Turn-of-wave gate (`SpamConfig.kt`, `SkillSpam.kt`, `Card.kt`)

`turns: Set<Int> = emptySet()` added to both `SkillSpamConfig` and `NpSpamConfig` with the semantics `empty = all turns`. ✅ Default is `emptySet()` so existing serialized configs read back unchanged. ✅

`SkillSpam.spamSkills()` gate: `(skillSpamConfig.turns.isEmpty() || (state.turn + 1) in skillSpamConfig.turns)`. Turn indexing is consistent with the `waves` gate (`state.turn + 1` matching 1-indexed turn sets). ✅

`SkillSpam.spamSkills()` has no `useExFeatures` guard. The turns gate therefore runs on EX-off too. Because `turns = emptySet()` by default and no UI is yet wired to populate it, the default behavior on EX-off is preserved. This is not a blocker in the current release, but it is a latent departure from the "EX-off path is untouched" principle: once turns are configurable via UI, the gate will fire on EX-off unless a guard is added.

The same applies to `Card.spamNps` turns check on EX-off; default `emptySet()` preserves existing behavior.

### Task 4 — Move gauge reads post-attack (`Battle.kt`)

`npGaugeTracker.readAll()` and `ScriptLog.NpGaugeReading` are now after `clickAttack()` in the EX-on path. `emptyMap()` is passed to the AI planner. EX-off path is not touched for this change. ✅

### EX-off isolation overall

The EX-off branch in `Battle.performBattle()` (lines ~167–218) is structurally unchanged — no new code was inserted into it. The behavioral change comes from `Card.spamNps` being modified without an EX guard. The turns check (default-empty) is safe; the gauge read is not.

## Verdict

**CHANGES_REQUESTED** — one blocker remains.

### Blocker B1

**File:** `scripts/src/main/java/io/github/fate_grand_automata/scripts/modules/Card.kt`, lines 53–55  
**Trigger path:** `useExFeatures = false` → `Battle.performBattle()` EX-off branch → `card.clickCommandCards()` → `spamNps` getter → `npGaugeTracker.readGauge(servantSlot)` for any servant with `npSpamConfig.spam != SpamEnum.None`  
**Consequence:** Spam NPs are silently dropped on the EX-off path when the gauge tracker returns a non-null value below 100. Stock FGA (EX-off) spam behaviour changes without user consent.  
**Correction:**

```kotlin
// Inside spamNps getter, immediately before the gauge read:
if (!prefs.useExFeatures) return@mapNotNull np
val gauge = npGaugeTracker.readGauge(servantSlot)
if (gauge != null && gauge < NP_GAUGE_FIRE_THRESHOLD) return@mapNotNull null
```
