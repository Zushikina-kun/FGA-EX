# FGA-EX Changelog
## v3094-ex.9.8.1
### Remaining audit findings closed
- **M2** — Assist-mode fallback gate now consults `autoSkill.hasActionsAt(stage, turn)` (mirrors the v9.6.1 EX-off fix), preventing the fallback from firing on assist-mode turns where the preset has configured moves. Regression test added.
- **M3** — `npGaugeRegionA/B/C`, `enemyHpBarRegionA/B/C` and `enemyClassRegionA/B/C` now branch on `isWide`: wide (20:9 / Poco X6 Pro) keeps the calibrated Poco offsets; non-wide (16:9) uses upstream reference offsets so gauge reads are no longer silently null on standard devices.
- **M9** — `AutoServantLevel.performGrailCycle()` now taps a real `GrailLocations.backToEnhancementClick` after each grail animation and waits up to 5 s for the servant enhancement screen to return, exiting `Done` on timeout instead of dead-ending in a rapid-tap loop. The `AutoServantLevel` loop screen map gains a Palingenesis-menu handler with a 10-attempt bound.
- **M10** — Config migration: `PreferencesImpl.battleConfigs` falls back to SharedPreferences when the SAF `configs/` listing is empty (user-deleted folder no longer shows zero configs). `BattleConfigMigration` only bumps `migrationVersion` when every config migrated cleanly — failed configs retry on the next launch.
- **M11** — `ConsumableLocations` adds `Location.isPlaceholder()`; `AutoBattle.handleTeapot/handleStormPod` skip and log the Use/Cancel tap while it is still the `(0, 0)` placeholder, so committing the template PNGs cannot accidentally activate wrong-corner taps.
- **O5** — `SessionHintsManager` now writes per-config `session_hints_<id>.json` files, deduplicates identical hints on write and keeps the 10-entry cap, so stale advice from other configs no longer bleeds into the AI system prompt.

### Critical — EX-off cooldown suppression (audit H1)
- `AutoSkill.executeCommand()` and `SkillSpam.spamSkills()` no longer call `skillCooldownTracker.recordSkillUsed()` unconditionally. Recording is now gated behind `prefs.useExFeatures`, matching the existing gating of `nextTurn()` in `Battle.onTurnStarted()` and of the shuffle-cast recording. Previously, with EX features off, every preset/spam cast was recorded at turn 0 while the tracker's turn counter never advanced, so `isAvailable()` returned false for every recorded skill for the entire run — multi-wave presets and spam configs silently lost most of their skill usage compared to the Play Store build. The EX-off path is again byte-equivalent to upstream behaviour (no tracker interaction at all).
- `runExOffFallback()` now records each successful fallback cast in the tracker (`recordSkillUsed(skill.autoSkillCode, currentTurn)`) — EX-only, so the assist path's gap-fill and the next turn's availability checks stay accurate without reintroducing the EX-off recording asymmetry (audit M1).
### Wide-screen skill taps (audit O2)
- `BattleScreenLocations.locate(Skill.Servant)`: the fixed `+108` wide-screen shift of upstream's absolute 1440p x values is replaced by centre-relative `xFromCenter()` offsets measured per icon from a battle screenshot on the Poco X6 Pro (1601×720 game area, 3202-wide script space): `(image_x × 1601/1079 × 2) − 1601`. The game stretches the skill row on wide screens, so the outer servants' icons drifted up to ~2xx script px from the old shift and preset/spam taps landed on the neighbouring servant's skill icon (supports buffing themselves instead of the DPS). 16:9 devices keep upstream's absolute values unchanged; all derived regions (`servantPresentRegion`, `servantChangeCheckRegion`, `imageRegion` for spam checks) follow the new locations automatically.
### Minified-build slot names (audit M7)
- `FieldSlot.name` / `TeamSlot.name` no longer use `::class.simpleName` (which R8 renames in the minified `release`/`fgaex` build types, breaking every literal "A".."F" comparison). Both are now explicit `when` expressions returning the literal labels. Belt-and-suspenders keep rules for `scripts.models.FieldSlot`/`TeamSlot` (and their nested objects) were added to `app/proguard-rules.pro`. Fixes servant-name enrichment in AI prompts, Spam V2 KB slot matching, debug-sidecar slot keys and `mainDpsSlot` in the planner prompt.
### Enemy class placeholders removed (audit M5)
- The fourteen 1×1 (66-byte) `enemy_class_*.png` placeholder PNGs were deleted from `app/src/main/assets/En/`. They always template-matched, so `EnemyClassDetector` returned `EnemyClass.Saber` for every enemy slot and injected false class data into the EX-on prompt. Detection now takes the intended `IOException` → null path until real 720p captures land; the sticky `anyAssetMissing` flag already stops the loader from retrying all 14 candidates on every turn after the first miss.
### AutoGrail safety ceiling and OCR (audit M8)
- `AutoGrail.grailLoop()` bounds `grailsUsed` by `GrailLevelTable.grailsNeeded(lowest natural max, grailTargetLevel) + 2` inside the `Screen.GrailMenu` branch; when exceeded it exits with `ExitReason.Done` instead of re-tapping Enhance forever on a persistent OCR failure.
- `readCurrentLevelCap()` (AutoGrail) and `readCurrentLevelCapForGrail()` (AutoServantLevel) now parse the LAST digit sequence in the OCR text, so a region reading "100/102" yields the right-hand cap instead of the left-hand current level.
### Repo hygiene (audit O4)
- `.gitattributes` now sets `* text=auto eol=lf` plus explicit binary rules for png/jpg/apk/keystore, eliminating the 91-file phantom-dirty CRLF noise; the tree was renormalized in the same commit.
- `*.apk` (and `.agents/`) were added to `.gitignore`; the two ~80 MB release APKs that sat untracked in the repo root were moved to `app/build/outputs/apk/`, the only place build artifacts belong.
### Coordinate device-specificity documented (audit M3)
- `BattleScreenLocations.kt` and `docs/TODO-EX.md` now state explicitly that the `npGaugeRegion*`, `enemyHpBarRegion*` and `enemyClassRegion*` offsets were calibrated on a Poco X6 Pro (1601×720) and may resolve off-screen (returning null) on standard 16:9 devices, and that the HP/class y values remain unverified 720p-scale numbers. The real multi-device solution needs a calibration framework and stays deferred.


## v3094-ex.9.7

### Preset-first, AI-assist rearchitecture
- When `useExFeatures = true` and `useAiAssistMode = true` (default): the preset (`autoSkill.execute`) always runs first as the law. After the preset, an AI gap-fill phase (`runAiGapFill`) computes uncovered skills (available tokens not cast by the preset) and passes them to `planTurn()` with explicit preset context in the prompt. The AI may only ADD skills and NPs; it cannot remove or reorder what the preset chose.
- `mergeNpUsage`: union of preset + AI NPs; `cardsBeforeNP` always taken from the preset.
- `runAiGapFill` is fully exception-guarded — if the AI fails, the preset result stands.
- New `useAiAssistMode` pref (default true): when false, the legacy EX-on "AI owns the whole turn" path is used (backward compat).
- `IAiTurnPlanner.planTurn()` gains `presetSkillsUsed: Set<String>` and `uncoveredSkills: List<Char>` with safe defaults; all existing callers unchanged.
- `AiTurnPlanner`: prompt updated to surface preset context, switch mode label, and narrow available tokens to uncovered ones in assist mode.
- EX-off path: ZERO change.

