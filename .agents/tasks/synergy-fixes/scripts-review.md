# Chain priority and AI card picker fixes

This change repairs three independent bugs in the face-card selection pipeline and adds two documentation comments. `ApplyBraveChains` previously skipped the `rearrange()` call in `braveFirst`, `mightyFirst`, and `quickFirst`, so the rearrange preference had no effect in those modes. `Card.pickCards` routed `MightyChainPriority` and `QuickFirst` through `AttackPriorityHandler` when `useChainPriority` was on, but that handler has no logic for either mode, causing silent fallback to wrong behavior. The AI card picker was always told zero NPs were active, breaking overcharge-aware card hints. All four commits record passing test runs for `ChainPriorityTest`, `DpsNpLastTest`, and `compileDebugKotlin`.

**Watch for:** The G-2 tests for `MightyChainPriority`/`QuickFirst` with `useChainPriority` call `ApplyBraveChains.pick()` directly and do not exercise the routing condition in `Card.kt` — the 6-line delegation block has no test coverage (confirmed gap, not a blocker).

**Verdict**: APPROVED

---

## High-level view

The `rearrange()` fix in `ApplyBraveChains` is a pure insertion: each of the three private functions now threads its assembled card list through `rearrange()` before constructing the `notPicked` remainder, matching the existing pattern in `withNp`. The `notPicked` computation uses set subtraction on the already-rearranged `picked` list, which is correct because `rearrange()` only reorders, never adds or removes cards.

The G-2 delegation in `Card.pickCards` activates only inside the `useChainPriority` block. `BraveChainPriority` is included in the check even though it was partially handled by `AttackPriorityHandler`'s brave-chain logic, because that handler picks any servant with three cards rather than the top-priority servant specifically. The fix makes all three modes consistently delegate to `ApplyBraveChains.pick()`, which already has the correct servant-priority-aware logic.

The NP set fix maps each active NP to a 0-based slot index (`FieldSlot.position - 1`) and the prompt renders those as letters A/B/C. The old code passed `emptySet()` unconditionally, so the AI never knew which servants were firing NPs. The fix applies only to the `useAiCardPicker` path; the main card-pick logic still uses `npUsageToUse` from the calling scope.

---

<details>
<summary>Issues (1)</summary>

1. **G-2 test coverage via delegation comment** — The two new `ChainPriority` tests named `mightyChainPriority_withChainPriority_allThreeTypesPresent` and `quickFirst_withChainPriority_quickCardIsFirst` test `ApplyBraveChains.pick()` directly; they do not exercise the `Card.pickCards` delegation path. The delegation in `Card.kt` (the `if (effectiveBraveChain == ...)` block) has no test coverage. This is a gap, not a blocker: the fix is a 6-line routing change and both sides of the delegation are individually tested, but a future regression in the routing condition itself would not be caught.

</details>

---

<details>
<summary>Details</summary>

### rearrange() threading in braveFirst, mightyFirst, quickFirst (C-1)

All three functions previously returned `picked + notPicked` where `picked` was the raw ordered slice. The fix passes `picked` through `rearrange()` first. The `notPicked` remainder is computed as `cards - picked` after the rearrange call; because `rearrange()` only reorders, never adds or removes cards, the subtraction remains correct.

### G-2 delegation: MightyChainPriority and QuickFirst bypass AttackPriorityHandler

Inside the `useChainPriority` block in `pickCards`, the new code reads `effectiveBraveChain` once and checks it against `MightyChainPriority`, `QuickFirst`, and `BraveChainPriority` before dispatching. When any of those match, it returns from `ApplyBraveChains.pick()` directly. The `cardsOrderedByPriority` list passed to `ApplyBraveChains` is the servant-priority-sorted order, so the top-priority servant drives brave chain selection — the documented intent.

`BraveChainPriority` is also in the check. The commit message explains that `AttackPriorityHandler`'s brave-chain logic picks any servant with three cards, not the top-priority servant. Including `BraveChainPriority` in the delegation closes that existing divergence.

The two tests for this task (`mightyChainPriority_withChainPriority_allThreeTypesPresent`, `quickFirst_withChainPriority_quickCardIsFirst`) call `ApplyBraveChains.pick()` directly. They verify the underlying logic is correct but do not cover the routing condition in `Card.kt`. See the Issues section.

### NP set passed to AI card picker (G-3)

`npUsage.nps.map { it.toFieldSlot().position - 1 }.toSet()` replaces `emptySet()`. `FieldSlot.position` is 1-based (A=1, B=2, C=3), so subtracting 1 produces the 0-based index the prompt renders as `('A' + it).toString()`. The resulting string is `"NP slots active this turn: A, C."` rather than the previous raw set notation.

### Test coverage for C-1 and G-2 (Unit tests task)

`quickFirst_withRearrange_rearrangeAlsoApplies` asserts both the rearranged and non-rearranged result for the same input, making the before/after comparison explicit rather than relying on implementation knowledge. `mightyChainPriority_withChainPriority_allThreeTypesPresent` and `quickFirst_withChainPriority_quickCardIsFirst` cover the `ApplyBraveChains` logic that the `Card.kt` delegation calls. All three test names required by the task are present in the file.

</details>

---

<details>
<summary>File map</summary>

- `ApplyBraveChains.kt` — Added `rearrange()` call in `braveFirst`, `mightyFirst`, and `quickFirst` happy paths (C-1).
- `Card.kt` — Added early-return delegation to `ApplyBraveChains.pick()` for `MightyChainPriority`/`QuickFirst`/`BraveChainPriority` when chain priority is enabled (G-2); fixed `npCards` passed to AI picker from `emptySet()` to actual NP slot indices (G-3).
- `Battle.kt` — Added cooldown cold-start comment in `init` block (G-4).
- `Support.kt` — Added `preferMinNpLevel` enforcement comment in MLB fallback block (G-5).
- `AiCardPicker.kt` — Updated prompt rendering of `npCards` from raw set to slot letters A/B/C (G-3).
- `ChainPriorityTest.kt` — Added three new test cases: `quickFirst_withRearrange_rearrangeAlsoApplies`, `mightyChainPriority_withChainPriority_allThreeTypesPresent`, `quickFirst_withChainPriority_quickCardIsFirst`.

Full diff: `git -C c:\xampp\htdocs\FGA-EX\.worktrees\synergy-fixes diff master...HEAD`

</details>
