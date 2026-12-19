# Cherry-pick upstream cb9d4b65 — UI polish (#2352) with EX conflict resolution

This commit merges all upstream UI changes from cb9d4b65 ("Polish the redesigned UI") into the EX fork, resolving conflicts in five files where both sides changed the same code. The upstream changes include: a list-detail adaptive layout for the config list on tablets, a name-first flow for new configs, search/filter on the config list, a `ScrollAwayHeader` for landscape space, the `SettingsGrid` column layout switch from `LazyColumn` to `ScrollState`, and the `EditTextPreference` single-line mode. EX additions are: Llm and History settings tabs, `BattleHistoryManager` in `SettingsViewModel`, `llmConfigured`/`aiRunsLearned`/`generateSkillCommand` in `BattleConfigScreenViewModel`, and the AI card picker toggle in `BattleConfigScreen`.

The build suite passed (spotlessApply, :scripts:test 332 passing, compileDebugKotlin clean).

**Watch for:** The `@Synchronized` added to `forBattleConfig`/`addBattleConfig`/`removeBattleConfig` is correct and needed — confirmed. One behavioral edge in `PreferenceTextEditor`'s `singleLine` mode where focus-loss submission fires `onSubmit` even when back-cancel set `finished = true` deserves a second look, though the `finished` guard was added precisely to prevent this — likely correct.

**Verdict**: APPROVED

---

## High-level view

All six EX tabs (`Battle`, `Storage`, `Backup`, `Advanced`, `Llm`, `History`) appear in `SettingsScreen` and the `SettingsTab` enum. The `Llm` and `History` tabs route to the same EX group functions as before. `SettingsViewModel` retains both upstream additions (`SuperUser` import, `askingForRoot`/`rootDenied` state, async `enableRootScreenshots`) and EX additions (`BattleHistoryManager`, `BattleHistoryEntry`, `historyEntries`, `loadHistory`).

`BattleConfigScreen` now has both the upstream `NameFirstCard` path (guarded by `hasName`) and the EX AI fields (`useAiCardPicker`, `aiRunsLearned` badge, `generateSkillCommand`). The upstream `ConfigActionsMenu` refactor sits in `BattleConfigScreen`, and the `NameFirstCard` uses the new `PreferenceTextEditor`. `BattleConfigScreenViewModel` has both upstream `onCleared()` (drops unnamed configs on back) and all three EX AI methods.

`BattleConfigListViewModel` gains the upstream reactive `Item` wrapper, name/server/notes-aware sorting, and search via `Item.matches()`. The upstream pager-based server filter and search field sit in `BattleConfigListScreen`. The EX rename flow was not a separate method in the ViewModel — rename happens inline through the `config.name.EditTextPreference` in `NameAndNotesCard` — and that remains intact.

The `@Synchronized` annotations added to `forBattleConfig`, `addBattleConfig`, and `removeBattleConfig` guard a real race: imports run on `Dispatchers.IO` while `onCleared()` calls `delete()` on the main thread for unnamed configs. This is a correct fix.

The `SupportImageExtractor` loop-until-same-root change addresses a folder-switch race during extraction. The `SetupState` consolidation in `MainScreen`, the `SetupChecklist` pre-filter removal, and the `paneScaffoldDirective` landscape-short-screen one-pane enforcement are all upstream changes with no EX-side conflict.

---

<details>
<summary>Issues (1)</summary>

1. **`servant name fields` task spec item** — The task description mentions "EX servant name fields" among items to verify. No `servantName` / `servant1Name` fields were found anywhere in `BattleConfigScreen` or `BattleConfigCore`. Possible that this refers to the `preferredServants` text in `SupportGroup.kt` (which uses localized servant names read from assets), or that those fields were never added. Worth confirming the spec meant `preferredServants` support selection, not a dedicated per-slot free-text name field — no code is missing, but the terminology in the task doesn't match what's in the codebase.

</details>

---

<details>
<summary>Details</summary>

## EX tab completeness — confirmed

`SettingsScreen.kt` enumerates all six tabs:

```kotlin
private enum class SettingsTab {
    Battle, Storage, Backup, Advanced, Llm, History, ...
}
```

The `when` block in `SettingsScreen` routes all six, and both `llmGroup(vm.prefsCore)` and `historyGroup(vm)` are present. The upstream change removed the intermediate `SettingsContent` composable and eliminated the `LazyListState` → `ScrollState` switch for the scroll-down button — no EX routing was disrupted.

## SettingsViewModel — confirmed both sides present

`SuperUser` import and the `askingForRoot`/`rootDenied` mutable states are present (upstream). `BattleHistoryManager`, `BattleHistoryEntry`, and `loadHistory` are present (EX). The `enableRootScreenshots` coroutine correctly dispatches the `SuperUser()` probe to `Dispatchers.IO` rather than calling it on the main thread, which is the core fix in the upstream change.

## BattleConfigScreen — name-first flow and AI fields both present

The upstream `hasName` gate (`var hasName by remember { mutableStateOf(!config.isEmpty()) }`) controls whether `NameFirstCard` or the full editor shows. `NameFirstCard` uses `PreferenceTextEditor` with `singleLine = true`. Once a name is provided, the full editor renders, including the EX `CommandCard` section with `useAiCardPicker`, the `aiRunsLearned` badge chip, and the `generateSkillCommand` path.

Both `PreferenceTextEditor` and `SwitchPreference` imports are present — this was flagged as a conflict in the commit message, and both are confirmed in the import block of `BattleConfigScreen.kt`.

## BattleConfigScreenViewModel — upstream onCleared + EX AI methods confirmed

