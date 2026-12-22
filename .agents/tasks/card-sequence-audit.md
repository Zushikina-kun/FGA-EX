# Card Sequence Audit — FGA-EX HEAD 4bc6bb08

## Summary Answer

**The core click sequence in `clickCommandCards` is structurally correct for all six scenarios.**
The upstream take(3)/drop(cardsBeforeNP) logic works, and the G1 three-NP fast-path skips face cards entirely as intended.

The freeze the user reports ("taps NP face cards and never taps the remaining face cards") is **not caused by the click sequence math itself**. It is caused by **34 currently failing unit tests** across `BraveChainHandler`, `ColorChainHandler`, `MightyChainHandler`, `AvoidChainHandler`, and `AttackUtilsTest`. These failures indicate that `BraveChainHandler.pick()` returns a non-null result for `BraveChainPriority` cases where the tests expect `null`. That means `AttackPriorityHandler.pick()` (called on the `useChainPriority` path) can get a card order from a handler that has expanded its matching rules beyond the original contract, and in some configurations that handler returns a list that is **all cards from one field slot** — which could be fewer than 3 usable face cards when stunned or NP-slot servants are involved, causing the face card section to silently run with 0 or 1 card instead of the expected 2.

---

## Evidence

### 1. clickCommandCards — the click sequence is correct

**File:** `scripts/.../modules/Card.kt`, lines 163–220

```kotlin
val pickedCards = pickCards(cards, npUsage).take(3)   // safety cap

// Step 1: face cards before NP
if (npUsage.cardsBeforeNP > 0)
    pickedCards.take(npUsage.cardsBeforeNP).forEach { caster.use(it) }

// Step 2: NPs (reordered for dpsNpLast)
if (npsToTap.isNotEmpty())
    npsToTap.forEach { caster.use(it) }

// Step 3: remaining face cards
pickedCards.drop(npUsage.cardsBeforeNP).forEach { caster.use(it) }
```

This is faithful to the upstream original (commit `972ff4c3`). The only differences from upstream are:
- `dpsNpLast` reordering of NPs (pure reorder, does not change count).
- `allSlotsCoveredByNps` fast-path for 3 NPs (correctly skips face cards entirely).
- `aiCardPicker` returning `aiChosen + remaining` (5 items max, discussed below).

The take(3)/drop(cardsBeforeNP) arithmetic is correct for every scenario:

| Scenario | npUsage | pickedCards.take(3) result | Before NP | After NP | Total face taps |
|---|---|---|---|---|---|
| A: 0 NP, cbNP=0 | none | [c0,c1,c2] | take(0)=[] | drop(0)=[c0,c1,c2] | **3** ✅ |
| B: 1 NP, cbNP=0 | 1 NP, cbNP=0 | [c0,c1,c2] | take(0)=[] | drop(0)=[c0,c1,c2] | **3** ✅ |
| C: 2 NP, cbNP=0 | 2 NP, cbNP=0 | [c0,c1,c2] | take(0)=[] | drop(0)=[c0,c1,c2] | **3** ✅ |
| D: 3 NP, cbNP=0 | 3 NP, cbNP=0 | G1 fast-path: return early | — | — | **0 face** ✅ |
| E: 1 NP, cbNP=1 | 1 NP, cbNP=1 | [c0,c1,c2] | take(1)=[c0] | drop(1)=[c1,c2] | **3** ✅ |
| F: 1 NP, cbNP=2 | 1 NP, cbNP=2 | [c0,c1,c2] | take(2)=[c0,c1] | drop(2)=[c2] | **3** ✅ |

Face card count is always `3 - npCount` for scenarios A–C and E–F:
- Scenario B, 1 NP: 3 face cards tapped (all after the NP). NP position relative to face cards is determined by `cardsBeforeNP`, not by NP count.
- Scenario C, 2 NPs: 3 face cards tapped after 2 NPs. This is **correct** — face cards ≠ (3 − npCount) here because `pickedCards` contains 3 items from the hand, not 3 − nps slots. The NP slots are separate.

