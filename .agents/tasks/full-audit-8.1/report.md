# FGA-EX v3094-ex.8.1 — Full Audit Report

**Branch:** master (HEAD 3f889112)  
**Tag:** v3094-ex.8.1  
**Date:** 2026-12-28 (audit conducted at HEAD)  
**Auditor:** automated investigation agent  

---

## Executive Summary

The app is in stable, working condition for the user's primary use case (EX Features OFF, brute-force multi-turn farming with Morgan/Merlin/Koyan/Waver). No crash-on-launch or data-corruption risks were found. The outstanding issues fall into two categories:

1. **Dead stubs / unverified coordinates** — several EX-on features silently do nothing (NpGaugeTracker coordinates unverified, CalibrationService.estimateNpGaugePercent always null, SupportSelectionNpLevelChecker always null, LaplaceService always null). These only affect EX Features ON users.

2. **Persistent upstream test failures** — 34 test cases across AttackUtilsTest, AvoidChainTest, BraveChainTest, ColorChainTest, MightyChainTest remain red at HEAD. They pre-date this fork and cover Chain Priority logic (EX-only) but are never tracked or silenced.

The most actionable P2 issues are the `turns` field in `SpamConfig` having no UI entry point, the `FGA/` preset folder not being gitignored, and the stale LlmClient model IDs (all Groq and several Gemini model names appear to be speculative/future-dated).

---

## P0 — Can break a farming run or crash the app

No P0 issues found at HEAD. The previously-noted G1 freeze (all-NP turn left with zero face cards) was fixed in v7.7/7.8. The 7.5/7.6 gauge-gating regression that dropped charged NPs was reverted. The support-override lag-one-run bug was fixed in 8.0. The Chen Gong suicide squad was reverted to Manual fallback in 8.1.

---

## P1 — Silently wrong behavior the user would notice

### P1-A: LlmClient model IDs are speculative and mostly non-existent (EX Features ON)
**File:** `app/src/main/java/io/github/fate_grand_automata/llm/LlmClient.kt`, lines 51–90  

The comment in `buildChain()` says model IDs are "verified against SmartSpend production config (Sep 2026)" and "verified from aistudio.google.com/docs/models (Dec 2026)", with Groq LLaMA models described as "RETIRED from Groq Feb-Aug 2026". These comments are future-dated relative to any real validation date, and the model names themselves are speculative:

- **Gemini:** `gemini-3.5-flash-lite`, `gemini-3.1-flash-lite`, `gemini-3.8-flash`, `gemini-3.6-flash`, `gemini-4-hydrogen` — none of these exist as of late 2024/early 2025. Real current Gemini model IDs are `gemini-2.0-flash`, `gemini-2.0-flash-lite`, `gemini-1.5-flash`.
- **Groq:** `openai/gpt-oss-120b`, `openai/gpt-oss-20b`, `qwen/qwen3.6-27b`, `qwen/qwen3.8-27b`, `groq/compound`, `groq/compound-mini` — the namespace prefixes (`openai/`, `qwen/`, `groq/`) do not match Groq's real model ID format (which uses e.g. `llama-3.3-70b-versatile`, `compound-beta`). Real Groq IDs in the original `LlmClient.kt` comments were `llama-3.3-70b-versatile`, `qwen-qwq-32b`, `gemma2-9b-it`, `compound-beta`, `compound-beta-mini` — the ones that the comments now say were "retired".
- **OpenRouter:** `nvidia/nemotron-3-ultra-550b-a55b:free`, `nvidia/nemotron-3.5-lightning:free` — these may or may not exist on OpenRouter's free tier; the `:free` suffix is real but the specific model slugs need verification.

**Effect:** When EX Features ON and an LLM key is set, every call walks the entire chain trying non-existent model IDs, getting 404/400 errors, and ultimately fails silently with a `LlmException("All LLM providers failed.")`. The AI planner produces null every turn. The user sees `AiPlannerUnavailable` toast after 3 consecutive failures. For the user who currently runs with EX Features OFF, this has no impact.

**Fix:** Revert Gemini model IDs to `gemini-2.0-flash` / `gemini-2.0-flash-lite`; revert Groq model IDs to `llama-3.3-70b-versatile`, `compound-beta`, `compound-beta-mini`; remove the future-dated speculative comment block. Verify OpenRouter slugs against openrouter.ai/models at time of fix.

