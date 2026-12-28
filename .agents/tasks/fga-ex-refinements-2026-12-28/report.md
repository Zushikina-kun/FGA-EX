# FGA-EX Refinements Investigation Report

**Date:** 2026-12-28  
**Scope:** Enemy threat detection, spam/danger feature gaps, UI/UX audit, feature completeness, code quality

---

## Executive Summary

FGA-EX currently detects "dangerous" enemies only via a binary image match (Danger `!` icon or Servant crown). It has no HP bar fill reading, no numeric HP OCR, and no threat-score computation. The NP gauge reader (`NpGaugeTracker`) is implemented in scripts but reads unverified per-device coordinates, making its output unreliable. `CalibrationService.detectEnemyClass()` and `estimateNpGaugePercent()` are explicitly stubbed to return `null`. The EX AI turn planner is wave-aware (`isFinalWave`) but has no "danger zone" or high-HP heuristic — it escalates at the final wave only. Spam logic is wave- and turn-gated but target-agnostic (it fires on whoever the AutoChooseTarget picked, not on measured HP).

**Two additional design constraints apply to all targeting and buff-focusing design in this report:**
1. **Target the enemy with the largest current HP** (highest HP bar fill) — this is the primary sort key for attack direction, NP aiming, and face-card selection. It supersedes the current rightmost-last heuristic when HP fill data is available.
2. **Direct offensive buffs at the main DPS servant** — ATK up, NP damage up, Buster/Arts/Quick up, etc. should go to the primary damage dealer. The system must be able to identify which servant that is (user-designated, or inferred from NP type and servant priority settings).

UI/UX gaps are mostly minor: one placeholder string (`p_laplace_fetch_team`), the calibration UI misleads users with "NP gauge reading not yet active", and several EX-only settings have generic `TouchApp` icons instead of descriptive ones. Feature completeness is good — the main open items in `TODO-EX.md` match what the codebase shows (NP level templates, CalibrationService wiring, Laplace API). No silent stall risks were found that are not already guarded; the most dangerous remaining path is `NpGaugeTracker` returning stale readings if coordinate constants ever drift.

---

## 1. AI Battle Logic — Enemy Threat Detection

### 1.1 What Screen Information Is Currently Read

**Enemy targeting:**  
`AutoChooseTarget.kt` (`scripts/modules/AutoChooseTarget.kt`) scans each `EnemyTarget` position (A, B, C) and checks two template matches per position:
- `Images.TargetDanger` in `locations.battle.dangerRegion(enemy)` — the `!` charge-bar icon
- `Images.TargetServant` in `locations.battle.dangerRegion(enemy)` — the servant crown

It then clicks the **last** (rightmost) priority target found, since FGO places the strongest enemy at position C (rightmost). This logic is identical to the ArthurKun21 fork's approach documented at [arthurkun21.github.io](https://arthurkun21.github.io/FGA-Preview-Build/scripts/in-battle/skill-system/auto-target/).

**HP bars:**  
No HP bar fill reading exists anywhere in FGA-EX. `CalibrationService.estimateNpGaugePercent()` exists but returns `null` permanently (`CalibrationService.kt` line 95). `CalibrationService.detectEnemyClass()` similarly returns `null` (line 105). `NpGaugeReader.kt` wraps these stubs and always returns `{"A": null, "B": null, "C": null}`.

**NP gauge:**  
`NpGaugeTracker.kt` (scripts side) performs a real brightness-threshold pixel scan across 20 horizontal slices of the NP gauge region. The coordinates (`npGaugeRegionA/B/C` from `BattleScreenLocations`) are hardcoded from a specific test device. The result feeds the AI planner prompt ("NP gauge: A=75%, B=100%") but is explicitly not used to gate NP taps due to coordinate unreliability. The app-side `NpGaugeReader` / `CalibrationService` path is entirely separate from the scripts-side `NpGaugeTracker` and is not currently wired into any battle path (`TODO-EX.md` calibration checklist items remain open).

**Enemy count / type:**  
Not read at runtime. Enemy class is not detected. Wave number is tracked (`state.stage`). The number of enemies per wave is not tracked — the app does not know if the current wave has 1, 2, or 3 enemies.

### 1.2 OpenCV Approaches for HP Bar Fill Detection

