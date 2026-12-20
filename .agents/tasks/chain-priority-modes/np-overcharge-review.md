# Review: DPS NP Last (Overcharge Ordering)

Branch: `feat/chain-priority-modes`  
Diff scope: `Card.kt`, `IBattleConfig.kt`, `prefs/`, `localized.xml`, `ui/battle_config_item/`, `scripts/src/test/`

---

## Requirement Checklist

### 1. `IBattleConfig.dpsNpLast: Boolean`
✅ Added at line 51 of `IBattleConfig.kt`, between `skipBattleIntro` and `startWave`. Correct type, correct position.

### 2. `BattleConfigCore`: `maker.bool("dps_np_last", false)`
✅ Added at `BattleConfigCore.kt:220`, default `false`. Key string `"dps_np_last"` matches convention.

### 3. `BattleConfig` delegate: `override val dpsNpLast by prefs.dpsNpLast`
✅ Present in `BattleConfig.kt` between `skipBattleIntro` and `startWave`. Delegation is correct (`by` on a `Pref<Boolean>`).

### 4. `Card.kt clickCommandCards()` reordering logic
Two call sites exist — the 3-NP early-exit path and the normal path. Both call `orderNpsForOvercharge()`.

**3-NP path (G1 optimization):**  
`orderedForThreePath.take(3)` fires the reordered NPs. The `.take(3)` is correct: `orderNpsForOvercharge` returns a `List` with up to `allNps.size` elements, and `allNps.size >= 3` is guaranteed by the guard. Logging uses `allNps` (the original `Set`) — consistent with the pre-change behavior.

**Normal path:**  
`orderedNps` replaces the previous `allNps` as the iteration target for step 2. Face cards before/after NP still use `pickedCards` from `pickCards()`. `allNps` is still used for the size check (`isNotEmpty()`) and the log — both correct.

**`orderNpsForOvercharge` function:**  
- Returns `allNps.toList()` unchanged when `!dpsNpLast || allNps.size < 2` — satisfies single-NP and disabled cases.  
- Determines `priorityEnabled` with `coerceIn` on the wave index — safe for out-of-range waves.  
- When priority is enabled: inverts the `deployed` map (`FieldSlot → TeamSlot` → `TeamSlot → FieldSlot`), then walks `servantPriority.atWave(waveIndex)` to get ordered FieldSlots.  
- When priority is disabled: falls back to `FieldSlot.list` (A, B, C) — FieldSlot.A is DPS by default, which matches the requirement.  
- `dpsNp` is identified as the first NP in that ordered list that is actually queued.  
- Output is `allNps.filter { it != dpsNp } + listOf(dpsNp)` — all other NPs first (preserving `Set` iteration order), DPS last. ✅

**`allNps` remains a `Set` throughout** (`npUsage.nps + spamNpsSnapshot` returns a `Set`); `orderNpsForOvercharge` accepts `Set<CommandCard.NP>` and returns `List<CommandCard.NP>`. ✅

### 5. List/Set distinction in tap order vs. logging
✅ Tap order uses the returned `List` from `orderNpsForOvercharge`. Logging passes the original `Set` (`allNps`) to `ScriptLog.ClickingNPs`, which accepts `Iterable<CommandCard.NP>`. No regression in log content.

### 6. String resources in `values/localized.xml` only
✅ `p_dps_np_last` and `p_dps_np_last_summary` added to `app/src/main/res/values/localized.xml`. No translated `values-*/` files touched. Diff confirms no other XML file was modified for these two strings.

### 7. UI `SwitchPreference` for `dpsNpLast`
✅ Added in `BattleConfigScreen.kt` inside the `CommandCard` composable, after `skipBattleIntro`, separated by `HorizontalDivider()`. `config` is `BattleConfigCore` and `config.dpsNpLast` is `Pref<Boolean>` — the `SwitchPreference` extension operates on `Pref<Boolean>`, identical pattern to `skipBattleIntro` on the line above.

### 8. Unit tests
`DpsNpLastTest.kt` contains 5 tests (exceeds minimum of 3):
- (a) 2 NPs + `dpsNpLast=true` → DPS (slot A) last ✅  
- (b) `dpsNpLast=false` → original order preserved ✅  
- (c) 1 NP + `dpsNpLast=true` → no reorder ✅  
- (d) `dpsNpLast=true`, priority disabled → FieldSlot.A default → slot A last ✅  
- (e) 3 NPs + `dpsNpLast=true` → slot A last ✅  

Build evidence in commit: `./gradlew :scripts:test --tests '*DpsNpLastTest'` — 5/5 passed. Full suite: 316 passed, 34 pre-existing failures in unrelated test classes (noted as pre-existing in prior commits).

### 9. `scripts/` module purity (no Android imports)
✅ `orderNpsForOvercharge` is a top-level Kotlin function in `Card.kt` using only models from `scripts/` itself. No `android.*` or `androidx.*` imports appear in the diff for `Card.kt`. The import added (`ServantPriorityPerWave`) is a pure JVM model from the same module.

---

## Findings

No blockers found. All nine requirements are met. No unrequested behavior was introduced. Pre-existing test failures are documented and unrelated to this change.