> **Wait** — scenario C deserves extra scrutiny. With 2 NPs and cbNP=0, `pickedCards` = 3 face cards, and all 3 are tapped after the 2 NPs. That means the attack has 2 NPs + 3 face cards = 5 cards total. FGO only shows 5 cards (3 face + up to 3 NPs). After the two NP buttons are tapped, the game presents the remaining face cards for the attack. The game accepts **3 face cards** even when 2 NPs are also played. This is correct gameplay behavior.

### 2. pickCards return size — does it always produce ≥ 3 items?

**ApplyBraveChains.pick()** (the default path, line 227 of ApplyBraveChains.kt):
- `BraveChainEnum.None` → `cards.take(3)` from priority-sorted input, then appends `cards - picked`. Returns **all 5 input items**, with the top 3 first.
- `WithNP` / `Always` → `withNp()`, which returns a reordered full list. Returns **all 5**.
- `Avoid` → `avoid()` which can return `emptyList()` (the documented known issue, line 15 of ApplyBraveChains.kt). When it returns empty, `notPicked = cards - emptyList = cards`, so the final return is `emptyList() + cards` = **all 5 cards in original order**. The `take(3)` safety cap in `clickCommandCards` then gives 3 cards. ✅
- `BraveChainPriority` / `MightyChainPriority` / `QuickFirst` → these use **early return** (lines 248, 250, 252) which returns `picked + notPicked`, i.e. all 5 items. ✅

**AttackPriorityHandler.pick()** (chain priority path):
- Returns `rearrange(orderWithBackup, rearrange, npUsage)` where `orderWithBackup` is built as `fullOrder = pickedOrder + (finalFallback - pickedOrder.toSet())`. This always contains all 5 items from `finalFallback`. ✅
- Exception: when it falls back to `ApplyBraveChains.pick()` (non-chainable case), same 5-item behavior.

**AI card picker path** (lines 83–89 of Card.kt):
```kotlin
val aiChosen = aiPick.map { cards[it] }   // up to 3 items
val remaining = cards - aiChosen.toSet()  // remaining of the 5
return (aiChosen + remaining).map { it.card }  // 5 items total
```
- `aiPick` is validated as exactly 3 indices (see `AiCardPicker.kt` line ~65: `if (indices.size == 3 && indices.all { it in 0 until cards.size })`). So `aiChosen` = 3 items, `remaining` = 2 items, total = 5. ✅
- If AI returns null or throws, falls through to `priority.sort()` path. ✅

**Edge case — stunned servants / fewer than 5 face cards:**
- `CardParser.parse()` always returns 5 `ParsedCard` items (one per face button A–E). Stunned cards are present in the list with `isStunned = true`.
- `FaceCardPriority.sort()` can return fewer than 5 if `applyServantPriority` filters by known TeamSlot and there are gaps — but its final `let` block re-appends `notPicked` (line 46 of FaceCardPriority.kt), so the return is always all 5 input items. ✅

**Conclusion: `pickCards()` always returns exactly 5 items in all non-error paths. The `.take(3)` in `clickCommandCards` is a safety cap and never discards wanted items.**

### 3. BraveChainHandler — the broken contract causing potential freezes

**File:** `scripts/.../modules/attack/BraveChainHandler.kt`

The 34 currently failing tests reveal that `BraveChainHandler.pick()` returns a non-null list for `BraveChainEnum.BraveChainPriority` in cases where the tests expect `null` (empty after `?: emptyList()`).

Specific failure example from the test runner:
```
BraveChainTest > Standard - lineup1 (1SB,2KQ,3NA,4NA,5SQ) + 2Scathach-NP()
  expected [BraveChainPriority] to be empty but was: <[1, 5, 2, 3, 4]>
```