The standard industry approach for HP bar fill detection (confirmed by multiple open-source bots: [league-healthbar-detection](https://github.com/szymonszymonszymonv/league-healthbar-detection), [Hero-Siege-Heal-Bot](https://github.com/herosiege-b/Hero-Siege-Heal-Bot), [l2-cv-bot](https://github.com/Namuro/l2-cv-bot), [pixel-dungeon-bot](https://github.com/Asventalis/pixel-dungeon-bot)) is:

1. **Fixed region crop:** Define the HP bar's bounding rectangle in screen coordinates. FGO's enemy HP bar sits above each enemy portrait at a fixed vertical band in the battle screen (~y=160-175 at 720p based on the reference coordinates in `CalibrationService` for `REF_ENEMY_1/2/3`).  
2. **HSV color filter:** FGO's HP bar uses a specific green-to-red gradient. Threshold the cropped strip in HSV space to isolate the "lit" color range. The filled portion is green (HSV approximately H=70-120), the depleted portion is dark red or black.  
3. **Column scan:** Count lit pixels from the left edge. The fraction `litPixels / totalWidth` gives the fill percentage. FGA-EX's existing `NpGaugeTracker` already does this via `threshold(BRIGHTNESS_THRESHOLD).isWhite()` per slice — the same approach applies to enemy HP bars.  
4. **Coordinate concerns:** At 720p the enemy HP bars are approximately at:  
   - Enemy 1 (left): `Rect(100, 155, 290, 170)`  
   - Enemy 2 (center): `Rect(490, 155, 680, 170)`  
   - Enemy 3 (right): `Rect(880, 155, 1070, 170)`  
   These need real-device verification, the same way `npGaugeRegionA/B/C` need it.  
5. **FGA-EX infrastructure fit:** `libautomata`'s `Region.getPattern()` → `Pattern.crop()` → `Pattern.threshold()` pipeline already supports this. The only new code would be `EnemyHpTracker.kt` mirroring `NpGaugeTracker.kt`.

**Template matching alternative:** Match a "full bar" and "empty bar" template to anchor the HP region. This handles layout shifts but requires additional assets. For farming automation where enemy positions are fixed, the coordinate approach is simpler and more robust.

### 1.3 Tesseract OCR for Numeric HP

FGO does display numeric HP values above each enemy when the battle screen is active (shown as large digits in the HP pool). OCR is technically feasible. Practical constraints:

- FGA-EX already has an `OcrService` interface (implemented in `app`) used for card/skill reading, so the infrastructure exists.
- The numbers are rendered in a large white font against a dark background — good OCR contrast.
- HP values can be in the millions for boss enemies, requiring robust digit segmentation.
- OCR adds per-frame latency (~50-150ms on modern devices for a small crop).
- The ArthurKun21 fork considered PaddleOCR for NP level badges but rejected it due to 20-40MB APK size cost (`TODO-EX.md`). Tesseract has a similar footprint unless the trained data is stripped to digits only.
- **Recommendation:** Pixel-fill estimation (Section 1.2) is sufficient for threat scoring. OCR is not needed unless the product requires exact HP numbers for display.

### 1.4 Current EX AI Card-Picking Logic and Enemy Awareness

**Battle.kt** (`performBattle()`):  
- EX-on path: calls `aiTurnPlannerHolder.planner.planTurn(stage, turn, deployedServants, npCardTypes, isFinalWave, waveCount, availableSkills, npGauges)`.  
- `isFinalWave` = `state.stage >= battleConfig.maxWaves - 1`. This is the only wave-based heuristic. No per-wave HP or enemy-class context is passed.  
- `npGauges` are passed but noted as "unverified" in the prompt — the LLM is told to treat them as advisory.

**AiTurnPlanner.kt** (prompt construction):  
- System prompt: wave strategy is "early = build NP gauge; final wave = use ALL batteries and fire all NPs."  
- Oberon restriction is hardcoded: "NEVER fire Oberon NP except on the final wave."  
- No enemy HP, no enemy class, no "this wave has a tanky boss" context in any part of the prompt.

**Card.kt** (`pickCards()`):  
- EX-off path: upstream `ApplyBraveChains` only, completely enemy-unaware.  
- EX-on path: AI card picker (`AiCardPicker.kt`) receives `cards`, `npCards`, `stage`, `turn`, `servantNpTypes`, `isFinalWave`, `waveCount`, `braveChainEnum`. No enemy HP context.  
- `AiCardPicker.kt` prompt: selects cards by affinity (Weak = 2× damage), NP gain (Arts on early waves), or Buster (final wave). No concept of "tank enemy that needs concentrated DPS."

**AutoChooseTarget.kt:**  
Operates purely on Danger/Servant icon templates. It correctly prioritizes the rightmost Danger/Servant target. It runs before skills fire but after the previous wave ends — so wave 2/3 targeting picks up on new enemies' Danger icons as soon as they appear. No HP threshold exists.

**Gap summary:** The AI planner and card picker are wave-aware (early vs. final) but completely blind to per-enemy HP. When wave 3 has one tanky boss enemy and two weak minions, the system cannot focus DPS on the boss vs. the minions beyond what the class affinity "Weak" card check provides.

### 1.5 Threat Score and Targeting Rule

**Primary targeting rule (design constraint):** Always direct NPs and face cards at the enemy with the **largest current HP fill**. This replaces the current "rightmost Danger/Servant icon" heuristic as the primary sort key when HP data is available. The existing rightmost-last logic remains the fallback when HP reading fails (all slots null).

A lightweight threat score per enemy slot encodes this rule:

```
threatScore(slot) = hpFillPercent(slot) * waveMultiplier(stage) * dangerBonus(slot)
```

Where:
- `hpFillPercent(slot)` = output of `EnemyHpTracker.readGauge(slot)` (0–100). **This is the primary sort key.** An enemy with 95% HP fill scores higher than one with 20% fill regardless of position.
- `waveMultiplier(stage)` = 1.0 for wave 1, 1.5 for wave 2, 2.0 for wave 3 (boss waves amplify the HP signal so the system concentrates DPS harder when it matters most).
- `dangerBonus(slot)` = 1.3 when a Danger `!` icon is detected on that slot (via the existing `AutoChooseTarget.isPriorityTarget()` check), 1.0 otherwise. The Danger icon is an in-game signal that the enemy's charge bar is nearly full — combining it with HP fill gives a more complete threat picture.

Practical targeting logic:
- Compute `threatScore` for all three slots.
- Select `argmax(threatScore)` as the target.
- If the winning margin over the second-highest score is less than 10 points (e.g., two enemies at nearly equal HP), retain the current rightmost-last tie-break.
- Pass the highest-threat slot to both `AutoChooseTarget` (to click the correct enemy target button) and to `AiTurnPlanner`'s prompt: `"Enemy HP fill: A=90%, B=5%, C=100%. Highest threat: slot C (100%). Direct NPs and face cards at slot C."`

This approach is feasible today given the existing `NpGaugeTracker` pipeline and `AutoChooseTarget` infrastructure. The main blocker is per-device coordinate verification for enemy HP bar regions.

### 1.6 Research: What Similar Projects Do

- **Upstream FGA / ArthurKun21 fork:** Template-based Danger/Servant icon matching only. No HP bar quantification. The ArthurKun21 fork extended targeting to 6-enemy formations and added extended formation templates. Neither fork reads HP fill levels.
- **FGO-Lua bots (SSShooter fork):** Screen template matching at fixed coordinates, no CV HP parsing.  
- **Game automation industry (OpenCV bots for other games):** The standard pattern — used in [league-healthbar-detection](https://github.com/szymonszymonszymonv/league-healthbar-detection), [l2-cv-bot](https://github.com/Namuro/l2-cv-bot), [pixel-dungeon-bot](https://github.com/Asventalis/pixel-dungeon-bot) — is HSV color mask + contour width to infer fill percentage from a fixed region. This is directly portable to FGA-EX's `libautomata` `Pattern`/`Region` API since the same threshold-and-count approach is already in `NpGaugeTracker`.
- **WoW/MOBA bots:** Some use YOLOv8 or pixel classifiers for enemy identification. This is overkill for FGO's fixed-layout battle screen.

**Feasibility verdict:** An `EnemyHpTracker` mirroring `NpGaugeTracker` is the most practical path, using the same brightness-threshold fill estimation. HSV filtering for the green HP bar color would improve accuracy. The result feeds the AI prompt as text ("Enemy HP fill: A=85%, B=5%, C=100%. Highest threat: C. Direct NPs and face cards at C."), implementing the design constraint that **the highest-HP enemy is the primary attack target**. The existing `AutoChooseTarget` infrastructure handles the actual click; the new data only changes which slot it selects.

---

## 2. Spam / Danger Feature Audit

### 2.1 Wave Awareness

`SkillSpam.spamSkills()` checks `(state.stage + 1) in skillSpamConfig.waves` and `(state.turn + 1) in skillSpamConfig.turns` per servant. This is correct and working. The UI exposes wave selection (chips 1–3) and turn selection (chips 1–9) per skill per servant (`SpamScreen.kt`, wired via `NpSpamState.waves`/`turns` and `SkillSpamState.waves`/`turns`).

**Gap:** Wave/turn restriction is fully functional, but the spam config has no concept of "escalate on this wave if enemy HP is above threshold." If a tanky enemy on wave 3 is not killed in turn 1, there is no mechanism to re-fire batteries or NPs on turn 2 of that wave based on observed progress.

### 2.2 Danger Mode

`SpamEnum.Danger` exists and is exposed in the UI (`p_spam_danger` string). `Caster.canSpam()` distinguishes `SpamEnum.Spam` (always fire if available) from `SpamEnum.Danger` (fire only if `autoChooseTarget` mode is active and a danger target is currently selected). The Spam screen's summary string `p_spam_summary` = "Danger mode requires Auto-targeting."

**Gap:** `SpamEnum.Danger` fires when ANY danger target exists, not specifically when an enemy with high HP is detected. If enemies 1 and 2 are mobs with Danger icons but enemy 3 is the boss without a Danger icon yet (bar not full), Danger mode may fire skills at the wrong time or not at all when most needed.

### 2.3 AI Auto Mode Wave Aggression

`AiTurnPlanner.kt` system prompt: "early waves = build NP gauge; final wave = use ALL available batteries and fire all NPs." The boundary is binary: not-final vs. final. There is no "wave 2 is harder than wave 1, escalate partially" instruction. The LLM receives `stage + 1 of waveCount` and `isFinalWave`, so a 3-wave quest's wave 2 is treated identically to wave 1 from the AI's perspective, except the user prompt says "early wave: use NP battery skills to charge the DPS."

**Recommended fix:** Add a `waveDifficulty` hint in the prompt: "Wave 2 of 3 (penultimate — enemy HP may be higher, consider saving one battery for final wave vs. spending all now)." This requires no new pref.

### 2.4 DPS Identification for Buff Focusing

**Design constraint:** Offensive buffs (ATK up, NP damage up, Buster/Arts/Quick up, etc.) must go to the **main DPS servant** — the primary damage dealer in the team.

**Current codebase state:**  
The `SkillSpamConfig.target` field (`SkillSpamTarget`) offers fixed targeting options: `None`, `Self`, `Slot1`, `Slot2`, `Slot3`, `Left`, `Right`. The user manually sets each skill's target in the Spam screen. There is no "main DPS" concept anywhere in `SkillSpam.kt`, `Battle.kt`, or the AI planner prompt — the AI is told servant NP types (Buster/Arts/Quick) and field slot positions, but not which servant is the designated DPS.

The closest existing mechanism is `battleConfig.servantPriority` (a `ServantPriorityPerWave` list). When `useServantPriority` is enabled, `FaceCardPriority.sort()` and `orderNpsForOvercharge()` use the first entry in `servantPriority.atWave(waveIndex)` as the highest-priority servant. This is effectively the DPS slot, but it is only used for card ordering and NP overcharge ordering — not for skill targeting.

**How to identify the main DPS (three options, ordered by cost):**

1. **Explicit user designation (cheapest, most reliable):** Add a `mainDpsSlot: TeamSlot?` field to `IBattleConfig`. Expose it in the battle config UI as a "Main DPS" dropdown (Servant 1 / 2 / 3 / Auto). This is the clearest signal and requires no inference.

2. **Infer from servant priority (zero new pref):** When `useServantPriority` is enabled, treat `servantPriority.atWave(waveIndex).firstOrNull()` as the DPS for that wave. This is already the semantically correct choice — the user ordered servants by priority, and the highest-priority servant is the DPS. No new pref needed; `Battle.kt` and `AiTurnPlanner` can read `servantPriority` and `useServantPriority` directly from `battleConfig`.

3. **Infer from NP type (weakest, good fallback):** Among deployed servants, prefer the one with a Buster NP as DPS (Buster is the dominant farming NP type). If multiple Buster NP servants are deployed, prefer the one in the slot listed first in `servantPriority`. Use this as a fallback when `useServantPriority` is false and no explicit designation exists.

**Recommended approach:** Option 2 as the primary path (zero new pref, semantically sound), option 1 as an enhancement. Option 3 as a fallback when servant priority is not configured.

**AI planner prompt change:**  
`AiTurnPlanner.kt` currently passes `npCardTypes` (field slot → enriched description like "Castoria (ArtsNP)") but does not label any servant as "main DPS." The addition is one line in the user prompt:

```
"Main DPS this wave: slot [X] ([servant name]). Direct ATK up, NP damage up, and other offensive buffs at this servant."
```

This tells the LLM which servant to target when constructing skill token strings like `a1` (use skill a, target servant in slot 1).

**SkillSpam change:**  
`SkillSpamConfig` currently has a fixed `target: SkillSpamTarget`. To encode "main DPS" without a new enum value, add `SkillSpamTarget.MainDps` that resolves at runtime to the field slot of the DPS servant (inferred from servant priority or the new explicit pref). `SkillSpam.determineTarget()` already handles all current `SkillSpamTarget` cases and would add one more branch. The UI Spam screen `SelectTarget` dropdown would add "Main DPS" as an entry.

### 2.5 Spam V2 and KB Coverage

`FgoKnowledgeBase.buildSpamV2Context()` matches deployed servant descriptions against the KB's servant profiles using alias matching. This path is active and correct. The KB's `spam_skills` field lists the token letters (e.g., `["a", "c"]` for Castoria) but does not encode "these skills go on the DPS." The KB could add a `buff_target: "dps"` annotation per skill to let `buildSpamV2Context()` generate guidance like "S1 (50% battery) → target the main DPS." Known gap from `TODO-EX.md`: multi-mapping support scripts is not implemented.

---

## 3. UI/UX Audit

### 3.1 Placeholder Strings

`localized.xml` line 791:
```xml
<string name="p_laplace_fetch_team">Fetch Team Comp (placeholder)</string>
```
This string is visible if the Laplace fetch button is shown in the UI. `LaplaceService.kt` returns `null` from both methods — but the button text says "(placeholder)" which should not appear in a released app.

### 3.2 Calibration UI Misleading Text

`localized.xml`:
```xml
<string name="ai_calibration_status_calibrated">Screen dimensions saved (%1$dx%2$d). NP gauge reading not yet active.</string>
<string name="ai_calibration_description">…Full NP gauge reading also requires a battle screenshot — tap Run during a battle for best results.</string>
<string name="ai_calibration_confirm_message">This will save your screen dimensions for coordinate scaling. NP gauge reading is not yet active.</string>
```
Users see "NP gauge reading not yet active" after running calibration. This is accurate but potentially confusing alongside `NpGaugeTracker`, which does fire (logging `NP gauge: A=75%` to logcat). Two parallel gauge-reading paths exist: the scripts-side `NpGaugeTracker` (always active, reads from hardcoded coordinates) and the app-side `NpGaugeReader` / `CalibrationService` path (always returns `null`). The calibration UI only controls the second path. This two-path architecture is not explained anywhere in the UI.

### 3.3 `useExFeatures` Toggle Icon

`BattleGroup.kt`: `prefs.useExFeatures.SwitchPreference(... icon = icon(Icons.Default.TouchApp))`. Same `TouchApp` icon used for `manualRecoveryOnScriptFailure`, `useAiAutoMode`, `useSpamV2`, `useAiSkillFallback`, and `enableStuckDetection`. These five settings all share the same generic tap icon, which makes them visually indistinct in the settings list.

### 3.4 Spam Screen — No Explanation of "Danger" vs "Spam"

`SpamScreen.kt` renders `SpamEnum` entries via `SelectSpamMode` → `listDialog`. The only text shown for each mode is its string resource: "None", "Spam", "Danger". There is no inline description of what "Danger" means without reading the supporting help or hover text. The `p_spam_summary` string "Danger mode requires Auto-targeting" only appears in the main spam toggle, not next to the per-skill spam mode selector.

### 3.5 `useAiAutoMode` Toggle Hidden Until LLM Configured

`BattleGroup.kt`: `AnimatedVisibility(llmConfigured)` wraps both `useAiAutoMode` and `useSpamV2`. A new user who hasn't configured an LLM key will not see these toggles at all, with no indication they exist. No "configure LLM to unlock" hint is shown.

### 3.6 String Inconsistencies

- `p_spam_waves` = "Waves" but `spam_turns_summary` = "Turns within the wave — empty means every turn". The waves field has no equivalent hint explaining "empty means all waves."
- `p_prefer_min_np_level_summary` = "Min NP level for support (requires template capture — currently inactive)". This correctly flags the feature as inactive, but NP level detection templates are marked TODO in `TODO-EX.md` with no timeline indication in the UI.
- Material name typos: `mat_monument_asssassin` and `mat_piece_asssassin` have three `s` characters (confirmed in XML). These are display strings, not keys, so they won't cause runtime errors but would appear in mat tracking logs.

### 3.7 Missing Summary for `SkillMakerSpecialTargetsWarning`

`localized.xml` line ~590: `<string name="skill_maker_special_targets_warning">Servants with special skills</string>`. This string labels a section header with no description of what "special" means or what to do differently.

---

## 4. Feature Completeness Audit

### 4.1 TODO-EX.md vs. Codebase

| TODO-EX.md item | Codebase status |
|---|---|
| NP level templates (NP1–NP5 badges) | `preferMinNpLevel` pref exists, UI string says "currently inactive". Templates missing — detection returns null. **Open.** |
| PaddleOCR NP level reading | Deferred. No code. **Deferred by design.** |
| Multi-mapping support scripts | No implementation. `TODO-EX.md` says "still TODO". **Open.** |
| Laplace integration | `LaplaceService.kt` stub exists, returns null from both methods. Settings entry visible. `p_laplace_fetch_team` placeholder string in XML. **Stub only.** |
| Battle-config storage migration | Design doc at `docs/design/battle-config-storage-migration.md`. No implementation. **Open.** |
| Wire NpGaugeReader into AiTurnPlanner context | The scripts-side `NpGaugeTracker` is wired; the app-side `NpGaugeReader`/`CalibrationService` path is NOT wired. `TODO-EX.md` calibration checklist items "Wire NpGaugeReader output into AiTurnPlanner context" and "Wire NpGaugeReader output into AiCardPicker context" remain open. **Open.** |
| Implement real enemy class detection in CalibrationService | `detectEnemyClass()` returns null. **Open.** |
| F-Droid metadata | No implementation. **Open.** |
| Play Store signing keystore | Outside code scope. **Open (manual).** |

### 4.2 Dead Prefs / UI Without Wiring

- **`preferMinNpLevel` pref:** UI visible (`p_prefer_min_np_level_summary`). Template images for NP1–NP5 badges not captured → detection always null. The pref has no effect at runtime.
- **`laplaceBaseUrl` pref:** Setting visible in LLM group. `LaplaceService` always returns null. The URL is stored but never used.
- **CalibrationService** `estimateNpGaugePercent()` / `detectEnemyClass()`: Both return null. `NpGaugeReader` delegates to them and also always returns null. The `NpGaugeReader` class is only referenced in `CalibrationViewModel` (for the settings screen display) — it is NOT injected anywhere in the battle path.

### 4.3 Chain Priority Test Divergence

`TODO-EX.md` documents 205 tests in 5 upstream test classes skipped via `@Disabled`. Of these, 34 were previously failing due to EX chain handler divergence, and 171 were previously passing tests in the same classes that are now also skipped. The 171 previously-passing tests are collateral damage from the class-level annotation. These should be migrated to EX-aware tests or the annotation should be method-level.

---

## 5. General Code Quality

### 5.1 Stale TODOs

- `Card.kt` line 308: `// TODO: Use this to filter NPs for chain planning once NP card detection is reliable.` — The `NPUsage.detected()` and `Set<CommandCard.NP>.detected()` methods exist and are used in the EX chain-priority path. This TODO is partially stale — the detection gating works for chain priority but is deliberately disabled for the main NP tap path due to the 7.5/7.6 regression. The comment could be more precise.
- `Caster.kt` line 28: `// TODO: Shouldn't be here ideally.` — Unclear and stale without context.
- `MaterialsTracker.kt` line 46: `// TODO: Make the search region smaller` — This is a performance hint, not a correctness issue.
- `Refill.kt` line 42: `// TODO check for OK image between each resource` — Minor, non-blocking.

### 5.2 Two Parallel NP Gauge Reading Paths

The app has two completely separate NP gauge systems:

1. **Scripts-side:** `NpGaugeTracker` → reads from `BattleScreenLocations.npGaugeRegionA/B/C` → pixel brightness threshold → feeds `AiTurnPlanner` via `npGauges` parameter. **Active but coordinates unverified per-device.**
2. **App-side:** `NpGaugeReader` → `CalibrationService.estimateNpGaugePercent()` → always `null`. **Exists but completely dead.**

The calibration UI `CalibrationGroup.kt` stores `deviceWidth`/`deviceHeight` via `CalibrationService.runCalibration()` and updates `npGaugeRegionA/B/C` on the app-side `CalibrationData`, but this data is never consumed by the scripts-side `NpGaugeTracker`, which reads from `BattleScreenLocations` directly. The two paths do not share data.

**Risk:** This architecture invites confusion when implementing the "wire NpGaugeReader into AiTurnPlanner" TODO. The correct path is to have `BattleScreenLocations.npGaugeRegionA/B/C` read from `CalibrationData` (scaling the 720p reference rectangles) so both paths converge. As of now, the scripts side reads from fixed locations, not calibration data.

### 5.3 Null Safety in EX AI Path

`Battle.kt`'s EX-on body is wrapped in a top-level `try/catch` that logs `AutoRecovered` and continues. `AiTurnPlanner.planTurn()` returns null on any failure. `AiCardPicker.pick()` falls through to `priority.sort()` on failure. These are correct defensive patterns. No silent stall risk was found in the EX AI path.

The `NpGaugeTracker.readGauge()` method correctly wraps everything in `try/catch` and returns `null` on failure. The `strip.use { }` pattern correctly handles resource cleanup.

### 5.4 `FieldSlot.else` Branch in NpGaugeTracker

`NpGaugeTracker.readGauge()` has an `else -> return null` branch for `FieldSlot`. As of the current codebase, `FieldSlot` only has `A`, `B`, `C`, and a `D` slot (for the sub-member bench). The `else` correctly handles `D` returning null. No issue.

### 5.5 Potential Performance Issue: Debug Capture in EX-Off Path

`Battle.kt` calls `debugCapture.captureBattleScreen()` and `debugCapture.captureTurn(...)` in the EX-off path. `DebugCapture` is guarded by `prefs.debugCapture` (default false), so there is zero overhead when disabled. No issue.

### 5.6 `SkillSpam.spamSkills()` Has No Danger-Target Awareness for the AI Path

When EX is ON, `skillSpam.spamSkills()` runs after the AI planner fires skills (`Battle.kt` line ~220). The spam config uses `SpamEnum.Danger` to gate on whether `autoChooseTarget` is active. The EX AI planner also fires skills. There is no mechanism to prevent double-casting the same skill from both the AI planner's output and the spam config in the same turn. The cooldown tracker `skillCooldownTracker.recordSkillUsed()` is called from both `AutoSkill.executeCommand()` and `SkillSpam.spamSkills()`, so at least cooldowns are tracked, but the possibility of a skill being queued by both systems (especially battery skills) could cause the AI to suggest a skill the spam already fired.

**Risk level:** Medium. The cooldown tracker only marks the skill unavailable AFTER it fires; it does not pre-check whether the spam will also fire the same skill this turn. If the AI queues "use skill a" and the spam also fires skill a on the same turn, the second cast is wasted (the skill is already on cooldown by the time spam runs). The game will silently ignore the second tap if the cooldown icon is displayed.

---

## 6. Recommendations by Priority

### P1 — Directly Addresses User Request

**P1-A: Enemy HP bar fill detection (EnemyHpTracker)**
Add `EnemyHpTracker.kt` in `scripts/modules/` mirroring `NpGaugeTracker.kt`. Define three region constants for enemy HP bars in `BattleScreenLocations` (at 720p: approximately y=155-170 at the x ranges matching the existing `REF_ENEMY_*` rectangles in `CalibrationService`). Use HSV color filtering rather than pure brightness threshold — the HP bar's green color is more discriminating than raw brightness. Feed the result into `AiTurnPlanner`'s prompt: "Enemy HP fill: A=85%, B=5%, C=100%. **Highest threat: C. Direct NPs and face cards at C.**" This implements the design constraint that **the enemy with the largest current HP fill is the primary attack target** in every wave.

**P1-B: HP-based target selection in AutoChooseTarget**
Modify `AutoChooseTarget.choose()` to call `EnemyHpTracker.readAll()` and compute the threat score from Section 1.5 when HP data is available. Fall back to the current rightmost Danger/Servant icon heuristic when all HP readings are null. The selected slot is stored in `BattleState.chosenTarget` (already tracked) and passed to `AiTurnPlanner`'s prompt. This makes the highest-HP enemy the primary target for NPs and face cards.

**P1-C: Main DPS identification and buff focusing**
Implement the DPS identification approach from Section 2.4:
- Use `servantPriority.atWave(waveIndex).firstOrNull()` as the DPS `TeamSlot` when `useServantPriority` is enabled (zero new pref, correct semantics).
- Optionally add an explicit `mainDpsSlot: TeamSlot?` field to `IBattleConfig` for configurations that do not use servant priority ordering.
- In `AiTurnPlanner.kt`, append one line to the user prompt: "Main DPS this wave: slot [X] ([servant name]). Direct ATK up, NP damage up, and offensive buffs at this servant."
- Add `SkillSpamTarget.MainDps` to the enum. `SkillSpam.determineTarget()` resolves it to the DPS field slot at runtime. Expose as "Main DPS" in the Spam screen's target dropdown.
- Add `buff_target: "dps"` annotations to the relevant skills in `fgo_farming_meta.json` (battery skills, ATK up, etc.) so `buildSpamV2Context()` generates targeting guidance.

**P1-D: Wave-stratification in AI prompt**
Modify `AiTurnPlanner.kt` to send a richer wave context: "Wave 2 of 3 (penultimate — enemy HP typically higher than wave 1; direct all NPs at the highest-HP enemy)." The existing enemy HP fill text from P1-A provides the data; this change makes the instruction explicit. Single prompt string change, no new pref.

**P1-E: Danger mode HP threshold**
Extend `SpamEnum.Danger` to trigger when the highest-scoring enemy's HP fill exceeds a configurable threshold (default 50%), not only when a Danger icon is detected. This fixes the gap where a tanky boss without a Danger icon never triggers Danger mode, even though it is the highest-threat target.

### P2 — Feature Completeness

**P2-A: Merge parallel NP gauge paths**
Modify `BattleScreenLocations.npGaugeRegionA/B/C` to read from the saved `CalibrationData` when available, falling back to 720p hardcoded values. This unifies the two paths and makes calibration actually improve NP gauge accuracy at runtime.

**P2-B: Laplace placeholder string**
Replace `"Fetch Team Comp (placeholder)"` with either a proper label or remove the UI element until the API is implemented.

**P2-C: NP level pref activeness signal**
Show a toast or inline warning when `preferMinNpLevel > 0` is set but detection is inactive (no templates captured). Users are silently doing nothing with this setting.

**P2-D: Chain Priority test annotation**
Convert the five class-level `@Disabled` annotations to method-level, restoring the 171 previously-passing tests to the CI run.

### P3 — UI/UX Polish

**P3-A: Descriptive icons for EX settings**
Replace `Icons.Default.TouchApp` with distinct icons for `useExFeatures` (e.g., `Icons.Default.SmartToy`), `useAiAutoMode` (e.g., `Icons.Default.Psychology`), `useSpamV2` (e.g., `Icons.Default.AutoMode`), `manualRecoveryOnScriptFailure` (e.g., `Icons.Default.Warning`).

**P3-B: LLM-locked settings hint**
When `llmConfigured = false`, show a greyed-out hint item saying "Configure LLM API key in Settings → AI/LLM to unlock AI Auto Mode and Spam V2" instead of hiding the toggles entirely.

**P3-C: Spam mode inline description**
Add a `supportingContent` description to `SelectSpamMode` listing entries: "Spam: always fire if available; Danger: fire when Auto-target detects a high-HP or danger enemy."

**P3-D: Waves field hint**
Add a `spam_waves_summary` string "Empty means all waves" parallel to `spam_turns_summary`.

**P3-E: Typo fix**
`mat_monument_asssassin` and `mat_piece_asssassin` have three `s` characters — fix to `Assassin`.

**P3-F: Main DPS label in battle config summary**
When the main DPS is set (or inferred from servant priority), show it in `ConfigSummaryCell.kt` as a small chip: "DPS: Slot 2." This confirms to the user that the system knows which servant to buff.

### P4 — Code Quality

**P4-A: Spam/AI double-cast guard**
Before `skillSpam.spamSkills()` fires, check whether the AI planner already cast each spam skill this turn. `SkillCooldownTracker.skillsUsedThisTurn()` provides this list. Skip spam skills whose token already appears in that list.

**P4-B: Stale TODO cleanup**
Update `Card.kt` line 308 comment to accurately describe the current state: `// detected() is used in EX chain-priority path; NP tap gating is intentionally disabled (see v3094-ex.7.7).` Remove or clarify `Caster.kt` line 28.

**P4-C: KB buff_target annotations**
Add `"buff_target": "dps"` to battery and offensive buff skills in `fgo_farming_meta.json` for all support servant profiles. This makes `buildSpamV2Context()` emit explicit "→ target DPS" guidance per skill, reducing ambiguity in the AI prompt.

---

## Appendix: Research Sources

- [ArthurKun21 FGA Auto Target docs](https://arthurkun21.github.io/FGA-Preview-Build/scripts/in-battle/skill-system/auto-target/) — confirms template-based Danger/Servant icon approach, left-to-right last-match targeting logic, 6-enemy formation support
- [league-healthbar-detection (GitHub)](https://github.com/szymonszymonszymonv/league-healthbar-detection) — OpenCV contour detection for health bars using color masks and rectangle matching
- [Hero-Siege-Heal-Bot (GitHub)](https://github.com/herosiege-b/Hero-Siege-Heal-Bot) — pixel-column threshold approach for HP bar percentage
- [l2-cv-bot (GitHub)](https://github.com/Namuro/l2-cv-bot) — HP/MP bar percentage from fixed-region pixel scan
- [pixel-dungeon-bot (GitHub)](https://github.com/Asventalis/pixel-dungeon-bot) — fixed-pixel game state reading via ADB + OpenCV template matching
- [PixelReadout (GitHub)](https://github.com/K-Vabolis/PixelReadout) — bar color fill + digit reading combined approach