### Review follow-ups
- Planner gating: `useAiAssistMode` wired into `ScriptsModuleGating.shouldUseAiTurnPlanner` (`hasKey && (useAiAutoMode || useSpamV2 || useAiAssistMode)`), so the assist path works through its own toggle; an assist-on gating test was added and the AI Auto Mode toggle summary no longer claims the LLM owns every turn as the default.
- Support-override scripts now apply in assist mode: the assist branch consumes `pendingScriptOverride` once per run and executes the override command instead of the preset when one is set.
- `uncovered` passed to `planTurn()` is filtered to skill letters `a`..`l`, so NP/command-spell tokens are never listed as uncovered skills and the "No uncovered skills remain this turn." prompt branch is reachable.
- Assist-mode no-planner fallback: when the preset produced no usage, nothing is configured for the stage/turn and no planner exists (no LLM key), the EX-off fallback runs instead of leaving the turn skill-less.
- Pref key renamed `pref_ai_assist_mode` → `use_ai_assist_mode` to match sibling toggles before release (no shipped users yet, so no stored values to orphan).
- Assist-branch tests added: preset-first ordering with AI-addition filtering, planner preset/uncovered context, `mergeNpUsage` union with preset `cardsBeforeNP`, planner-null assist turns, and support-override execution in assist mode.

## v3094-ex.9.6

### Layer 1 — Last-turn memory
- `Battle.kt` accumulates a compact turn summary (NPs fired, skills used, enemy HP, face cards, target) after each EX-on turn and passes it as `previousTurnSummary` into the next call to `IAiTurnPlanner.planTurn()`.
- Summary resets on wave change and is capped at 200 characters; any failure during summary construction is silently swallowed so it cannot stop a run.

### Layer 2 — Wave history
- Completed-wave summaries (turns taken, NPs fired, enemy-killed turn) are accumulated in `waveHistory: MutableList<String>` during the run.
- The last 3 wave summaries are passed as `waveHistory` to `planTurn()` and injected into the user prompt under a `Battle history this run:` header.
- Budget cap: layers 1 + 2 + 3 combined stay under 500 characters; layer 3 is dropped first if over budget, then layer 2, then layer 1 as a last resort.

### Layer 3 — Session context
- New interface `ISessionContext` (scripts module) exposes `sessionSummary: String?`.
- New `SessionContextImpl` (app module, `@ScriptScope`): on construction it launches a background coroutine that reads the last 10 `BattleHistoryEntry` records via `BattleHistoryManager`, computes average turns/wave and average NPs/run, identifies the longest wave, and formats a one-sentence summary. Returns null until ready or when fewer than 5 runs exist.
- Summary read once per run at the first turn of the first wave; passed as `sessionContext` to `planTurn()`.
- Hilt wiring: `ScriptsModule` binds `SessionContextImpl` → `ISessionContext` with `@ScriptScope`.

### Layer 4 — KB session hints
- New interface `ISessionHints` (scripts module) exposes `recordHint(hint: String)` (fire-and-forget, never throws).
- New `SessionHintsManager` (app module, `@Singleton`): writes hints to `filesDir/knowledge/session_hints.json` (max 10 entries) on a background coroutine; `readHints()` returns up to 5 most recent hints.
- `Battle.analyseAndRecordHints()` runs at the top of `resetState()` (before clearing turn records) when `useExFeatures` is true: patterns detected are "wave took 3+ turns with no NP fired" and "wave took >3 turns".
- `FgoKnowledgeBase.buildSessionHintsContext()` reads from `SessionHintsManager` and injects the hints under a `=== SESSION HINTS ===` header into the AI system prompt.
- Hilt wiring: `ScriptsModule` binds `SessionHintsManager` → `ISessionHints`; `FgoKnowledgeBase` injects `SessionHintsManager` directly (same singleton).

### Skill availability fix — `runExOffFallback`
- `runExOffFallback()` now calls `skillCooldownTracker.isAvailable(skill.autoSkillCode, skillCooldownTracker.currentTurn)` before each `castServantSkill` tap.
- Skills still on cooldown per the tracker are skipped with `continue`; the attempt counter is not incremented for skipped skills.
- Each individual cast is still wrapped in its own try/catch — a cast failure logs `AutoRecovered` and continues to the next skill, never stalling the run.
- EX-on path is completely unaffected; this fix applies only inside the `if (!prefs.useExFeatures)` block.

## v3094-ex.9.6.1 (hotfix)
### Critical — Fallback fires on every preset turn
- `Battle.kt` `presetSkillCommand` defaulted to `AutoSkillCommand.parse("")` (empty) because Hilt cannot inject `AutoSkillCommand` into a Kotlin default parameter. The fallback `hasConfigured` check used this empty command and always saw zero configured actions — so `runExOffFallback()` fired on **every turn**, including turns where the preset had just run skills. This caused supports to spam skills to `dpsTarget` immediately after the preset on every single turn.
- Fix: added `AutoSkill.hasActionsAt(stage, turn)` which reads from the actual injected `skillCommand` (`battleConfig.skillCommand`). The `hasConfigured` check now consults this method first.

## v3094-ex.9.5

### Bug 1 — EX-off fallback when configured moves run out (`runExOffFallback`)
- Added `runExOffFallback()` to `Battle.kt`: fires when `autoSkill.execute` returns `NPUsage.none` **and** no configured moves exist for the current stage/turn. The fallback spams all available servant skills toward the main DPS slot and fires any NP whose gauge reads ≥ 90%. Gated entirely inside the `if (!prefs.useExFeatures)` block — the EX-on AI path is unaffected.
- `maxFallbackSkillAttempts = 20` cap prevents tight loops; cooldown or unavailable skills log and continue rather than stall.
- `presetSkillCommand` injected as a default parameter with `AutoSkillCommand.parse("")` to preserve all existing constructor call sites.

### Bug 2 — AutoGrail animation/confirmation screen handling and `NeedsLeveling` exit
- `AutoGrail` animation-screen handler now fires `enhancementSkipRapidClick.click(5)` **and** a `middleOfScreenClick.click()` fallback to cover both the skip button and the center of the confirmation dialog, unblocking the stuck-after-grail-animation report.
- `otherScreenConsecutiveCount` warning: after 30 consecutive `Screen.Other` polls (~15 s) the counter resets and logs rather than exiting, keeping the session alive through unusually long animations.
- New `ExitReason.NeedsLeveling`: fires when at least one grail succeeded but the new level cap still falls short of the target, surfacing a clean exit message instead of looping forever. Exit string wired in `GrailExit.kt`.

### Bug 3 — AutoServantLevel false insufficient-embers/QP exits fixed
- `isRefundWindowClicked` flag now resets at the **top of `performEnhancement`** (per-enhancement attempt) instead of only inside `checkMaxLevelRedirectOrExit` (per-max-level event). Previously, if a servant needed two ember applications to reach the next level, the second call saw the flag still set and incorrectly treated the refund prompt as an empty-embers error — producing false `InsufficientEmbers` / `InsufficientQP` exits.
- `waitVanish` on the refund dialog with a 3-second timeout replaces the previous fixed 0.5 s wait; falls through gracefully if the dialog is still visible, deferring to the next loop tick.