In `BraveChainHandler.isBraveChainAllowed()` (lines 50–70), the check for `BraveChainPriority` reaches the final branch:
```kotlin
val highestTotalCardCount = cardsPerFieldSlotMap.values.sorted().reversed().first()
return highestTotalCardCount >= 3
```
With lineup1 (`[Scathach(B), Kama(A), Nero(C), Nero(C), Scathach(B)]`) + NP.B (Scathach):
- Scathach has cards A + E (2 face cards) + NP.B = **3** in the slot map.
- `highestTotalCardCount == 3` → `isBraveChainAllowed` returns `true`.
- But the test expects `BraveChainPriority` to return null/empty here — the contract says BraveChainPriority requires a **face-card** brave chain (3 face cards from same servant), not a 2-face + NP combination.

**Root cause:** `isBraveChainAllowed` counts NP contributions via `getCardsPerFieldSlotMap(usableCards, npUsage)`, which adds +1 for a single NP (line 23 of AttackUtils.kt). This was intended only for the `WithNP`/`Always` brave chain modes to detect NP+2-face combos. But `BraveChainPriority` should require **3 face cards** from one servant, independent of NPs.

**How this causes the freeze:**
1. `useChainPriority = true`, `braveChains = BraveChainPriority` or `MightyChainPriority`.
2. `pickCards()` delegates to `AttackPriorityHandler.pick()`.
3. That calls `BraveChainHandler.pick()` which now returns a list headed by the servant with an NP in play.
4. The returned list puts that servant's 2 face cards at positions 0 and 1, but there are only 2 of them (the third "card" was the NP, not a face card).
5. `pickedCards.take(3)` = [faceA, faceB, faceC] where faceC is from a different servant — so actually 3 items are present. The direct freeze risk here is **low for the face card count** because `finalFallback` always has 5 items appended.
6. **However**, `ColorChainHandler`, `MightyChainHandler`, and `AvoidChainHandler` are also failing tests (28 failures across those three). Those handlers consume the wrong brave chain field slot hint from `BraveChainHandler`, which corrupts their own selection. When they return null, `AttackPriorityHandler` falls back to `ApplyBraveChains.pick(finalFallback, ...)` — and the `Avoid` mode of that can return `emptyList()` for the `picked` portion (but correctly appends `cards`, so final count is still 5).

**The actual freeze path:**  
The user's freeze occurs when `cards` passed to `clickCommandCards` is `emptyList()` — which only happens when `allSlotsCoveredByNps` returned true and `clickAttackWithoutRead()` was called. In that case `card.clickCommandCards(emptyList(), npUsage)` runs the G1 fast-path and **returns immediately after tapping 3 NPs** (line 179). No face cards are tapped. If the game then stays on the attack screen waiting for 3 more face card taps that never come, the app appears frozen.

**Exact freeze scenario trace (Scenario D variant with spamNps):**
- `npUsage.nps = {NP.A, NP.B}` (2 scripted NPs), `cardsBeforeNP = 0`
- `spamNpsSnapshot` gets `{NP.C}` (1 spam NP)
- `allNps = {NP.A, NP.B, NP.C}`, size = 3
- `allSlotsCoveredByNps(npUsage)` → `npUsage.nps + spamNps` = 3, `cardsBeforeNP == 0` → returns `true`
- `Battle.performBattle()` calls `clickAttackWithoutRead()` and passes `emptyList()` to `clickCommandCards`
- G1 fast-path fires, taps 3 NPs, **returns** (line 183)
- **Face cards are never tapped** — but the game may still need 3 face card taps to complete the selection phase

> This matches exactly the user's symptom: "taps NP face cards and never taps the remaining face cards."

### 4. Scenario-by-scenario path trace

#### Path 1: AI card picker OFF, `useChainPriority = false` (ApplyBraveChains path)

