# Fix-up: main-thread I/O and split-history count in battle history

This commit is a second-pass fix for the battle history feature (commit 961261c), addressing two issues flagged in the prior review. `loadHistory()` in `SettingsViewModel` now wraps both `readLast()` and `countEntries()` in `withContext(Dispatchers.IO)`, moving file reads off the main thread. `countEntries()` is rewritten to sum entries from both the user-selected folder and the internal-storage fallback instead of stopping at the first file found, so the chip no longer silently underreports when runs were written to internal storage before a folder was configured.

**Watch for:** nothing new — both prior blocking issues are resolved.

**Verdict**: APPROVED

---

## High-level view

Both fixes from the prior review are confirmed addressed. The `withContext(Dispatchers.IO)` wraps both `readLast()` and `countEntries()` as a single pair, so they're batched into one dispatcher switch rather than two. `countEntries()` now has independent try/catch blocks for each location and accumulates a running total, matching the structure already used in `clearHistory()`. `scripts/` has no changes.

There is one pre-existing asymmetry that this commit does not address and was not asked to: `readLastForConfig()` and `countForConfig()` only look at the user-selected folder, not internal storage. This is out of scope for this commit but worth noting if those functions gain visible UI surfaces later.

<details>
<summary>Issues (0)</summary>

No new concerns. Both findings from the prior review are resolved.

</details>

<details>
<summary>Details</summary>

### Main-thread I/O fix confirmed

`loadHistory()` now reads:

```kotlin
val (entries, count) = withContext(Dispatchers.IO) {
    battleHistoryManager.readLast() to battleHistoryManager.countEntries()
}
historyEntries.value = entries
historyCount.value = count
```

Both file reads happen inside a single `withContext(Dispatchers.IO)` block. The state assignments happen back on `Dispatchers.Main` after the block returns, which is correct for Compose `MutableState`.

### Split-history count fix confirmed

The new `countEntries()` runs both location checks independently, accumulating into `total`:

```kotlin
var total = 0
try {
    // user folder
    total += ...
} catch (e: Exception) { Timber.w(...) }
try {
    // internal storage
    total += ...
} catch (e: Exception) { Timber.w(...) }
return total
```

This matches the structure of `clearHistory()`, which already applied the same two-independent-blocks pattern. The user folder and internal file are no longer mutually exclusive in the count.

</details>

<details>
<summary>File map</summary>

- `app/…/ui/settings/SettingsViewModel.kt` — wraps `readLast()` and `countEntries()` in `withContext(Dispatchers.IO)`
- `app/…/util/BattleHistoryManager.kt` — rewrites `countEntries()` to sum both storage locations

Full diff: `git -C c:/xampp/htdocs/FGA-EX diff HEAD~1..HEAD`

</details>
