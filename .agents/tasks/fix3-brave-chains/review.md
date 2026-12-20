# Review: ApplyBraveChains avoid() stunned-card fix

Commit `cc77f8a6` — _fix: ApplyBraveChains avoid() handles stunned cards correctly_

## Evidence

**Build/test (from commit message):**
- `./gradlew spotlessApply` → BUILD SUCCESSFUL
- `./gradlew :scripts:test --tests '*ChainPriorityTest'` → BUILD SUCCESSFUL (all tests pass)

## Requirement verification

| Requirement | Met? | Evidence |
|---|---|---|
| Split `cards` into `playableCards` (not stunned) and `stunnedCards` before grouping | ✓ | Lines 82–83 |
| Use `playableCards` for `groupBy` and all selection logic | ✓ | Line 85 (`cardsGroupedByServant = playableCards.groupBy…`); lines 92, 101 |
| Append `stunnedCards` at end of every returned list | ✓ | Lines 109, 122, 130, 136 |
| Guard rearranged path with `playableCards.size >= 3` | ✓ | Line 88 (`rearrange && playableCards.size >= 3`) |
| `legacyAvoidBraveChains` receives `playableCards` | ✓ | Line 136 |

## Logic review

**`topGrouped` derivation:** `playableCards.take(3).groupBy { it.servant }` — satisfies the requirement exactly.

**`else if (!rearrange)` restructure:** When `rearrange=true` but `playableCards.size < 3`, neither branch executes and `avoid()` returns `emptyList()`. The `pick()` caller computes `cards - emptyList()` = `cards` and returns the full list as fallback. This is correct and consistent with pre-existing fallback behavior.

**`cardsGroupedByServant.size > 1` guard:** Derived from `playableCards`, so it correctly reflects only playable servants. When all playable cards belong to one servant (or there are no playable cards), the function falls through to `emptyList()` without entering either branch.

**`when(topGrouped.size) { 1 -> ... }` null path:** When `otherCard == null` (no other servant exists among `playableCards`), no return fires inside the `1 ->` case. Execution exits the `when`, exits the outer `if`, and returns `emptyList()` — the documented "fallback to default card picker" behavior. Unchanged from before and correct.

**`ParsedCard.isStunned`:** Confirmed present in the data class (`ParsedCard.kt`, default `false`). The filter expressions are type-correct.

## Findings

None.

## Verdict

APPROVED