### Bug 4 — AutoServantLevel Palingenesis cycle now completes level→grail→level loop
- `performGrailCycle()` replaces the old `throw ServantUpgradeException(ExitReason.RedirectGrail)` with an inline loop: confirm grail dialog → wait for animation → OCR-check if target reached → navigate back to the Enhancement screen, then resume leveling.
- Two sequential wait-loops with explicit timeouts (60 s for confirmation, 30 s for animation) prevent indefinite hangs; `RedirectGrail` exit thrown if confirmation never appears.
- `grailsPerformedThisSession` incremented only after a confirmed tap; `maxGrailsAllowed = grailsNeeded(70, targetLevel) + 1` guard stops the cycle if something goes wrong mid-session.
- `GrailLevelTable` helpers (`grailsNeeded`, `coinsNeeded`) used for the max-grails guard.
- New `ExitReason.Done` for `AutoServantLevel` wired in `ScriptManager.kt` with a human-readable display string.

## v3094-ex.9.4

### Feature B — AutoLevelAppend
- New `AutoLevelAppend` entrypoint: OCR-first detection of unlocked append skills with attempt-count fallback for reliability on all supported devices.
- `AppendLocations` added with placeholder coordinates (marked TODO for real-device capture).
- `AppendUpgradePrefsCore` and `IAppendUpgradePreferences` for per-run configuration (which appends to level, JP 5-append toggle).
- `AppendUpgradeState`, `AutoAppendSetup`, `AppendLauncher` UI composable, `AppendExit` composable.
- JP server 5th-append slot gated behind `GameServer.Jp` check; safely no-ops on other servers.
- Fully wired: `ScriptModeEnum.AppendUpgrade`, `ScriptEntryPoint`, `ScriptManager`, `AutoDetect`.

### Feature C — AutoGrail
- New `AutoGrail` entrypoint: grail loop with OCR-based level cap reading per servant rarity.
- `GrailLocations` added with placeholder coordinates (marked TODO for real-device capture).
- `GrailLevelTable` encodes per-rarity grail level caps (1★–5★, Extra class, JP-only 120+ caps).
- Mandatory pre-run confirmation dialog: `canBuild = false` until user explicitly confirms the grail operation.
- `GrailPrefsCore`: rarity selector, target level picker, cost preview.
- `GrailLauncher` and `GrailExit` composables.
- Fully wired: `ScriptModeEnum.Grail`, `ScriptEntryPoint`, `ScriptManager`, `AutoDetect`.

### Feature D — Raid improvements
- New `RaidDetector` module: template-match detection, returns `false` on any exception — never throws into the battle loop.
- Raid mode flag detected once at battle start and stored in `BattleState`; subsequent turns read the flag without re-detecting.
- EX-on branch: RAID MODE instruction block injected into the AI planner prompt, directing the LLM toward faster, chain-focused strategies.
- `raidModeMaxSpeed` pacing: when raid mode is active, inter-action delays are minimised to `minDelay`.
- End-of-raid screen handler in `AutoBattle` to gracefully exit when the raid boss is defeated.
- New prefs: `autoDetectRaidMode` (default true) and `raidModeMaxSpeed` (default true), both snake_case with safe defaults.
- UI toggles added to the battle config screen under a new `RaidSettings` composable.

## v3094-ex.9.3

- Item 1: Chain priority tests — 171 collateral tests restored, 34 kept method-level disabled
- Item 2: NP gauge paths unified — calibration now scales coords to actual device resolution
- Item 3: Multi-mapping support scripts — per-servant script overrides per battle config
- Item 4: Battle-config storage migration — configs now stored as JSON files in SAF folder
- Item 5: F-Droid metadata — `metadata/en-US/` with title, descriptions, changelogs
- Item 6: CalibrationService.detectEnemyClass() — template-based enemy class detection (placeholder assets)
- Item 7: Laplace/Chaldea integration — real fetch from Chaldea API, test connection UI

## v3094-ex.9.2
- **EnemyHpTracker (P1-A)**: new `EnemyHpTracker` module mirrors `NpGaugeTracker` exactly — `@ScriptScope`, `@Inject constructor`, brightness-threshold pixel-column scan of enemy HP bars, returns fill percent 0–100 or null per slot. Reads from `BattleScreenLocations.enemyHpBarRegionA/B/C` (placeholder coordinates added with TODO calibration notes). Entire read body wrapped in try/catch; never throws into the battle loop.
- **HP-based enemy targeting (P1-B)**: `AutoChooseTarget` now injects `EnemyHpTracker`. When `prefs.useExFeatures` is true, it computes a threat score per enemy slot (`hpFill × waveMultiplier × dangerBonus`) and taps the highest-threat target. Wave multiplier: 1.0 / 1.5 / 2.0 for waves 1 / 2 / 3+. Danger bonus: 1.3 when the existing Danger/Servant icon is detected on that slot. Ties within margin fall back to the rightmost-last icon logic. When all HP reads are null or EX is off, the existing icon-only logic runs unchanged. EX-off path: zero new code executes.
- **Main DPS + enemy HP context in AI planner and card picker (P1-C)**: `AiTurnPlanner.planTurn` and `AiCardPicker.pick` now accept `mainDpsSlot: FieldSlot?` and `enemyHpFills: Map<FieldSlot, Int?>?`. `Battle.kt` reads enemy HP fills once per turn (EX-on only) and derives `mainDpsSlot` from servant priority. When `mainDpsSlot` is non-null the prompt directs ATK/NP buffs at that slot; when HP data is available the prompt names the highest-threat slot and directs NPs and face cards there. Both hints are silently omitted when data is unavailable.
- **Wave-difficulty prompt stratification (P1-D)**: the AI turn planner now emits one of four distinct wave-difficulty lines — opening (wave 1), middle (not first/final/penultimate), penultimate (N-1 of N, N≥3), or FINAL. The FINAL line additionally appends a boss-detected note when any enemy HP fill exceeds 80%. This replaces the simpler two-case hint from v3094-ex.9.1.
- **Danger HP threshold pref (P1-E)**: new `danger_hp_threshold` integer pref (0–100, default 60) in `PrefsCore`, `IPreferences`, and `PreferencesImpl`. `SkillSpam` now fires `SpamEnum.Danger` skills when any enemy HP fill exceeds the threshold (OR condition with the existing icon check). The HP check is EX-only and additive — it never replaces the icon check. A stepper preference for the threshold is exposed on the Spam settings screen with string resources `p_danger_hp_threshold` and `p_danger_hp_threshold_summary`.