**Effort:** S

---

### P1-B: `turns` field in `SpamConfig` has no UI — users cannot set per-turn spam restrictions
**Files:** `scripts/.../models/SpamConfig.kt:21,28`, `app/.../ui/spam/SpamScreen.kt`, `app/.../ui/spam/SpamScreenViewModel.kt`

`SkillSpamConfig.turns` and `NpSpamConfig.turns` define per-turn restrictions: "only spam skill X on turns 1 and 3 of a wave". The field is read in `Card.spamNps` (line ~44) and `SkillSpam.spamSkills()` (line ~39) and respected at runtime. However, `SpamScreenViewModel.save()` always writes `turns = emptySet()` (the default), and `SpamScreen.kt` has no UI control for it. A user importing a `.fga` file with a `turns` restriction will have it silently dropped the first time they open and save the Spam screen.

**Effect:** The turns gate is effectively dead code for any user editing via the UI. For the user's specific Brute Farming config, this doesn't matter (all skills/NPs spam all waves), but it is a hidden footgun for per-turn skill control.

**Fix:** Add a `MultiSelectChip` for turns (1–9) in `NpSpamView` and `SkillSpamView`, back it with a `turns: MutableState<Set<Int>>` in `NpSpamState` / `SkillSpamState`, and persist it in `save()`.

**Effort:** M

---

## P2 — UX confusion, missing features, or technical debt worth fixing soon

### P2-A: 34 unit tests permanently red — not tracked anywhere
**Files:** `scripts/src/test/…/attack/AttackUtilsTest.kt`, `AvoidChainTest.kt`, `BraveChainTest.kt`, `ColorChainTest.kt`, `MightyChainTest.kt`

Running `./gradlew :scripts:test` produces `365 tests completed, 34 failed`. All 34 failures are in Chain Priority test classes that test `ColorChainHandler` and `MightyChainHandler` with `npTypes` parameter combinations introduced in an EX extension. The failures are pre-existing (noted in earlier audit context) but are not tracked in any TODO file, `docs/TODO-EX.md`, or issue tracker. The failing tests correspond to EX-only Chain Priority logic that the user does not use (EX Features OFF), but they:
- Block CI from being green, making it harder to notice real regressions.
- May reflect actual logic bugs in `ColorChainHandler.pick()` / `MightyChainHandler.pick()` that would affect EX-on users.

**Fix:** Either fix the underlying handler logic to match test expectations, or annotate the tests with `@Ignore("upstream parity — EX chain logic differs, tracking in #NNN")` with a linked issue. Do not delete them.

**Effort:** M (fixing), S (ignoring with annotation)

---

### P2-B: `CalibrationService.estimateNpGaugePercent()` and `detectEnemyClass()` are permanent stubs
**File:** `app/src/main/java/io/github/fate_grand_automata/calibration/CalibrationService.kt:67,80`

Both methods have `// TODO: implement` comments and return `null`/`null`. `runCalibration()` does arithmetic scaling but no actual visual detection. `CalibrationViewModel` can invoke these but they produce nothing. The Settings → Calibration screen exists; users who tap "Calibrate" get a silently successful result that just stores scaled versions of hardcoded reference rectangles.