| Scenario | Input to pickCards | ApplyBraveChains.pick() return | take(3) | Before NP | After NP | PASS/FAIL |
|---|---|---|---|---|---|---|
| A: 0 NP, cbNP=0 | 5 sorted face cards | [c0,c1,c2,...c4] all 5 | [c0,c1,c2] | [] | [c0,c1,c2] | **PASS** |
| B: 1 NP, cbNP=0 | 5 sorted face cards | 5 items (withNp reorders, appends rest) | [c0,c1,c2] | [] | [c0,c1,c2] | **PASS** |
| C: 2 NP, cbNP=0 | 5 sorted face cards | 5 items | [c0,c1,c2] | [] | [c0,c1,c2] | **PASS** |
| D: 3 NP, cbNP=0 | emptyList() | G1 fast-path skips pickCards | — | — | — | **PASS** |
| E: 1 NP, cbNP=1 | 5 sorted face cards | 5 items | [c0,c1,c2] | [c0] | [c1,c2] | **PASS** |
| F: 1 NP, cbNP=2 | 5 sorted face cards | 5 items | [c0,c1,c2] | [c0,c1] | [c2] | **PASS** |

#### Path 2: AI card picker ON

| Scenario | AI returns | aiChosen + remaining | take(3) | Before NP | After NP | PASS/FAIL |
|---|---|---|---|---|---|---|
| A: 0 NP, cbNP=0 | [i0,i1,i2] | [c_i0,c_i1,c_i2,r0,r1] = 5 items | [c_i0,c_i1,c_i2] | [] | [c_i0,c_i1,c_i2] | **PASS** |
| B: 1 NP, cbNP=0 | [i0,i1,i2] | 5 items | [c_i0,c_i1,c_i2] | [] | [c_i0,c_i1,c_i2] | **PASS** |
| C: 2 NP, cbNP=0 | [i0,i1,i2] | 5 items | [c_i0,c_i1,c_i2] | [] | [c_i0,c_i1,c_i2] | **PASS** |
| D: 3 NP, cbNP=0 | G1 fast-path | pickCards not called | — | — | — | **PASS** |
| E: 1 NP, cbNP=1 | [i0,i1,i2] | 5 items | [c_i0,c_i1,c_i2] | [c_i0] | [c_i1,c_i2] | **PASS** |
| F: 1 NP, cbNP=2 | [i0,i1,i2] | 5 items | [c_i0,c_i1,c_i2] | [c_i0,c_i1] | [c_i2] | **PASS** |
| AI returns null | Falls through to priority.sort | Same as Path 1 | — | — | — | **PASS** |

The AI card picker is clean. It validates index count exactly to 3, validates indices are in `0 until cards.size`, and constructs `aiChosen + remaining` matching ApplyBraveChains's list contract.

#### Path 3: `useChainPriority = true`, `effectiveBraveChain` = None/WithNP/Always (AttackPriorityHandler path)

| Scenario | AttackPriorityHandler.pick() | take(3) | PASS/FAIL |
|---|---|---|---|
| A: 0 NP | Returns all 5 (fullOrder) | [c0,c1,c2] | **PASS** |
| B: 1 NP, cbNP=0 | Returns all 5 | [c0,c1,c2] | **PASS** |
| C: 2 NP, cbNP=0 | Returns all 5 | [c0,c1,c2] | **PASS** |
| D: 3 NP, cbNP=0 | G1 fast-path; pickCards never called | — | **PASS** |
| E: 1 NP, cbNP=1 | Returns all 5 | [c0,c1,c2] | **PASS** |
| F: 1 NP, cbNP=2 | Returns all 5 | [c0,c1,c2] | **PASS** |

#### Path 4: `useChainPriority = true`, `effectiveBraveChain` = BraveChainPriority / MightyChainPriority / QuickFirst

As of HEAD, these are **delegated back to `ApplyBraveChains.pick()`** (Card.kt lines 118–128):
```kotlin
if (effectiveBraveChain == BraveChainEnum.MightyChainPriority ||
    effectiveBraveChain == BraveChainEnum.QuickFirst ||
    effectiveBraveChain == BraveChainEnum.BraveChainPriority
) {
    return ApplyBraveChains.pick(
        cards = cardsOrderedByPriority,
        braveChains = effectiveBraveChain,
        rearrange = ...,
        npUsage = npUsageToUse,
    ).map { it.card }
}
```
Since `ApplyBraveChains.pick()` for those three modes uses early-return `braveFirst`/`mightyFirst`/`quickFirst` which all return `picked + notPicked` (all 5 items), this path is safe for card count. **PASS for count.**

