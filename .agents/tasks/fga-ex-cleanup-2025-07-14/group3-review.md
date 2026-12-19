# Re-add skillsUsed to TurnRecord

Skills cast during a battle turn are now captured and persisted alongside the existing NP and card data in `TurnRecord`. The feature spans two commits: the first adds `skillsUsedThisTurn()` to `SkillCooldownTracker`, wires it into `Battle.performBattle()`, extends `TurnRecord` / `TurnRecordEntry` with a `skillsUsed` field, and adds `computeCommonSkillsPerWave` to `ConfigLearningService`. The second commit fixes a denominator bug in `computeCommonSkillsPerWave` where the global run count was used instead of the per-wave run count, which under-counted skills on later waves whenever some runs never reached them.

Watch for: **confirmed** — `skillsUsedThisTurn()` returns tokens in `lastUsedTurn` insertion order across the full run, not cast order within the current turn. The serialized JSON token list will be non-deterministically ordered across runs for skills that share a first-use turn. Low impact for the learning use case but would break any exact-match comparison on the list.

**Verdict**: APPROVED

---

## High-level view

`skillsUsedThisTurn()` filters `lastUsedTurn` for entries whose recorded turn equals `turnCounter`. Since `nextTurn()` is called once per turn in `onTurnStarted()` and all skill recording happens between that call and `skillsUsedThisTurn()`, the filter reliably selects only the current turn's casts.

`TurnRecord` gains `skillsUsed: List<String>` with a default of `emptyList()`, keeping the data class backward-compatible with existing history records that predate this field. The same default is applied to `TurnRecordEntry` in the `app/` persistence layer. `BattleHistoryManager.record()` maps the field directly from `TurnRecord` to `TurnRecordEntry`.

`computeCommonSkillsPerWave` builds a per-wave frequency map over the most recent 20 runs and emits only tokens that appeared in ≥50% of runs at the first turn of each wave. The denominator fix in the second commit makes each wave's frequency independently computed against how many runs actually reached that wave, which is the correct denominator for multi-wave quests with early-failure runs.

The summary string emitted by `buildSummary` gains a `skills wave1:a@100%+d@80%,...` section, placed between the NP section and the anomaly rate. The section is omitted entirely when no skill clears the 50% threshold.

The `scripts/` module has no Android imports — confirmed by grep.

---

<details>
<summary>Issues (1)</summary>

1. **`skillsUsedThisTurn()` returns unordered results** — `lastUsedTurn` is a `mutableMapOf()` (insertion-ordered `LinkedHashMap`), so the returned list order is insertion order across the whole run, not the order skills were cast this turn. For deterministic test assertions the test uses `containsAll` (order-agnostic), which is correct, but callers that serialize the list to JSON will see non-deterministic ordering across runs. Low impact for learning, but worth noting if the token list is ever used for exact-match comparison.

</details>

---

<details>
<summary>Details</summary>

### Denominator fix in computeCommonSkillsPerWave

The original code divided each wave's skill count by `entries.size` (total runs). For a 3-wave quest where 10 of 20 runs never reached wave 3, a skill cast in every wave-3 run would appear at 50% (10/20) rather than 100% (10/10), potentially falling below the threshold. The fix tracks `waveRunCounts` by incrementing a per-wave counter for every run that produced a first-turn record for that wave. The fallback `?: 1` for a missing `waveRunCounts[wave]` entry is unreachable in practice since `waveSkillCounts` is only populated from the same loop that populates `waveRunCounts`, but is a safe guard.

### Test coverage

The added test calls `nextTurn()` to advance to turn 1, records 'a' and 'd' on the current turn, records 'b' on turn 0, and asserts that `skillsUsedThisTurn()` contains 'a' and 'd' but not 'b'. This covers the core filtering requirement and the cross-turn exclusion. What's not tested: behavior when `skillsUsedThisTurn()` is called at `turnCounter == 0` (before any `nextTurn()`), or when the same skill is recorded twice on the current turn (the method would return it once because a map stores one value per key).

</details>

---

<details>
<summary>File map</summary>

- `scripts/src/main/java/.../models/TurnRecord.kt` — adds `skillsUsed: List<String> = emptyList()` field
- `scripts/src/main/java/.../modules/SkillCooldownTracker.kt` — adds `skillsUsedThisTurn()` method
- `scripts/src/main/java/.../modules/Battle.kt` — captures `skillsUsedThisTurn()` and passes into `TurnRecord`
- `app/src/main/java/.../util/BattleHistoryManager.kt` — adds `skillsUsed` field to `TurnRecordEntry` and maps it in `record()`
- `app/src/main/java/.../learning/ConfigLearningService.kt` — adds `computeCommonSkillsPerWave`, fixes denominator, includes skill section in summary string
- `scripts/src/test/java/.../modules/SkillCooldownTrackerTest.kt` — adds `skillsUsedThisTurn returns tokens recorded on the current turn` test

Full diff: `git -C c:\xampp\htdocs\FGA-EX show b7053bbe` and `git -C c:\xampp\htdocs\FGA-EX show HEAD`

</details>
