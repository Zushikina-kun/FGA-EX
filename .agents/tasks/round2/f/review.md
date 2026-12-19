# Group F Review — Round 2

**Base SHA:** `b4417505`  
**HEAD:** `83ebebe3`  
**Build evidence:** `./gradlew :scripts:test :app:compileDebugKotlin` — BUILD SUCCESSFUL on all four commits.

---

## F1 — Stop on Bond Level Up

**Pref chain:** `IPreferences.stopOnBondLevelUp` → `PrefsCore.stopOnBondLevelUp` (key `stop_on_bond_level_up`) → `PreferencesImpl` delegate — complete and correct.

**Script logic:** `handleBondScreen()` in `AutoBattle.kt` calls `state.nextRun()` then throws `BattleExitException(ExitReason.StopOnBondLevelUp)`. This mirrors the existing `CEGet` stop pattern exactly, so run-count bookkeeping is consistent.

**ExitReason mapping:** `BattleExit.kt` `text()` exhaustive `when` covers `StopOnBondLevelUp` → `R.string.p_stop_on_bond_level_up`. String defined in `localized.xml`. `BattleHistoryManager.exitReasonName()` covers it. All 19 `ExitReason` subclasses are matched in both `when` expressions.

**UI toggle:** `BattleGroup.kt` adds `SwitchPreference` with title/summary strings.

---

## F2 — Auto-send Friend Request

**Pref chain:** Same structure as F1 — complete.

**Location:** `resultFriendRequestAcceptClick = Location(680, 1200).xFromCenter()` — symmetric counterpart to the existing `resultFriendRequestRejectClick` at `x=-680`. No new template image is needed; detection still uses `Images.SupportExtra in locations.resultFriendRequestRegion` which already has an asset (`En/support_extra.png`). The task noted that if a template is missing to gate the pref behind existence checks; since the detection template exists and no new template was added, no gating is needed.

**Logic:** `skipFriendRequestScreen()` branches on `prefs.autoSendFriendRequest` to click accept or reject. Correct.

---

## F3 — Show Remaining AutoSkill Commands on Pause

**ExitState additions:** `currentWave: Int`, `currentTurn: Int`, `skillCommand: String` added to `AutoBattle.ExitState`; `makeExitState()` reads `state.stage`, `state.turn`, and `prefs.selectedBattleConfig.skillCommand`.

**UI:** `BattleExit.battleExitContent()` shows the wave/turn chip and "Remaining commands: …" text only when `reason is Paused && state.skillCommand.isNotBlank()`. The wave is displayed as `state.stage + 1` (0-indexed → 1-indexed), turn similarly. Pure display, no script changes.

**Preview:** Updated with `currentWave = 0, currentTurn = 0, skillCommand = ""` to satisfy the new non-optional fields.

---

## F4 — Battle History

**Storage:** `StorageProvider.getOrCreateHistoryDir()` delegates to `dirRoot.getOrCreateDir("history")`. When `dirRoot` is null (no storage dir set), `getOrCreateDir` throws `KnownException`, which is caught by the `try { } catch (e: Exception)` wrapper in `BattleHistoryManager.record()` and logged via Timber. Tolerated as designed.

**Append:** `openOutputStream(file.uri, "wa")` uses SAF append mode — correct DocumentFile append pattern.

**Read:** `readLast()` uses `findHistoryDir()` (non-throwing) → returns empty list if no dir or file exists. Parsing is tolerant: `SerializationException` and `IllegalArgumentException` both swallow to `null` and are skipped. Outer `try/catch (Exception)` for stream errors.

**JSON model:** `BattleHistoryEntry` annotated `@Serializable` with `ignoreUnknownKeys = true` and `encodeDefaults = true` — forward-compatible.

**ViewModel wiring:** `SettingsViewModel` injects `BattleHistoryManager` (`@Singleton`), exposes `historyEntries: MutableState<List<BattleHistoryEntry>>`, and `loadHistory()` via `viewModelScope.launch`. History loads only on explicit Refresh (not on init), which is acceptable per the task spec.

**Record call site:** `ScriptManager` calls `battleHistoryManager.record(...)` with `e.state.currentWave` as `wavesCleared`. `state.stage` is 0-indexed wave number; it reflects the current wave being fought, not necessarily completed waves — a minor semantic imprecision but not a correctness failure for a history display field.

**Serialization dependency:** `kotlinx-serialization-json` is already on the `app` module classpath.

**ExitReason coverage:** `exitReasonName()` has an exhaustive `when` matching all 19 `ExitReason` subclasses including `StopOnBondLevelUp`.

**Settings tab:** `SettingsTab.History` added with `historyGroup(vm)` dispatch and `R.string.p_battle_history` label.

---

## Scripts purity

No Android imports introduced into `scripts/` or `libautomata/`. `IPreferences` and `Locations` changes are pure JVM.

---

## Verdict

**APPROVED** — no blockers found.