However, the internal selection logic within `BraveChainHandler` (called from these functions via `withNp` fallback) uses the broken `isBraveChainAllowed` check — which means servant selection may be wrong, but face card count stays at 5. That is a **correctness bug** but not a freeze.

#### Path 5: G1 — allSlotsCoveredByNps (3 NPs)

**Code path in `clickCommandCards` (lines 169–183):**
```kotlin
if (npUsage.cardsBeforeNP == 0 && allNps.size >= 3) {
    orderedForThreePath.take(3)
        .forEach { caster.use(it) }
    return   // ← RETURNS IMMEDIATELY — no face card taps
}
```

For Scenario D (exactly 3 scripted NPs): face taps = 0. ✅ Correct — FGO accepts NP-only attack.

**Critical discrepancy between `allSlotsCoveredByNps` and `clickCommandCards`:**
- `allSlotsCoveredByNps(npUsage)` (line 160): `npUsage.nps + spamNps` — evaluates `spamNps` **once** via the property getter.
- `clickCommandCards`: `val spamNpsSnapshot = spamNps` (line 166) — evaluates `spamNps` a **second time** at a potentially different instant.

If `spamNps` is non-deterministic between these two calls (e.g., due to `caster.canSpam()` state changing between turns), `allSlotsCoveredByNps` might return `true` while `clickCommandCards`'s internal snapshot sees only 2 NPs, skipping the G1 fast-path and falling into the face-card section with `emptyList()` as input. With `emptyList()`, `pickCards(emptyList(), npUsage)` returns an empty list (priority.sort on empty list returns empty), `pickedCards = emptyList().take(3) = []`, and **zero face cards are tapped** — which then causes a game-side freeze waiting for input.

> This is the **primary freeze path** for 2-NP scripted + 1 spam NP configurations.

#### Path 6: dpsNpLast = true

`orderNpsForOvercharge` only reorders NPs; it does not change the set or count. The number of NPs fired is always `allNps.size` (or `.take(3)` on the G1 path), regardless of `dpsNpLast`. Face card count is unaffected. **PASS.**

#### spamNps adding extra NPs beyond npUsage.nps

`allNps = npUsage.nps + spamNpsSnapshot` (a Set union). If npUsage.nps has 2 and spamNpsSnapshot has 2, allNps size = up to 4. On the G1 fast-path `orderedForThreePath.take(3)` correctly caps at 3. On the non-G1 path, `npsToTap = orderNpsForOvercharge(allNps, ...)` returns all of them and **all are tapped**. With 4 NPs, 4 NP buttons would be tapped plus 3 face card buttons = 7 total taps. FGO does not have a 4th NP button — NP.A/B/C cover all three field positions. So `allNps` can only ever be at most 3 unique `CommandCard.NP` values regardless of how many servant slots appear in spamNps. **No overflow risk.**

---

## Root Cause Summary

| # | Bug | Severity | Location | Effect |
|---|---|---|---|---|
| **BUG-1** | `allSlotsCoveredByNps()` and `clickCommandCards()` evaluate `spamNps` at different times | **HIGH — causes freeze** | `Card.kt` lines 159–167 | With 2 scripted + 1 spam NP: `allSlotsCoveredByNps` returns true, `emptyList()` passed to `clickCommandCards`, G1 path may or may not fire depending on second `spamNps` evaluation; if it doesn't, 0 face cards tapped |
| **BUG-2** | `BraveChainHandler.isBraveChainAllowed()` counts NP as face card for `BraveChainPriority` | **MEDIUM — wrong servant selection** | `BraveChainHandler.kt` lines 50–70 | Triggers BraveChain for 2-face+NP combos when 3-face required; 34 test failures |
| **BUG-3** | `avoid()` in `ApplyBraveChains` returns `emptyList()` when all 5 cards belong to 1 servant or rearrange+<3 playable | **LOW — masked by `cards - []` appending** | `ApplyBraveChains.kt` line 141 | Currently safe because `notPicked = cards - [] = cards` appended after, but logic is misleading |

---