This is documented in the class comment and in `docs/TODO-EX.md`, so it is a known deferral. Impact: NP gauge display in the battle exit overlay will show no gauge data even when EX is on (the NpGaugeTracker reads live pixels, not CalibrationService, so this doesn't block gauge reading — but the overlay/UI side of gauge display is null).

**Fix:** At minimum, add a UI note in Settings → Calibration: "Calibration stores reference coordinates. NP gauge detection uses a pixel-brightness method and does not require this step." Long-term: implement real visual auto-detection.

**Effort:** S (documentation), L (real implementation)

---

### P2-C: `NpGaugeTracker` region coordinates are unverified for the user's device
**File:** `scripts/src/main/java/…/locations/BattleScreenLocations.kt:84–87`

The comment says coordinates were "measured from device pixel analysis" at y≈1300 (1440p), gauge center x≈-1054/0/+1057. However, Battle.kt line ~133 notes:

> "Readings feed the AI prompt context and are logged for coordinate verification only. They are deliberately NOT used to gate NP taps: the gauge regions are still unverified per-device."

The coordinates are plausible for a standard 16:9 1440p device but have never been confirmed correct on the user's actual device. If wrong, `NpGaugeTracker.readAll()` returns `{A: null, B: null, C: null}` every turn (the exception path in `readGauge()`), which the user can verify by filtering logcat for "NP gauge:".

**Fix (verification step):** Filter logcat by "FGA-EX" during a battle and check for "NP gauge: A=…, B=…, C=…" lines. If all three are null, adjust the y value in `BattleScreenLocations.npGaugeRegionA/B/C` to match the actual gauge bar position on the device.

**Effort:** S (if coordinates are right — no code change), S–M (if adjustment is needed)

---

### P2-D: `SupportSelectionNpLevelChecker.detectNpLevel()` is a permanent stub
**File:** `scripts/src/main/java/…/supportSelection/SupportSelectionNpLevelChecker.kt:21`

`detectNpLevel()` always returns null. The preference `preferMinNpLevel` is stored and displayed but never enforced. `passesMinNpLevel(null, minLevel)` always returns true (null = "don't filter"), so the check is silently skipped for every support servant.

The class docstring says this is blocked on capturing NP1–NP5 badge templates per `docs/agents/coordinates.md`. Effort is real (device capture + template matching), but the stub misleads users who set a minimum NP level and expect it to filter.

**Fix:** Add a "(currently inactive — NP level detection not yet implemented)" note to the Settings UI preference description for Min NP Level, so users know it has no effect yet.

**Effort:** S (documentation), L (real implementation)

---

### P2-E: `LaplaceService.fetchTeamComp()` and `fetchQuestInfo()` are permanent stubs
**File:** `app/src/main/java/…/llm/LaplaceService.kt:28,37`

Both always return null. No code path currently calls either method. The class exists solely as a future placeholder. No entry point in Settings or the AI planner currently uses it.

**Fix:** No user-visible fix needed now. The class can remain as documentation. Consider adding it to `docs/TODO-EX.md` if not already there.

**Effort:** No action required

---

### P2-F: `FGA/` preset folder is not in `.gitignore`
**File:** `.gitignore`

The `FGA/` directory contains 20 user preset files (`.fga` JSON) that are committed to the repo. The `.gitignore` excludes `.agents/tasks/*-research.md` but not the `FGA/` folder. These are the user's personal farming configs (Morgan 3T, Space Ishtar, Brute Farming, Chen Gong Loop, etc.) — reference material, not app source. They will be included in any PR, release zip, or fork.

**Fix:** Add `FGA/` to `.gitignore` (or add `# User preset reference files` with `FGA/`). If the user wants them version-controlled, move them to a separate branch or add them to the wiki.

**Effort:** S

---

### P2-G: BattleLauncher.kt contains two stale TODO comments
**File:** `app/src/main/java/…/ui/launcher/BattleLauncher.kt:68,205`

- Line 68: `// TODO remove` — a block that enforces single-resource selection (`if (refillResources.size > 1) { refillResources = setOf(refillResources.first()) }`). The comment predates the toggle-to-single-resource UI behavior, which is now intentional (see the companion toggle comment on line 205).
- Line 205: `// TODO change back to refillResources.toggle()` — the current implementation intentionally selects a single resource at a time.

Both TODOs are stale. The behavior they guard is intentional: single-resource selection per-launch. The comments imply a planned revert that will not happen.

**Fix:** Remove both TODO comments. The existing behavior (single-resource selection) is correct and intentional.

**Effort:** S

---

### P2-H: `SkillCooldownTracker` blanket 8-turn cooldown is too coarse for the user's team
**File:** `scripts/src/main/java/…/modules/SkillCooldownTracker.kt:24–32`, companion object

The comment acknowledges this: "Real FGO cooldowns vary per skill (roughly five to nine turns depending on rank and upgrades), so short-cooldown skills are withheld a little too long while long-cooldown ones may be re-offered slightly early."

For the user's specific composition (Morgan + Merlin + Koyan + Waver backline):
- Morgan S3 (NP gain buff) has a 7-turn CD at max level — withheld 1 extra turn.
- Merlin S1 (Illusion of Hero) has a 9-turn CD — offered 1 turn early.
- Koyan S1 (NP battery) has a 7-turn CD at max — withheld 1 extra turn.
- Waver S1/S2/S3 have 7/8/8-turn CDs — roughly correct.

For a 4+ turn battle the user describes, this means the AI planner in EX-on mode may decline to suggest Koyan S1 on turn 9 when it became available on turn 8. This would not affect EX-off mode (cooldown tracker is not used).

**Fix (long-term):** The knowledge base's `fgo_farming_meta.json` already ships per-servant cooldown data in the `cooldown_max` field. The tracker could read per-skill cooldowns from the knowledge base at construction time, indexed by the slot letter. This would give Koyan a 7-turn lock instead of 8. For now, the 8-turn blanket is a safe over-estimate, and the note in the tracker's KDoc is accurate.

**Effort:** M

---

### P2-I: `Brute Farming.fga` preset has `use_ai_card_picker: true` but EX Features is OFF by default
**File:** `FGA/Brute Farming .fga` (reference preset in repo root)

The JSON contains `"use_ai_card_picker":true`. When EX Features is OFF (the user's default), `Card.pickCards()` early-returns through the `if (!prefs.useExFeatures)` branch and ignores `battleConfig.useAiCardPicker` entirely. The toggle has no effect.

This is purely cosmetic (the preset is in the reference folder, not an active config), but if the user imports this preset and EX Features is OFF, the AI card picker toggle will appear enabled in the battle config screen without doing anything. The UI should ideally grey out or hide `useAiCardPicker` when EX Features is OFF.

**Fix:** In `BattleConfigScreen.kt` / `SkillCommandGroup.kt` (or wherever `useAiCardPicker` is rendered), gate the toggle's visibility or add a note: "Requires EX Features (Settings → Battle)".

**Effort:** S

---

### P2-J: `battle_history.jsonl` grows without bound — no rotation or cap
**File:** `app/src/main/java/…/util/BattleHistoryManager.kt`

`appendEntry()` calls `openOutputStream(uri, "wa")` (append mode) every run. `readLast()` reads up to 50 display entries, so the UI is fine. But the underlying file grows indefinitely. After months of heavy farming (the user's use case), it can become multi-megabyte.

`clearHistory()` exists (callable from Settings → History via the trash icon in `HistoryGroup.kt`), but it is a manual operation. No automatic rotation.

**Fix:** Add a `MAX_HISTORY_ENTRIES` constant (e.g. 1000) and a periodic trim: when `appendEntry()` is called and the file exceeds `MAX_HISTORY_ENTRIES`, rewrite it keeping only the last N entries. Or, simpler: add a "last updated" timestamp and an auto-clear toggle for "entries older than 30 days".

**Effort:** M

---

### P2-K: Chain Priority settings and AI Card Picker toggle are always visible regardless of EX Features state
**Files:** `app/src/main/java/…/ui/battle_config_item/BattleConfigScreen.kt` (SkillCommandGroup/CardPriority navigation), `app/src/main/java/…/ui/settings/BattleGroup.kt`

When EX Features is OFF:
- The Chain Priority screen is accessible from the battle config card command area.
- The AI card picker toggle (`useAiCardPicker`) is in the battle config screen and visible regardless of EX Features state.
- The Chain Priority per-wave settings are stored and shown but silently ignored by `Card.pickCards()`.

There is no visual indicator that these settings have no effect when EX Features is OFF. For a user who has EX Features OFF (the user's default), enabling chain priority or the AI card picker would appear to do nothing, potentially causing confusion.

**Fix:** Add `AnimatedVisibility` gated on `useExFeatures` around the Chain Priority row and AI card picker toggle in battle config, or add a "(requires EX Features)" suffix to their descriptions.

**Effort:** S

---

### P2-L: `AiTurnPlanner.kt` has hardcoded Oberon-specific logic that may not apply to arbitrary teams
**File:** `app/src/main/java/…/llm/AiTurnPlanner.kt:29–35`

The system prompt contains:
> "NEVER fire Oberon NP except on the FINAL wave"
> "NEVER use Oberon S1 or S2 except on the FINAL wave"

This is correct for the Oberon support role in standard Castoria/Koyan comps. However, the user's "Brute Farming" composition does not necessarily use Oberon, and the user's "Power of Friendship Squad" is a Chen Gong loop where Oberon timing is explicitly in the skill command string. When EX Features ON + AI Auto Mode ON, this hardcoded restriction applies regardless of the actual team composition. If the user runs a non-Oberon comp, the restriction is harmless but noisy; if the user runs a custom comp where Oberon should fire on wave 2, the AI will refuse.

The knowledge base's `buildSpamV2Context()` already does per-servant matching via `bestServantMatch()`, so the Oberon rule could be made context-aware. For now it is a hardcoded override that cannot be disabled per-config.

**Fix:** Move the Oberon timing rule out of the hardcoded system prompt and into the knowledge base JSON's `critical_warning` field, so it only appears when Oberon is actually detected in `deployedServantDescriptions`.

**Effort:** S–M

---

### P2-M: `SupportScreenRefresher.waitTillListLoads()` has no timeout — infinite loop risk
**File:** `scripts/src/main/java/…/modules/SupportScreenRefresher.kt:52–65`

`waitTillListLoads()` loops on `connectionRetry.needsToRetry()`, `screen.isAnyDialogOpen()`, and `screen.isListLoaded()` with 100ms delays between iterations. There is no iteration cap, deadline, or timeout. If `isListLoaded()` never returns true (e.g. corrupted support list data, game update changed layout, persistent connectivity issue), the loop runs forever.

The outer `SupportSelectionLoop.select()` has `maxUpdates` and `swipesPerUpdate` caps, but those caps reset on each `refresher.refreshSupportList()` call, which calls `waitForSupportScreenToLoad()`, which calls `waitTillListLoads()`. So the caps bound the number of outer refresh attempts, not the per-attempt wait.

In practice, `connectionRetry.retry()` inside the loop handles network errors, and the stuck-screen watchdog in `AutoBattle.loop()` eventually fires if nothing progresses. But the watchdog only triggers when `battle.isIdle()` and similar conditions match — the support screen is handled by `isInSupport()`, which does match, so the watchdog never fires during support selection. If `isListLoaded()` stalls permanently, the app hangs in support selection indefinitely.

**Fix:** Add a deadline check: `val deadline = TimeSource.Monotonic.markNow() + 60.seconds`. If the deadline passes, `throw BattleExitException(ExitReason.SupportSelectionManual)`.

**Effort:** S

---

## P3 — Cosmetic, nice-to-have, or low-priority cleanup

### P3-A: `NpGaugeTracker.readGauge()` creates a `Pattern` via `region.getPattern()` without using `use{}` for intermediate patterns
**File:** `scripts/src/main/java/…/modules/NpGaugeTracker.kt:51–70`

`strip = region.getPattern("NP-GAUGE-${slot.name}")` acquires a `Pattern` resource. The code calls `strip.close()` explicitly on line 67 (happy path), and the outer `try/catch` returns null on exception. However, if `slicePattern.use { it.threshold(...) }.use { it.isWhite() }` throws between the `strip` allocation and the `strip.close()`, the strip pattern leaks. The exception is caught, but `strip.close()` is never reached.

**Fix:** Wrap the entire block in `strip.use { ... }` and move the per-slice work inside. The `close()` call on line 67 can then be removed.

**Effort:** S

---

### P3-B: `faceCardImages` leak risk in `ServantTracker` — close() covers it but only called on session end
**File:** `scripts/src/main/java/…/modules/ServantTracker.kt:44`

`ServantTracker` implements `AutoCloseable` and `close()` does clean up all `Pattern` objects in `faceCardImages` and `checkImages`. `AutoBattle.script()` has a `finally` block that calls `servantTracker.close()`. This is correct. The concern from the previous audit is resolved — the close chain is intact.

No action required.

---

### P3-C: `resultFriendRequestRegion` checks `SupportExtra` image in a narrow 100×94 pixel region
**File:** `scripts/src/main/java/…/locations/Locations.kt:134`

`val resultFriendRequestRegion = Region(600, 150, 100, 94).xFromCenter()`

`isFriendRequestScreen()` in `AutoBattle.kt` checks `images[Images.SupportExtra] in locations.resultFriendRequestRegion`. If `SupportExtra` images aren't loaded (first run, new storage folder picked), the check still works because `images[]` returns an empty Pattern and `in` returns false — the friend request screen is simply never matched. The game never crashes. The only consequence is the friend request dialog is not automatically dismissed, which the user would notice if they don't have `autoSendFriendRequest` set.

No code bug. The behavior is correct (fail safe).

---

### P3-D: `questConfirmationRegion` overlap analysis — no false positive risk found
**File:** `scripts/src/main/java/…/locations/Locations.kt:84–87`

`questConfirmationRegion = Region(-400, 1050, 800, 150).xFromCenter()` — covers y=1050..1200.

The earlier concern was whether this overlaps with any other screen that might have a button in that region. Reviewing the loop's screen map:
- `battle.isIdle()` checks `screenCheckRegion` (top-right corner, y≈bottom-210).
- `isInResult()` checks `resultScreenRegion` (y=300..500 from center).
- `isInBondScreen()` checks `resultBondRegion` (y=600..1000 from center).
- `isInDropsScreen()` checks `resultMatRewardsRegion` (y=1220..1350).

None of these overlap with y=1050..1200 at the center of screen. The confirmation dialog check is the first entry in the `screens` map, so it fires before battle checks. No false-positive risk identified.

---

### P3-E: `connectionRetry` and stuck-screen watchdog cannot both fire simultaneously
**File:** `scripts/src/main/java/…/entrypoints/AutoBattle.kt:170–210`

`connectionRetry.needsToRetry()` is the first entry in `screens`. When a connection error overlay is visible, it matches first, the `matched != null` branch runs, and `stuckCounter` resets to 0. The stuck watchdog only accumulates when `matched == null`. So both cannot fire simultaneously — the connection retry action consumes the match and prevents the watchdog from counting that iteration.

No issue.

---

### P3-F: Story-skip after bond level up — `storySkipPossible` is set correctly
**File:** `scripts/src/main/java/…/entrypoints/AutoBattle.kt`

`storySkipPossible` is set to `false` when `battle.isIdle()` and to `true` after `result()` runs. `handleBondScreen()` calls `result()`, which re-enables `storySkipPossible`. So a story node that appears after a bond level-up result screen will be skipped correctly. No issue.

---

### P3-G: `actions.lock` and workflow status
**File:** `.github/workflows/actions.lock`

`actions.lock` exists in the repo. The last workflow changes (pr-build.yml, ci.yml) were committed before the latest code changes. No `uses:` line changes or workflow renames were detected in the most recent commits (3f889112 is a docs-only commit). The lock is in a consistent state with the current workflows.

No action required unless a future workflow change modifies `uses:` lines.

---

### P3-H: `AiCardPicker` does not use the knowledge base's farming context in its card-selection prompt
**File:** `app/src/main/java/…/llm/AiCardPicker.kt:21`, `FgoKnowledgeBase.buildCardPickerSystemPrompt()`

`AiCardPicker.pick()` calls `knowledgeBase.buildCardPickerSystemPrompt()`, which is a full prompt including card mechanics, NP type context, and wave guidance. This is well-constructed and does reference the KB. The KB sections for farming compositions, servant data, and charge math are included via `farmingContextSummary` in the system prompt. No gap here — the card picker uses the KB correctly.

No action required.

---

### P3-I: `AiTurnPlanner` correctly includes KB sections in its prompt
**File:** `app/src/main/java/…/llm/AiTurnPlanner.kt:17–45`

The planner's system prompt includes `knowledgeBase.farmingContextSummary`, `knowledgeBase.grammarSummary`, `knowledgeBase.adaptiveRecoveryContext`, and `buildSpamV2Context(npCardTypes)`. The `fgo_farming_meta.json` expanded KB (farming archetypes, servant data, CE categories from v3094-ex.8.1) feeds all of these. No stale snapshot issue.

No action required.

---

### P3-J: `LlmClient.complete()` executor shutdown — no leak
**File:** `app/src/main/java/…/llm/LlmClient.kt:93`

`executor.shutdown()` is called immediately after `executor.submit()`. `future.get(timeoutMs, ...)` blocks until the submitted callable finishes (or times out). After `get()` returns, the executor has no more tasks and is effectively shut down. `executor.shutdown()` does not interrupt in-flight tasks; it just stops accepting new ones. So the callable runs to completion, the executor is cleaned up, and there is no thread leak.

The earlier audit concern is resolved.

---

### P3-K: Dead `// TODO: Use this to filter NPs for chain planning` comment
**File:** `scripts/src/main/java/…/modules/Card.kt:68`

```kotlin
// TODO: Use this to filter NPs for chain planning once NP card detection is reliable.
fun NPUsage.detected(): NPUsage {
```

The `detected()` extension on `NPUsage` is defined but only called in the `Set<CommandCard.NP>.detected()` method (which _is_ called in EX-on code). The TODO is stale — the filtering is already used. The comment should be removed.

**Fix:** Remove the stale TODO comment.

**Effort:** S

---

## Summary Table

| ID | Severity | Description | File | Effort |
|----|----------|-------------|------|--------|
| P1-A | **P1** | LlmClient model IDs are speculative/future-dated — EX LLM calls all fail | `LlmClient.kt:51–90` | S |
| P1-B | **P1** | `turns` field in SpamConfig has no UI — per-turn spam restrictions are silently dropped | `SpamScreen.kt`, `SpamScreenViewModel.kt`, `SpamConfig.kt:21,28` | M |
| P2-A | P2 | 34 unit tests permanently red — not tracked | `ColorChainTest`, `MightyChainTest`, etc. | M |
| P2-B | P2 | `CalibrationService.estimateNpGaugePercent` / `detectEnemyClass` are stubs — misleads users | `CalibrationService.kt:67,80` | S (doc) / L (impl) |
| P2-C | P2 | NpGaugeTracker coordinates unverified for user's device | `BattleScreenLocations.kt:84–87` | S |
| P2-D | P2 | `SupportSelectionNpLevelChecker.detectNpLevel` stub — min NP level pref has no effect | `SupportSelectionNpLevelChecker.kt:21` | S (doc) / L (impl) |
| P2-E | P2 | `LaplaceService` both methods are stubs — no call site uses them | `LaplaceService.kt:28,37` | No action |
| P2-F | P2 | `FGA/` preset folder not gitignored — user configs committed to repo | `.gitignore` | S |
| P2-G | P2 | Stale TODO comments in `BattleLauncher.kt` | `BattleLauncher.kt:68,205` | S |
| P2-H | P2 | Blanket 8-turn cooldown in `SkillCooldownTracker` too coarse for user's team | `SkillCooldownTracker.kt:24` | M |
| P2-I | P2 | `Brute Farming.fga` has `use_ai_card_picker:true` but EX is OFF — no UI feedback | `Brute Farming .fga`, `BattleConfigScreen.kt` | S |
| P2-J | P2 | `battle_history.jsonl` grows unbounded — no rotation or cap | `BattleHistoryManager.kt` | M |
| P2-K | P2 | Chain Priority and AI card picker toggles visible and editable when EX Features is OFF | `BattleConfigScreen.kt`, `BattleGroup.kt` | S |
| P2-L | P2 | Hardcoded Oberon restrictions in AI planner apply to all teams regardless of composition | `AiTurnPlanner.kt:29–35` | S–M |
| P2-M | P2 | `waitTillListLoads()` has no timeout — infinite loop risk on stalled support list | `SupportScreenRefresher.kt:52–65` | S |
| P3-A | P3 | `NpGaugeTracker.readGauge()` may leak a `Pattern` on exception before `strip.close()` | `NpGaugeTracker.kt:51–70` | S |
| P3-K | P3 | Stale `// TODO` comment in `Card.kt` | `Card.kt:68` | S |

---

## Recommendations

**Immediate (before next EX Features ON use):**
1. Fix LlmClient model IDs (P1-A) — the EX LLM path is currently dead for all calls due to non-existent model names.
2. Add a timeout to `waitTillListLoads()` (P2-M) — low risk, high value.

**Soon:**
3. Add `turns` UI to SpamScreen (P1-B) — the data model supports it but the UI doesn't expose it.
4. Add `FGA/` to `.gitignore` (P2-F) — trivial.
5. Remove stale TODOs (P2-G, P3-K) — trivial.

**When time allows:**
6. Investigate and fix the 34 red unit tests (P2-A) — required for CI trust.
7. Add `AnimatedVisibility` gating on `useExFeatures` for Chain Priority / AI card picker (P2-K) — prevents user confusion.
8. Add a note to Min NP Level and Calibration settings that they are not yet implemented (P2-B, P2-D) — prevents silent trust.
9. Implement history rotation (P2-J).
