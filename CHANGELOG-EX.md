# FGA-EX Changelog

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