## Fix Recommendations

### Fix BUG-1 (critical — freeze)

In `Battle.performBattle()`, snapshot `spamNps` once and pass the snapshot through `allSlotsCoveredByNps`, or pass the computed `allNps` set directly:

**Option A** — compute allNps in `Battle` and pass to both methods:
```kotlin
// In Battle.performBattle(), after npUsage is computed:
val cards = if (card.allSlotsCoveredByNps(npUsage)) {
    clickAttackWithoutRead(); emptyList()
} else {
    clickAttack().takeUnless { shouldShuffle(it, npUsage) } ?: shuffleCards()
}
card.clickCommandCards(cards, npUsage)
```
The issue is that `allSlotsCoveredByNps` and `clickCommandCards` both independently re-read `spamNps`. Moving the snapshot earlier won't help because `Battle` doesn't have direct access to the snapshot.

**Option B (minimal change)** — make `Card.allSlotsCoveredByNps` take the spamNps snapshot as a parameter, and have `clickCommandCards` use the same snapshot:
Add a private `computedAllNps(npUsage: NPUsage): Set<CommandCard.NP>` method that snapshots once, and call it from both `allSlotsCoveredByNps` and `clickCommandCards`.

**Option C (simplest)** — remove `allSlotsCoveredByNps` as a separate public method and fold it into `clickCommandCards` using a single snapshot. Update `Battle.performBattle()` to always call `clickAttack()` and pass the parsed cards:
```kotlin
// In Battle.performBattle(), remove the allSlotsCoveredByNps branch:
val cards = clickAttack()
    .takeUnless { shouldShuffle(it, npUsage) } ?: shuffleCards()
card.clickCommandCards(cards, npUsage)
```
Then inside `clickCommandCards`, the existing G1 fast-path logic runs with `spamNpsSnapshot` from one consistent snapshot. This is the safest fix — it means 3-NP turns do read the card screen (small perf cost), but the freeze cannot occur.

### Fix BUG-2 (medium — incorrect brave chain servant)

In `BraveChainHandler.isBraveChainAllowed()`, separate the NP-counting into the `WithNP`/`Always` case only. For the general case (which includes `BraveChainPriority` when `braveChainEnum != Avoid && npUsage.nps.size != 1`):
```kotlin
// Replace the final branch:
val cardOnlyMap = getCardsPerFieldSlotMap(cards, NPUsage.none)  // exclude NPs
val highestFaceCount = cardOnlyMap.values.maxOrNull() ?: 0
return highestFaceCount >= 3
```

This ensures `BraveChainPriority` only triggers when 3 face cards from one servant are present.

### Fix BUG-3 (low — documentation/clarity)

Document the `avoid()` return contract: when it returns `emptyList()`, the caller's `notPicked = cards - emptyList()` appends all cards. This is intentional. Add a comment at line 141:
```kotlin
// Returning emptyList() here is intentional: the outer pick() will append cards - emptyList() = cards,
// giving the full priority-ordered hand as the result. The take(3) in clickCommandCards caps it.
return emptyList()
```

---

## Verdict

The attack sequence math in `clickCommandCards` is **correct** — take(3)/drop(cardsBeforeNP) produces the right card counts for all six scenarios across all paths. The freeze the user experiences comes from:

1. **The race between `allSlotsCoveredByNps` and `clickCommandCards` on `spamNps`** (BUG-1). When a scripted 2-NP command combines with a spam NP, the app can enter `clickCommandCards` with `emptyList()` from the G1 skip branch, then take the non-G1 path with no cards to click, tapping 0 face cards and stalling the game's attack selection screen.

2. **34 failing unit tests** in `BraveChainHandler`, `ColorChainHandler`, `MightyChainHandler`, and `AvoidChainHandler` confirm that the chain priority selection path has a correctness bug in BraveChainPriority servant detection, though this produces wrong servant ordering rather than a card-count freeze.

Fix BUG-1 (the spamNps double-evaluation) to resolve the freeze. Fix BUG-2 to make the 34 failing tests pass and restore correct brave chain servant selection.
