# Review: gate-ex-features (v3094-ex.6.8)

## Evidence summary

**Diff read:** 10 files changed.  
**Build evidence (commit message):** `spotlessApply`, `:scripts:compileKotlin`, `:app:compileDebugKotlin` all `BUILD SUCCESSFUL`; `:scripts:test` 370 tests, 34 failed (pre-existing).  
**Tag:** `v3094-ex.6.8` present and pointing to `HEAD`.

---

## Verification against criteria

### 1. `useExFeatures` pref — default `false`
- `PrefsCore.kt` line ~104: `val useExFeatures = maker.bool("use_ex_features", false)` ✅
- `IPreferences.kt`: property declared with KDoc ✅
- `PreferencesImpl.kt`: `override val useExFeatures: Boolean get() = prefs.useExFeatures.get()` ✅

### 2. EX features gated in `Battle.kt` and `Card.kt`

**Battle.kt `performBattle()`:**  
Early-return block at line ~184: when `!prefs.useExFeatures`, executes `autoSkill.execute` + `skillSpam.spamSkills()` + `clickAttack()` + `card.clickCommandCards()` + `0.5s wait`, then returns. Everything below that block (AI Auto Mode, Spam V2, AI skill fallback, NP gauge reads, cooldown token reads, turn record collection) is unreachable when the toggle is off. ✅

Note: `skillCooldownTracker.nextTurn()` and `skillCooldownTracker.recordSkillUsed()` are called outside the gate (in `onTurnStarted()` and `shuffleCards()` respectively). The tracker state is never read when `useExFeatures=false` — no AI path consumes it — so there is no visible behavioral difference. This is acceptable.

**Card.kt `pickCards()`:**  
Early-return block at line ~80: when `!prefs.useExFeatures`, runs `priority.sort()` + `ApplyBraveChains.pick()` with the same `Always→WithNP` transform as the EX path's non-chain-priority downstream. AI card picker, `useChainPriority`, `BraveChainPriority`, `MightyChainPriority`, `QuickFirst` all unreachable. ✅

**Card.kt `clickCommandCards()`:**  
Both NP-ordering calls (`orderNpsForOvercharge`) are wrapped in `if (prefs.useExFeatures) { ... } else { allNps.toList() }`. When off, NPs fire in natural set order (upstream behaviour). ✅

### 3. `faceCardsNeeded` fix not gated
`val faceCardsNeeded = (3 - npsToTap.size).coerceAtLeast(0)` appears after the `npsToTap` conditional (which runs in both branches) and is not inside any `useExFeatures` block. ✅

### 4. UI toggle present
`BattleGroup.kt` adds an `item { prefs.useExFeatures.SwitchPreference(...) }` block with correct string resource keys. `localized.xml` supplies `p_use_ex_features` and `p_use_ex_features_summary`. ✅

### 5. Build succeeds
Commit records `BUILD SUCCESSFUL` for `:scripts:compileKotlin` and `:app:compileDebugKotlin`. ✅

### 6. Test failure count ≤ 34
Commit records 370 tests, 34 failed — same pre-existing count. All EX feature tests updated with `every { prefs.useExFeatures } returns true` so the EX code paths are still exercised. ✅

### 7. Tag `v3094-ex.6.8` exists
`git tag --list "v3094-ex.6.8"` returns the tag on `HEAD`. ✅

---

## Always-on items (must NOT be gated)

| Item | Status |
|------|--------|
| Quest confirmation auto-accept | Not in diff — unchanged, always-on ✅ |
| Blue apple synthesis (Refill.kt) | Not in diff — unchanged, always-on ✅ |
| Auto friend request / stop-on-bond | Not in diff — unchanged ✅ |
| Start wave/turn offset | `state.applyStartOffset()` in `init` block, outside EX gate ✅ |
| Config tags | Not in diff ✅ |
| Stuck-screen watchdog | Not in diff ✅ |
| `faceCardsNeeded` fix | Confirmed above ✅ |

---

## Findings

None. No blockers identified.