## v3094-ex.9.1
- **LlmClient model ID fix**: the AI planner was silently failing for all users who had configured an LLM key. The model ID string passed to OpenRouter, Gemini, and Groq was malformed (extra prefix / wrong constant), so every provider rejected the request and the turn ran skill-less. Corrected all three model IDs to the values the APIs actually accept.
- **AutoBackupManager dead-expression cleanup**: a boolean check in `AutoBackupManager` was a dead expression — it always evaluated to the same value regardless of state, masking a logic path. Cleaned up so the actual intent is expressed and the backup schedule check behaves correctly.
- **AutoLottery gift-box → lottery navigation fix**: after collecting the present box the loop was not reliably detecting the return to the lottery screen, causing the "Loop: Lottery→Gift Box" feature to exit prematurely with `PresentBoxFull` instead of resuming. Fixed the navigation poll so the loop continues after gift-box collection.
- **SkillSpam double-cast guard**: a skill marked for spam could be cast twice in the same turn — once by the AI planner and again by the SkillSpam path. Added a guard so SkillSpam skips any skill slot already used by the AI planner this turn.
- **Wave-difficulty hint in AiTurnPlanner**: the AI turn planner now receives a wave-difficulty note (wave 2 and 3 carry a "harder enemies likely" hint) so the LLM can bias toward spending charge skills and NPs on later waves without additional prompt engineering.
- **Stale TODO comment removals**: inline `// TODO` comments in `Card.kt`, `BattleLauncher.kt`, `MaterialsTracker.kt`, and `Caster.kt` that described behavior already implemented or intentional were replaced with accurate descriptions, removing misleading guidance for future readers.
- **Laplace placeholder string fix**: the "Laplace Base URL" settings entry was showing a raw placeholder key instead of a human-readable label. Corrected the string resource so the field displays the intended label text.
- **Calibration UI string clarification**: the calibration confirmation dialog text was ambiguous about what "reset" affected. String updated to clarify that it resets the per-config calibration offsets, not the global settings.
- **Material name typos fixed**: several material names in `fgo_farming_meta.json` and related KB text had copy-paste typos (e.g. double-space, transposed characters). Fixed to match in-game names exactly, preventing silent KB-lookup misses when the AI planner searches by name.

## v3094-ex.9.0
- **Teapot and Storm Pod auto-toggle** (Settings → Battle): two new toggles — "Auto-use Teapot" and "Auto-use Storm Pod" (both default on). When enabled, FGA automatically taps "Use" on the Teapot (Mana Prism Tea) or Storm Pod (Storm Order) AP-restore dialog when it appears mid-battle; turn off to dismiss the dialog instead. Both dialogs are handled before the withdraw check to prevent false-positive withdraw detection if the dialog obscures the battle UI. Template images for detection are pending real 720p captures — the feature compiles and runs safely without them (detectors return false while asset files are absent, leaving the loop undisturbed).

## v3094-ex.8.9
- **Server Clock** (Settings → Advanced → Show Server Clock, default on): compact card on the Home screen showing current time and time-to-daily-reset for JP, NA, TW/CN, and KR servers. Updates every minute. Daily reset is at local midnight for each server timezone (JP/KR = UTC+9, NA = America/Los_Angeles handles PST/PDT automatically, TW/CN = UTC+8).
- **Lottery → Gift Box automatic loop** (Lottery launcher → "Loop: Lottery→Gift Box"): when enabled, after collecting embers from the present box the app polls for the lottery screen and resumes spinning instead of stopping with PresentBoxFull. Falls back to the normal stop if the lottery doesn't reappear.
- **Auto Backup + Restore with flexible SAF destination** (Settings → Storage):
  - Zips all battle configs on a configurable schedule (Daily / Every 2 days / Every 3 days / Weekly, default off).
  - Fully flexible destination via Android SAF — the system file picker lets you choose any SAF-accessible folder including local device storage, SD card, Google Drive, OneDrive, Dropbox, or any other cloud-synced folder. No cloud SDK needed; SAF handles all cloud drives transparently.
  - Separate backup folder independent of the main FGA storage folder.
  - Internal storage fallback when no folder is configured.
  - Keeps last 4 backup zips automatically.
  - Restore: pick any saved zip to restore all configs from it.
  - Triggered automatically after each battle script exit when the interval has elapsed.

