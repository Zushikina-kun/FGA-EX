# Review: chain-priority-modes (BraveChainPriority / MightyChainPriority / QuickFirst)

Branch: `feat/chain-priority-modes`  
Diff base: `master`  
Files changed (5): `BraveChainEnum.kt`, `ApplyBraveChains.kt`, `LocalizationExtensions.kt`, `localized.xml`, `ChainPriorityTest.kt`

---

## Requirement check

### R1 — BraveChainPriority only uses the highest-priority servant

`braveFirst()` reads `cards[0].servant` as `topServant`, filters to that servant's non-stunned cards, and picks only if the count is ≥ 3. No other servant is ever evaluated for a brave-chain opportunity. When fewer than 3 cards exist the method falls through to `withNp()`, which may reorder cards for NP synergy but still cannot produce a brave chain for a lower-priority servant. **Requirement satisfied.**

### R2 — MightyChainPriority picks one Q + one A + one B, highest-priority first; falls through on any missing type

`mightyFirst()` calls `firstOrNull` for each of the three types on the already-priority-sorted, stun-filtered list. The three selected cards are then re-sorted by their original index to preserve priority order. If any type returns null the method falls through to `withNp()`. **Requirement satisfied.**

### R3 — QuickFirst places the first (highest-priority) Quick card at position 0; falls through to rearrange if none

`quickFirst()` takes `cards.firstOrNull { it.type == Quick && !it.isStunned }`, prepends it, and fills positions 1–2 from the remaining sorted list. With no Quick card it calls `rearrange(cards.take(3), ...)`, which is the `BraveChainEnum.None` path. **Requirement satisfied.**

### R4 — scripts/ module remains pure JVM

No `import android.*` lines appear in any new or modified file under `scripts/`. The new test uses only `kotlin.test.Test`, `assertk`, and existing `scripts` model/enum types. **Requirement satisfied.**

### R5 — Strings added to values/localized.xml only

Six string entries are added to `app/src/main/res/values/localized.xml`. No `values-*` translated file is touched (confirmed by `git diff --name-only` showing no `values-*` path). **Requirement satisfied.**

### R6 — UI properly wires new enum values in the BraveChain selector

`Render.kt` populates the dialog from `BraveChainEnum.entries` (line 109), which automatically includes the new values. The only filter removes `Always` when chain priority is off; it does not exclude the new modes. `LocalizationExtensions.kt` has an exhaustive `when` expression covering all seven enum values, so each new entry maps to a string resource. `app:compileDebugKotlin` passed, confirming the `when` is exhaustive at compile time. **Requirement satisfied.**

### R7 — At least 6 unit tests covering the 6 specified scenarios

`ChainPriorityTest.kt` contains exactly 6 `@Test` methods:
1. `braveChainPriority_topServantHas3Cards_picksThem`
2. `braveChainPriority_topServantHas2Cards_doesNotPickLowerServantBrave`
3. `mightyChainPriority_allTypesPresent_picksOneOfEach`
4. `mightyChainPriority_missingBuster_fallsThrough`
5. `quickFirst_quickCardPresent_isFirstCard`
6. `quickFirst_noQuickCard_returnsSortedOrder`

All six passed per the recorded build output (`BUILD SUCCESSFUL, 6/6`). **Requirement satisfied.**

### R8 — Serialization safety

`BattleConfigCore.kt` serializes `BraveChainEnum` by name (`m.toString()` / `enumValueOf(m)`), with a `catch` that defaults to `BraveChainEnum.None` for unknown names. The new values are appended directly to the existing enum, which is correct for name-based storage (ordinal changes don't matter). **Requirement satisfied.**

---

## Logic trace — return-list sizes

All three new methods return a list that spans all 5 input cards (picked + notPicked). The helpers they call return either the full card list (`withNp`) or a 3-card slice (`rearrange`); the `cards - picked` complement ensures the total always equals the input size. No truncation or duplication was found.

## Observations (non-blocking)

Three `_summary` string resources are added (`p_brave_chain_priority_summary`, `p_mighty_chain_priority_summary`, `p_quick_first_summary`) but nothing in the current UI references them. They are unused but harmless dead strings — no behavioral impact.

---

## Build/test evidence

- `./gradlew :scripts:test --tests '*ChainPriorityTest'` — BUILD SUCCESSFUL, 6/6 passed
- `./gradlew :scripts:test` — BUILD SUCCESSFUL
- `./gradlew :app:compileDebugKotlin` — BUILD SUCCESSFUL

All recorded in the commit message; evidence is present and sufficient.

---

**Verdict: APPROVED**