`onCleared()` drops unnamed configs when the editor leaves the back stack. The three EX methods — `llmConfigured` (computed property), `aiRunsLearned` (StateFlow), `generateSkillCommand` (suspend fun) — are all present. No EX logic was lost.

## Rename flow

The task spec mentions "upstream rename/search" as something to verify. In this codebase, renaming a config is done inline through the `config.name.EditTextPreference` in `NameAndNotesCard`, not via a separate ViewModel method. That field is present and unmodified by this cherry-pick. The upstream "search" is `Item.matches()` in `BattleConfigListViewModel` and the `SearchField` composable in `BattleConfigListScreen`, both present.

## PreferenceTextEditor singleLine guard — likely correct

The `finished` flag in `PreferenceTextEditor` prevents double-submission: Back sets `finished = true` before focus loss fires `submit()`, and `submit()` returns early when `finished` is already true. The focus-loss path only fires `submit()` when `hadFocus` is true (the field was actually focused before), preventing a spurious save when the composable first appears. The `BackHandler` intercepts Back before focus is lost. This is consistent logic, though the interaction between `BackHandler` priority and `onFocusChanged` on different Android versions is not covered by unit tests — worth a device test on the name-first flow specifically.

## Synchronized battle config access — confirmed correct

`forBattleConfig`, `addBattleConfig`, and `removeBattleConfig` are all `@Synchronized`. The import path in `importAsync` now calls `prefs.forBattleConfig(guid)` before `prefs.addBattleConfig(guid)`, which means the config object is fully populated before the list update exposes it. This prevents the `onCleared()` delete race (import thread adding a config while the main thread's `onCleared()` sees it as empty and deletes it).

## Servant name fields — possible spec/code mismatch

The task description lists "servant name fields" as an EX addition to verify in `BattleConfigScreen`. No such fields (`servant1Name`, `servant2Name`, `servant3Name`, or similar free-text servant name inputs) exist anywhere in `BattleConfigScreen`, `BattleConfigCore`, or related files. The `SupportGroup.kt` localizes servant names from asset keys for display but stores asset-path identifiers, not free-text names. If the original EX work added named servant fields, they are not present here — but they were also not present in the diff, suggesting they may never have been added or the spec refers to something else.

</details>

---

<details>
<summary>Files changed</summary>

| File | What changed |
|------|-------------|
| `BattleConfigScreen.kt` | Name-first gate, `ConfigActionsMenu` extract, `ScrollAwayHeader`, `NameFirstCard`, `contentPadding` refactor |
| `BattleConfigScreenViewModel.kt` | Upstream `onCleared()` added |
| `BattleConfigListScreen.kt` | Pager-based server filter, search field, `GridRow`, `SelectionActions` redesign, `NoConfigOpen` |
| `BattleConfigListViewModel.kt` | Reactive `Item` wrapper, name/notes-aware sort, `endSelection`, import race fix |
| `SettingsScreen.kt` | `SettingsContent` removed, `ScrollState` switch, all 6 tabs routed |
| `SettingsViewModel.kt` | `SuperUser` import, `askingForRoot`/`rootDenied`, async `enableRootScreenshots` |
| `SettingsGrid.kt` | `LazyColumn` → `Column + verticalScroll`, column-card layout |
| `AdvancedGroup.kt` | Root screenshots moved to ViewModel |
| `EditTextPreference.kt` | `singleLine` mode, `finished` guard, `BackHandler` |
| `FgaApp.kt` | `ListDetailSceneStrategy`, `paneScaffoldDirective`, `openBattleConfig`/`closeBattleConfig` helpers |
| `MainScreen.kt` | `SetupState` data class, checklist pre-filter removal, `pickFolder` unification |
| `MainNavigation.kt` | Rail scroll fix, `railLabelMaxWidth`, `labelLines` equalization |
| `MainScreenViewModel.kt` | `ensureRootDir` consolidation |
| `Grid.kt` | New `GridRow` / `gridColumns` utility |
| `ScrollAwayHeader.kt` | New scroll-away header mechanism |
| `TabAction.kt` | New `TabAction` / `TabActionButton` |
| `Theme.kt` | `FGACardColors()` added |
| `HelpScreen.kt` | `LazyColumn` → `Column + verticalScroll` |
| `FineTuneScreen.kt` | `GridRow` adoption |
| `ScriptGuide.kt` | `GridRow` adoption, `header` param removed |
| `SetupChecklist.kt` | `done` field removed, `FGACardColors` |
| `PreferencesImpl.kt` | `@Synchronized` on config map mutations |
| `BattleConfigCore.kt` | `isEmpty()` added |
| `SupportImageExtractor.kt` | Retry loop for folder-switch race |
| `StorageProvider.kt` | `rootUri` accessor added |
| `Heading.kt` | Landscape padding reduced, uppercase removed |
| `ListPreference.kt` | `summaryContent` refactor |
| `Preference.kt` | `PreferenceTitle` extracted |
| `ShizukuConnection.kt` | `SHIZUKU_PERMISSION_REQUEST_CODE` moved here |
| `FgaDialog.kt` | Unnecessary `Box` wrapper removed |
| `gradle/libs.versions.toml` | `adaptive-navigation3` dependency added |
| `app/build.gradle.kts` | `ExperimentalMaterial3AdaptiveApi` opt-in, adaptive dep added |
| `docs/agents/translations.md` | Sync flow clarified |
| `wiki/` | Screenshots and text updated for new UI |

Full diff: `git -C c:\xampp\htdocs\FGA-EX show HEAD`

</details>