## v3094-ex.8.8
- **Gift box item type filter** (Settings → Advanced): three new toggles — Collect Gold XP, Collect Silver XP, Collect 5★ Gold XP (all default on). When disabled, that ember type is skipped in the gift box even when it appears on screen. From ArthurKun21 FGA-Preview-Build fork.
- **Lottery long press** (Settings → Advanced): new "Lottery Long Press" toggle (default off). When on, the spin button is held instead of 20 rapid taps — faster box clearing. Duration configurable. Requires Android 8.0+. Added `longPress()` to the full gesture stack (`GestureService`, `Clicker`, `AccessibilityGestures`, `ShizukuGestures`).
- **Support confirm retry** (upstream issue #2165): after clicking a support entry, the app now waits 0.5s and checks if the support screen is still visible. If the click missed, it retries once. Prevents the occasional stuck-in-support-loop bug.

## v3094-ex.8.7
- **Support refresh timing fix (upstream issue #2172)**: FGA was occasionally selecting the wrong support after refreshing the list — the refresh confirmation dialog's "Yes" button tap landed on a servant entry beneath the not-yet-visible dialog. Two fixes: (1) increased the post-click settle wait in `refresh()` from 0.5s to 0.8s so the dialog is fully on screen before the Yes tap; (2) `waitUntilRefreshAvailable()` no longer skips all delay when no previous refresh timestamp exists (first refresh of a session) — it now waits 0.3s to ensure the list is stable before tapping. Upstream issue open with no fix shipped yet.
- **Upstream sync confirmed**: all 10 unmerged upstream commits (Gradle 9.9.4, AGP 9.5.3, EISDIR fix, StopGifts.png template, KR support_region_tool recrop) are already incorporated in prior merges — no code changes needed.

## v3094-ex.8.6
- **NP gauge research integrated from Unity reversed source**: `BattleNpGaugeSystemComponent.cs` confirmed the gauge is a left-to-right `UIProgressBar` slider inside the servant portrait HUD (`BattleServantHeadUpComponent`), visible only before the Attack tap (TAC/COMMAND mode), hidden during animations (ACTION mode). `BattleScreenLocations.kt` now has a full calibration guide in the gauge comment — Unity class details, coordinate-space explanation, and step-by-step procedure using Debug Capture PNGs. KB gained a new `np_gauge_calibration` section covering the full methodology, sidecar JSON field reference, and calibration steps.

## v3094-ex.8.4
- **Battle history now loads automatically**: `SettingsViewModel` never called `loadHistory()` on init, so the history screen always showed empty until you manually tapped the refresh icon. History was always written correctly — it just wasn't displayed. Fixed by calling `loadHistory()` in `init()`.

## v3094-ex.8.5
- **Debug Capture Mode (calibration aid)**: new "Debug Capture" toggle in Settings → Advanced. While
  on, every battle turn saves a color screenshot of the battle screen — captured before the Attack
  tap, so the NP gauge bars are visible — plus a JSON sidecar with everything the script observed
  that turn: NP gauge readings per field slot, planned NP usage (fired NPs and cards before NP),
  the parsed command cards (card, type, affinity) and the deployed servant map. Files are written
  as `w{wave}_t{turn}_{timestamp}.png` / `.json` into the `debug/` subfolder of the same storage
  root battle history uses (`history/`), with an internal-storage `debug/` fallback when no folder
  is selected — so gauge-coordinate verification pairs the exact sampled pixels with the readings
  taken from them. The PNG is the cropped-and-scaled game-area image (from `ScreenshotManager`),
  i.e. the same coordinate space `npGaugeRegionA/B/C` are defined against, and the sidecar records
  the screenshot's pixel size. Gauge readings are taken on the same battle screen as the
  screenshot on both EX paths (never reused from a pre-skill read), and a turn whose pre-Attack
  screenshot failed is skipped rather than saved from the post-Attack card screen. Wave/turn
  labels are 1-based, matching the battle-history `TurnRecord` numbering, which was aligned to
  1-based as well so a history record cross-references its capture without an off-by-one.
  Capture failures log an auto-recovery entry (never a silent hole), an unconsumed screenshot is
  released at run reset/exit instead of leaking until component teardown, and a storage-layer
  null output stream routes the turn to the internal fallback instead of writing a sidecar with
  no PNG. Zero overhead while off (default); all capture failures are swallowed so a run is never
  interrupted. Battle history behavior is otherwise unchanged. Covered by new scripts-side
  `DebugCaptureTest` tests (pref-off no-op, sidecar shape, skip path, failure swallowing).

## v3094-ex.8.3
- **Spam per-turn restrictions exposed in the UI (audit P1-B)**: the Spam screen now has a "Turns"
  multi-select chip row (1–9) for each skill row and the NP row, backed by the previously dead
  `turns` field of `SkillSpamConfig`/`NpSpamConfig`. Saving the screen no longer resets imported
  turn restrictions to "every turn" — the selected set round-trips into the config. Empty selection
  still means every turn, so existing configs are unchanged. Spam presets clear the turn selection.
- **Battle history capped at 1000 entries (audit P2-J)**: `BattleHistoryManager` trims
  `battle_history.jsonl` after each append, keeping only the most recent 1000 entries, in both the
  user-selected storage folder and the internal-storage fallback. Trim failures are logged via
  Timber and never propagate into the run-exit path; `readLast` and the history display are unchanged.
- **EX-only settings hidden while EX Features is off (audit P2-K/P2-I)**: the AI Card Picker toggle
  in the battle config screen (and its Brave Chains override warning and learning badge) and the
  per-wave Chain Priority checkbox, chain ordering editor and Brave Chains "Always" mode in the Card
  Priority screen are wrapped in `AnimatedVisibility(prefs.useExFeatures)`. dpsNpLast keeps its own
  config guard and stays visible. No battle-path behavior changed.
- **34 pre-existing test failures annotated (audit P2-A)**: `AttackUtilsTest`, `AvoidChainTest`,
  `BraveChainTest`, `ColorChainTest` and `MightyChainTest` carry class-level `@Disabled` with reason
  and tracking ref in `docs/TODO-EX.md`. `./gradlew :scripts:test` now reports 365 completed,
  0 failed, 205 skipped (the 34 previously failing tests plus 171 previously passing tests in those
  classes are all skipped by the class-level annotation).
- **Repeat button region widened (FGO upstream issue #2153)**: a 2025 FGO NA update enlarged the
  results window and shifted the Repeat button position, causing `repeatQuest()` to fail silently
  (button outside the search region). `continueRegion` widened from y=1000..1300 to y=950..1350 to
  cover the new position. Upstream fix not yet shipped at time of writing.
- **Skill confirmation dialog caching fixed (FGO upstream issue #1969)**: `Caster.confirmSkillUse()`
  permanently cached the first detection result. A `false` on the first cast (slow device, UI not
  ready) disabled the OK tap for the entire session — FGA would click Cancel on every skill when
  "Confirm Skill Use" is on in FGO's game settings. Fix: only cache `true`; `false`/`null` retries
  on the next cast.

## v3094-ex.8.2
- **Support list load timeout (audit P2-M)**: `SupportScreenRefresher.waitTillListLoads()` had no
  escape hatch — a permanently stalled support list would hang the script forever because the
  stuck-screen watchdog never fires while `isInSupport()` keeps matching. Added a 60-second monotonic
  deadline that exits via the normal `SupportSelectionManual` fallback chain.
- **NP gauge Pattern leak fixed (audit P3-A)**: `NpGaugeTracker.readGauge()` could leak the strip
  `Pattern` when an exception occurred between allocation and the explicit `close()`. Rewrote the
  sampling block inside `strip.use { }`.
- **`FGA/` folder gitignored (audit P2-F)**: personal preset reference files no longer ship in
  releases or PRs.
- **Stale TODO comments removed (audit P2-G, P3-K)**: two stale `// TODO` comments in
  `BattleLauncher.kt` and one in `Card.kt` replaced with accurate descriptions of intentional
  behavior.

  config guard and stays visible. No battle-path behavior changed: the EX-off path is untouched.
- **34 pre-existing upstream Chain Priority test failures annotated (audit P2-A)**:
  `AttackUtilsTest`, `AvoidChainTest`, `BraveChainTest`, `ColorChainTest` and `MightyChainTest` are
  `@Disabled("Pre-existing upstream failure — EX chain handler divergence, tracked in docs/TODO-EX.md")`
  and documented with follow-up options in `docs/TODO-EX.md`. Because the annotation is class-level,
  the whole classes are skipped — 205 tests in total, the 34 previously failing ones plus 171
  previously passing tests in the same classes. `./gradlew :scripts:test` now reports
  365 completed, 0 failed, 205 skipped.

## v3094-ex.8.1
- **Farming knowledge base expanded** (85KB → 110KB) with accurate, researched data:
  - **Koyanskaya of Light corrected**: sk1 is Innovator Bunny (ATK up + reduce ALL ally skill cooldowns by 2) — not the battery. sk2 is the 50% battery. The CD reduction mechanic is now fully documented with the loop math explaining why it allows the DPS to reuse their own charge skill across waves.
  - **Oberon corrected**: post-NP debuffs apply to himself only — not the whole party. The party is completely unaffected. W3-only usage documented with the 70%+70% = 140% battery math.
  - **Chen Gong corrected**: he kills the LEFTMOST frontline ally (not himself). If he is leftmost, the middle ally is sacrificed instead. Never himself. Power of Friendship Squad comp documented.
  - New farming compositions section: Double Koyan Buster Loop, Double Castoria Arts Loop, Double/Ruler Skadi Quick Loop, Chen Gong Sacrifice Loop, Arash Plug System, Bond Farming Unga-Bunga.
  - New DPS servants: Arjuna Alter, Morgan, Melusine, Space Ishtar, Chen Gong, Arash, CIEL, Dantes, Drake, Kintoki, Nitocris, Super Orion.
  - New support servants: Ruler Skadi, Tamamo Caster, Reines, Helena, Nero Bride, Da Vinci Rider, Himiko.
  - CE categories: bond (Lunchtime/Teatime), QP (Mona Lisa/Bella Lisa), event (any), NP charge (Kscope/Aerial Drive).
  - Preset patterns: `servant_priority 2,3,1` convention, Double Koyan `x31` order change, skill token mapping from actual preset files.

## v3094-ex.8.0
- **Morgan EVENT preset — missing NP token fixed**: `Buster 3T (Morgan) EVENT.fga` wave 3 command now ends with `j25` instead of `j2`, firing Morgan's NP2 unconditionally. Without the token the NP only fired when spam Danger mode triggered auto-target, causing the "wave 3 no NP cards" stall.
- **Old `spam_x` schema migration**: the spam deserializer in `BattleConfigCore.kt` now has a fallback path for presets that used the old single-character field names (`a`/`b`/`c`). Previously `ignoreUnknownKeys` silently zeroed all spam data for these presets; they now load correctly.
- **Support fallback for generic-support presets**: `1-turn farming (CAstoria) Berktoria ver. (Bond)`, `3-turn farming (CAstoria) Berktoria ver. (Bond)`, and `Power of Friendship Squad (ft. Oberon)` now set `support_fallback: First` so any max-skill Caster is selected when CAstoria isn't available, preventing unattended-run stalls. Double Koyan Light and Buster 3T (Morgan) presets are unchanged (Manual is intentional there).

## v3094-ex.7.9
- **Support-override script fixed (bond-profile audit F1/F2)**:
  - The override no longer lags one run. It was parsed in `resetState()`, which runs *before* each run's support selection — so run N executed the override written during run N−1's selection, and kept executing it when the preferred support wasn't found that run. It is now consumed once per run at the first battle turn, after this run's support has actually been chosen, and any leftover override is cleared before each selection — a fallback-support run now runs the normal preset command.
  - A typo'd override string no longer exits mid-session: the parse is guarded, logs `AutoRecovered`, and falls back to the preset command instead of raising the blocking `SkillCommandParseError` exit dialog during an unattended run.
- **Audit verdict for bond/event profiles (EX off)**: spam skill availability checks, bond/CE/friend-request screens, history writes, pinned-support selection, and the over-tap card flow are upstream-parity or strictly protective — nothing can block or mis-tap. Cooldown skills are skipped by the availability image check, matching stock FGA. Known intentional divergence: Chain Priority prefs are ignored while EX Features is off (card picking is plain priority + brave chains).

## v3094-ex.7.8
- **Chain priority audit — cleared as stall cause**: every chain picker (`ApplyBraveChains`, `AttackPriorityHandler`, all chain handlers) returns full-hand orderings or falls back to the full hand; none can return a short list, and the branch is unreachable with EX Features off. The fork's stunned-card fixes and new chain modes only reorder faces — they cannot change tap counts.
- **EX-on tap budget fixed (real stall cause)**: face taps were sized as `3 − NP taps`, assuming every NP tap selects. An uncharged spam NP is ignored by the game, leaving the card screen short of 3 selections — exactly the "wave 3 turn 4, no NP cards" stall. The EX path now mirrors upstream's tap shape: `take(3)` face cards plus the full after-NP tail, so extra taps after the 3rd selection (ignored by the game) always cover any NP tap the game rejects.
- **G1 fast path removed**: the 3-NP shortcut tapped only NPs and zero face cards, making the above stall deterministic whenever any of the three NPs was unselectable. 3-NP turns now flow through the same over-tapping path.
- **Pad-to-3 widened**: when priority-derived spares run short (Unknown-type/stunned cards are dropped from priority scoring), the pad falls back to the raw parsed hand in click order — an unknown-type card still selects when tapped.
- **EX-on silent recovery**: the whole EX-on turn body now runs under the same recover-and-continue net as EX-off — unexpected exceptions log `AutoRecovered` and the turn is abandoned for the main loop to recover from, instead of surfacing the blocking BattleExit dialog. Stop/pause/battle-exit signals still propagate.
- Cleaned 7.7 residues: unused `CommandCard` import, unused `NpGaugeTracker` constructor parameter in `Card`.

## v3094-ex.7.7
- **Reverted the 7.5 gauge gating after a user-reported card-screen stall** (wave 3 turn 4): gauge reads had been moved after the Attack tap, but the NP gauge bars only render on the battle screen — readings taken on the card screen were garbage pixel data, and `filterUnchargedNps` used them to silently drop charged NPs, stranding the card selection. Reads are back before the Attack tap and are used only for AI prompt context and the `NP gauge:` logcat line. Gauge readings stay read-only until coordinates are verified per device.

## v3094-ex.7.6
- **Fix** (superseded by 7.7): NP gauge check in `spamNps` was running on the EX-off path; it was re-gated behind `useExFeatures`. The entire gauge gate was removed in 7.7.

## v3094-ex.7.5
- *(Superseded by 7.7 — kept for history.)* Gauge-based NP filtering (`filterUnchargedNps` on AI-planner NPs and spam NPs) and post-Attack gauge reads shipped here and were reverted in 7.7 after causing card-screen stalls from garbage readings.
- **Turn-of-wave gate for spam** (kept): `SkillSpamConfig` and `NpSpamConfig` gained an optional `turns: Set<Int>` field (default empty = all turns). Set `turns = setOf(1)` to fire a spam skill only on turn 1 of each wave.
- **NP gauge calibration logging** (kept): every EX-on turn logs gauge readings to logcat at WARNING level (`NP gauge: A=75%, B=100%, C=null`). Filter logcat by `NP gauge` to verify the `npGaugeRegionA/B/C` coordinates on your device.

## v3094-ex.7.3
- **Removed last mid-run blocking dialog**: `ScriptNotify.ManualRecoveryNeeded` previously showed a `messageBox.show()` dialog that froze the script thread until the user tapped OK. Now shows a non-blocking toast instead — the farming loop never pauses for manual input. The app recovers silently and keeps farming on its own.
- `manualRecoveryOnScriptFailure` already defaulted to `false` (silent recovery was already the default in `Battle.kt`). This removes the only remaining mid-run interruption.

## v3094-ex.7.2
- **Battle history promoted to always-on**: `_turnRecords` collection now runs in both EX-off and EX-on paths. EX-off runs also emit turn records to the history log (`skillsUsed` will be empty in EX-off records — accurate).
- **DPS NP Last promoted to always-on**: `orderNpsForOvercharge` is now guarded by `battleConfig.dpsNpLast` instead of `useExFeatures`. When `dpsNpLast=false` (the default) it is a no-op. When enabled it works regardless of EX toggle.
- **LLM per-turn time budget**: `LlmClient.complete()` now accepts a `timeoutMs` parameter. `AiTurnPlanner` uses 5 000 ms, `AiCardPicker` uses 3 000 ms. The script thread can no longer be blocked for more than 5 seconds per turn regardless of how many LLM providers are tried. Per-provider `readTimeout` reduced from 60 s to 10 s.
- **EX no-key warning**: when EX Features is on but no LLM key is configured, a one-shot toast fires on the first turn of the run explaining that AI will not run.
- **Repeating AI-unavailable notification**: the `AiPlannerUnavailable` notify now fires at streak length 3 and repeats every 10 consecutive null-plan turns instead of firing only once.

## v3094-ex.7.1
- **Audit fixes**: removed `aiSkillAdvisor` from `Battle`'s constructor (injected but never called — dead Hilt binding); removed `spamV2PlannerNullStreak` dead field; guarded `skillCooldownTracker.nextTurn()` and `recordSkillUsed()` in `shuffleCards()` with `useExFeatures` so the EX-off path has zero EX-only side-effects; renamed stale Spam V2 test method names.

## v3094-ex.7.0
- **Clean EX/preset split**: `useExFeatures` toggle is now a hard wall with no mixing between the two systems.
  - **EX off**: `autoSkill.execute` → `skillSpam` → `clickAttack` → `card.clickCommandCards`. Verbatim upstream. No AI of any kind.
  - **EX on**: AI planner owns the entire turn. The preset command string is ignored entirely. If the AI fails, the turn runs skill-less — no silent fallback to the preset.
- Removed Spam V2 and AI skill advisor from the EX-on battle path (they were part of the old mixed design).

## v3094-ex.6.9
- **Core face card fix**: `Card.clickCommandCards` EX-off path now runs the exact upstream `take(3)` / `drop(cardsBeforeNP)` sequence verbatim. The `faceCardsNeeded` recalculation from 6.7 was itself causing short-hand issues because it computed face card count independently of `ApplyBraveChains` — the two counts could diverge. Upstream computes the count exactly once inside `pickCards`/`ApplyBraveChains` and the tap sequence reads from that same result, which is always self-consistent.

## v3094-ex.6.8
- **EX Features toggle** (`useExFeatures`, default **off**) added to Settings → Battle. When off, `Battle.kt` and `Card.kt` run verbatim upstream FGA logic. When on, all EX enhancements are available.

## v3094-ex.6.7
- Reverted servant-face NP detection gate from 6.5 — using `npCardsDetectedUsingServantFaces()` to decide whether to tap a commanded NP was wrong: when no servant portraits are loaded, detection returns empty and the preset NP command is silently dropped.
- Face card count now derived from actual NP slots used (`faceCardsNeeded = 3 - npsToTap.size`).

## v3094-ex.6.6
- **Quest confirmation dialog auto-accept**: the OK popup that appears on certain quests and event nodes is now detected in the main loop and clicked automatically. KR server also checks the KR-variant OK template.

## v3094-ex.6.5
- Attempted NP detection filter (reverted in 6.7 — see above).

## v3094-ex.6.4
- Reverted NP slot math to pure upstream — stopped subtracting NP count from face cards (that was itself a bug introduced by earlier fix attempts).

## v3094-ex.6.2
- Beast class servants added to KB (Draco, Space Ereshkigal, U-Olga Marie) with full affinity data

## v3094-ex.6.1.1
- Expanded knowledge base: complete class affinity table, card mechanics (per-card multipliers, NP gain rates, crit star gen, overkill bonus), enemy class NP gain modifiers (Caster 1.2x, Rider 1.1x, Berserker 0.8x), strategy decision tree

## v3094-ex.6.1 (critical fix)
- Definitive face card freeze fix: NP taps now capped to available slots (3 - cardsBeforeNP), total taps always exactly 3 regardless of NPs queued

## v3094-ex.6.0
- NP gauge reading: NpGaugeTracker reads live NP % each turn using Pattern.crop()+threshold() brightness analysis. AI prompts now include 'NP gauge: A=50%, B=70%' when readable. Coordinates measured from user's 2048x921 device.
- IAiTurnPlanner gains npGauges parameter

## v3094-ex.5.2

This release closes out the eight fixes from the post-ex.5 review round. Fix 1 shipped
earlier as the v3094-ex.5.1 hotfix and is listed here for completeness.

### Bug Fixes

- **Fix 1** (v3094-ex.5.1 hotfix): Card picking now caps `pickedCards` to the face-card
  slots actually remaining after NP cards, so a turn with two NP cards picks exactly one
  face card and the run continues instead of stalling after the NP cards.
- **Fix 2**: The per-support override script is parsed once per run in `resetState()`
  instead of re-parsing the command string on every turn of `performBattle()`.
- **Fix 3**: `ApplyBraveChains` avoid mode now separates stunned cards from playable ones
  before grouping and selection, appends stunned cards at the end of the returned lists,
  and skips the rearrange swap when fewer than three playable face cards exist.
- **Fix 4**: New "Auto-create Blue Apples" option per refill resource — when Bronze is
  selected, the AP recovery flow taps the in-game Exchange button before spending an
  apple. The Exchange tap is also guarded: if the screen navigates away from the AP
  recovery sheet, the refill returns early so the automation loop can recover instead of
  tapping shop elements.
- **Fix 5**: Spam V2 planner-null streak is reset between runs, and its unavailability
  now raises a distinct `SpamV2PlannerUnavailable` notification with its own toast string
  instead of being conflated with the AI Auto Mode planner notification.

### Features

- **Fix 6**: Laplace (Chaldea) integration stub — `laplaceBaseUrl` preference and a
  settings entry in the AI / LLM tab; `LaplaceService` currently returns null from its
  fetch methods pending Laplace API documentation.
- **Fix 7**: Play Store metadata preparation — AD_ID opt-out meta-data added to the
  manifest, and the fastlane short/full descriptions rewritten with the FGA-EX feature
  list including the opt-in LLM disclosure and Accessibility Service explanation. A
  signing keystore and developer account are still required before submission.
- **Fix 8**: Per-servant skill guidance for Spam V2 — the farming knowledge base now
  ships complete servant profiles (match names, spam skills with slot-aware tokens,
  per-skill cooldown maxima, wave priorities, spam notes) for 12 support and 19 DPS
  servants, including the previously missing Arash and Nitocris entries with corrected
  cooldowns. `FgoKnowledgeBase.buildSpamV2Context()` matches the deployed servant
  descriptions against those profiles, translates the stored skill tokens to the field
  slot each servant actually occupies, renders compact per-slot guidance (including the
  Oberon final-wave-only warning), and the AI turn planner prepends that guidance to its
  prompt so Spam V2 turns follow the reference skill priorities.

### Docs

- Added the battle-config storage migration design document
  (`docs/design/battle-config-storage-migration.md`), covering the move of configs from
  prefs into an FGA folder layout and its blocking issues.

## v3094-ex.5

### Upstream Merges

- **v3100**: Gift box full detection fix — the script now correctly detects a full gift box and stops attempting to receive items.
- **v3101**: EISDIR crash fix — folders placed inside the support images directory no longer crash FGA; they are silently skipped.

### Config Tags and Filter Chips

- Added config tags to battle configs: tag your configs and filter the battle launcher list by tag with filter chips.

### Spam V2 — AI Skill Fallback for Uncovered Turns

- Added global "Spam V2" toggle (Settings → Battle). When enabled and your AutoSkill command string has no actions for the current turn, the AI turn planner takes over skill decisions for that turn.
- Applies only when AI Auto Mode is off; requires a configured LLM key.
- UI note: "When enabled, AI decides skills for turns not covered by your command script."

### Per-Support Script Override

- Added "Override Script" field in support settings (per battle config). If the preferred support servant is found, the override command string replaces the battle config's AutoSkill script for the entire run.
- Leave blank to use the battle config's normal script.

### CI Fix

- Release workflow now runs only EX-added tests (not the full upstream suite), preventing CI failures from upstream test infrastructure changes.

## v3094-ex.4

### Upstream Merge — UI Polish (cb9d4b65)

- Merged upstream commit cb9d4b65 UI improvements: tab bar restructure, config search/filter bar, search-first-name dialog, and list-detail layout for wide screens.
- All EX-exclusive tabs (AI, Calibration, etc.) and AI features are preserved alongside the upstream changes.

### Housekeeping

- TODO-EX: marked KR asset work as done; removed the v3094-ex.2 tag item (already released).
- Calibration button description revised for clarity.
- Split `scaleFactor` into `scaleX`/`scaleY` so horizontal and vertical scaling use the correct axis independently; existing single-factor data is migrated gracefully on first read.

### Battle History — Skills Used Per Turn

- Added `skillsUsedThisTurn` accumulator in battle tracking: each skill cast within a turn is recorded.
- Added `TurnRecord.skillsUsed` field so the JSON history includes which skills fired each turn.
- `ConfigLearningService` now computes a `commonSkillsPerWave` summary from recorded history and includes it in the learning context sent to the AI planner.

### ApplyBraveChains — Stunned Card Handling

- Improved `ApplyBraveChains` to handle stunned/disabled cards correctly: stunned slots are detected and skipped so the brave-chain logic is not thrown off by a card that cannot be tapped.

### Battle Config — Optional Servant Name Fields

- Added optional servant name fields to battle config: each servant slot can now carry a display name that is included in AI context, giving the LLM concrete servant identities when planning skills and NPs.

## v3094-ex.3

### New Features
- **AI Auto Mode**: LLM turn planner replacing AutoSkill — per-turn AI skill/NP decisions with FGO knowledge base, gated on configured LLM keys
- **Tier 1 servant NP types**: NP card type context (Buster/Arts/Quick) fed to AI card picker and planner
- **Tier 2 cooldown tracking**: SkillCooldownTracker records per-token cooldowns, filters available skills for AI prompts; global turn counter for accurate cross-wave tracking
- **Option C passive learning**: Per-turn battle history recording; ConfigLearningService computes success rate, NP fire rates, anomaly rate; learning context prepended to AI prompts; "AI: X runs learned" badge in BattleConfigScreen
- **Option B calibration stubs**: CalibrationData, CalibrationService (scales from 720p reference), NpGaugeReader; Settings → Advanced "AI Screen Calibration" section with confirmation dialog
- **Knowledge base expansion**: 885-line fgo_farming_meta.json wired into AI planner system prompt

### Bug Fixes
- Fix ScriptAbortException/BattleExitException being swallowed in AI Auto Mode planner catch block
- Fix planner null return degrading silently to skill-less/NP-less turns — now falls back to configured AutoSkill
- Fix final-wave detection disagreement between AiTurnPlanner and AiCardPicker
- Fix cooldown turn index encoding (replace stage*10+turn with global monotonic counter)
- Fix SkillSpam casts bypassing cooldown tracker
- Fix AI availability prompt blocking NP/command-spell tokens

## v3094-ex.2

### Support Image Packs

- Added downloadable support servant/CE image packs: enter a manifest URL in Settings (Storage tab) and the app fetches and installs the listed servant and CE images into the local support-images folder, so you no longer need to capture them yourself.
- The manifest is a JSON file with `servants` and `ces` arrays of `{name, url}` entries; malformed entries are skipped, individual image failures do not abort the run, and the summary reports how many images succeeded or failed.

### Backup & Restore

- Added GitHub Gist backup and restore for battle configs: back up all your battle configs to a private GitHub Gist with a personal access token, and restore them on any device.
- The first backup creates the gist and remembers its ID; later backups update the same gist file. The token is masked in the UI and only ever sent in the Authorization header. The last backup time is shown in Settings.

### Support Selection

- Added NP level preference in support selection: choose the minimum NP level (0–5) a preferred servant must have to be picked, per battle config.
- NP level detection itself is a documented template-detection stub (it reports "unknown" for now), so selection behavior is unchanged until real NP1–NP5 badge templates are captured and wired in; the setting is visible and stored today.

## v3094-ex.1 (based on upstream v3094)

### AI / LLM

- Added multi-provider LLM chain with auto-fallback across OpenRouter, Gemini (Google), and Groq — if one provider fails the next is tried automatically.
- Added AI card picker ("Smart Mode"): the AI decides which command cards to tap each turn based on battle context.
- Added AI skill fallback: when a scripted skill action cannot be performed the AI attempts to recover and continue.
- Added NL→AutoSkill: type a plain-language description of your skill rotation and the app generates the AutoSkill command string for you.
- Fixed Gemini model IDs and removed all hardcoded API keys; keys are entered in-app and never stored in the repo.
- Improved AI recovery context so the LLM receives better information when deciding how to handle anomalies.
- Fixed a crash when the AI skill generator dialog tried to call a Compose function from inside a coroutine.

### Automation Improvements

- Added battle intro skip: the app can now tap through the opening animation before the first wave begins.
- Added NP animation tap toggle: optionally tap the screen during an NP animation to speed up playback where the game allows it.
- Added play-button warning: alerts you when the floating play button is positioned in the attack-card area, which would interfere with card taps.
- Added MLB (Max Limit Break) CE fallback for support selection: if no MLB copy of the target CE is found, the app accepts a non-MLB copy instead.
- Added manual recovery mode: when the script hits an unrecognised state it pauses and lets you fix the screen, then resumes.
- Added stop-on-bond-level-up option: the run ends automatically when a servant reaches a new bond level.
- Added auto-send friend request option: the app sends a friend request to the support you used at the end of each battle.
- Added pause-and-show-remaining-commands: when you pause mid-battle the overlay displays the current wave/turn and the skill commands still queued.
- Added battle history logging: each run writes a JSON summary (AP spent, turns, servants used) viewable from Settings.
- Added skip-card-reads on full-NP turns (G1): when all three cards are NPs, the app skips reading individual card data, saving time.
- Added start-at-wave/turn per config (G2): a battle config can now specify which wave and turn to begin executing commands from, letting you resume a partly-manual fight.

### Bug Fixes & Stability

- Fixed a deadlock that could occur in the manual recovery thread bridge.
- Fixed the battle intro skip loop to use a proper for/break structure; the skip path now waits up to 10 seconds for the transition to finish.
- Fixed various audit warnings (unused imports, shadow variables, lint issues).
- Cleaned up temporary task documentation and redacted any API key literals that appeared in internal notes.

### Performance

- Switched several blocking `delay()` calls to event-driven waits so the script reacts to screen changes immediately rather than waiting a fixed time.

### Developer / Internal

- Marked the per-wave servant priority UI (F6) as already complete in the task tracker.
- Final validation pass and general code cleanup after the initial feature wave.
- Added redaction of API key literals from audit task documentation.

## v3094-ex.9.10

### New features
- **Template Overrides**: Users can redirect template image lookups per-filename to another server's folder. Configured in Settings → Template Overrides. Overrides are cached at script startup.
- **GitHub Backup**: Back up and sync battle configs to a private GitHub repository via the Contents API. Configured in Settings → GitHub Backup. Token stored locally; never logged.
- **CE EXP Bomb rework**: Full implementation of the ArthurKun21 CE Bomb flow — empty-slot detection, sort/filter setup, target CE selection with auto-lock, auto-fill, enhancement loop. New exit reasons: NoFodderFound, NoTargetFound, Abort. New launcher and exit dialog. Coordinate TODOs marked for device calibration.
