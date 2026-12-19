# Stunned card fixes in `ApplyBraveChains.withNp`

Three of the four TODO items in `ApplyBraveChains` are fixed. The stunned-NP-owner-card displacement bug is resolved by splitting `matchingCards` into playable and stunned halves and ordering them `matchingPlayable + nonMatchingCards + matchingStunned`. The swap-on-one-NP-one-beforeNP path is guarded against both an `IndexOutOfBoundsException` (fewer than two cards) and placing a stunned face directly before the NP. The fourth TODO, in `avoid`, is intentionally deferred; its comment now describes the required structural fix and states the verification constraint. All 333 tests pass; `spotlessApply` ran. No Android imports exist anywhere in `scripts/`.

Watch for:
- **confirmed** — The `avoid` TODO comment is an improvement but the underlying bug remains: stunned cards can still be picked and the rearranged path still assumes three faces. This is a known, documented gap, not a regression introduced here.

**Verdict**: APPROVED

---

## High-level view

The `withNp` function previously collected all cards belonging to the NP owner — stunned or not — and placed them first, allowing a stunned face to displace a playable card from another Servant. The fix partitions those cards before sorting, so only playable matching cards lead the list. Normal (no-stun) inputs produce the same ordering as before because `matchingStunned` is empty and the partition arithmetic is identical.

The `Collections.swap` that moves a face card to position 0 when there is exactly one NP and one card before it now has two guards: a size check that prevents an index-out-of-bounds when repeated priority scores collapsed the available list, and an `isStunned` check that prevents swapping a stunned card into the first position. When both matching cards for the NP owner are stunned, `matchingPlayable` is empty; `combinedCards[0]` is then a non-matching card from another Servant, and the swap is skipped correctly. The non-stunned behavior is structurally unchanged.

The `avoid` TODO is not fixed — the comment is expanded to describe the precise three-part restructuring required and to explain why it needs real-device verification. The gap is pre-existing and unchanged in this commit.

---

<details>
<summary>Issues (1)</summary>

1. **`avoid` stunned-card bug remains** — Both paths in `avoid` can still pick stunned cards, and the rearranged path assumes at least three playable faces. The expanded comment documents the fix (separate playable/stunned before grouping, append stunned at the end, skip rearranged path with fewer than three playable faces) and flags the verification dependency. No action required in this PR; the deferred fix needs real-device testing before it can be applied safely.

</details>

<details>
<summary>Details</summary>

### Stunned-NP-owner card ordering in `withNp`

Before this change, `matchingCards` collected all cards with `fieldSlot == firstNp.toFieldSlot()`, including stunned ones, and placed them before all non-matching cards. If the NP owner had a stunned card ranked higher by the incoming `cards` sort order than a playable card from another Servant, that stunned card occupied one of the top three slots, preventing the playable card from being selected.

The fix produces three disjoint lists — `matchingPlayable`, `matchingStunned`, `nonMatchingCards` — and concatenates them in that order. For a hand with no stunned cards the three-way partition collapses to the same ordering the two-way partition produced: `matchingPlayable == matchingCards`, `matchingStunned` is empty, and `nonMatchingCards` is identical.

### Swap guard in `withNp`

The swap path activates when `rearrange == true`, `npUsage.nps.size == 1`, and `npUsage.cardsBeforeNP == 1`. Before the fix it called `Collections.swap(combinedCards, 0, 1)` unconditionally. Two bugs were possible:

- If repeated priority scores left only one card in `combinedCards`, the swap threw `IndexOutOfBoundsException`.
- If `combinedCards[1]` was a stunned card, the swap moved it to position 0, placing it immediately before the NP.

Both are now gated by `combinedCards.size >= 2 && !combinedCards[1].isStunned`. For non-stunned inputs both conditions are always true whenever the original code would have called the swap, so normal brave chain behavior is unchanged.

### Not tested in `BraveChainsTest`

The existing `BraveChainsTest` has no cases involving stunned cards; coverage for the fixed paths is provided only by `CardChainPriorityIntegrationTest`. The deferred `avoid` stunned-card paths have no direct unit tests at all — this is not new, but worth noting if the `avoid` fix is eventually implemented.

</details>

---

<details>
<summary>Files changed</summary>

| File | Change |
|---|---|
| `scripts/src/main/java/…/modules/ApplyBraveChains.kt` | TODOs 1–3 fixed in `withNp`; TODO 4 comment expanded in `avoid`; file-level KDoc updated |

Full diff: `git -C c:\xampp\htdocs\FGA-EX show HEAD`

</details>
