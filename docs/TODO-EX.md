# FGA-EX Future Tasks / TODO

Items intentionally deferred. Update this file as things land.

## Assets needing real-device capture

- ✅ **DONE** — **KR `support_region_tool.png`** — real KR-server capture at 720p landed via upstream PR #2357, merged in v3094-ex.3.
- [ ] **NP level templates (NP1–NP5 badges)** — support-selection NP level detection is
      wired up with a `preferMinNpLevel` pref, but detection returns null until digit
      templates for the NP badge region are captured from support list screenshots.

## Deferred fork ports (from ArthurKun21 fork research)

- [ ] **PaddleOCR-based NP level reading** — rejected for now due to ~20–40MB per ABI
      APK size cost; revisit if a lighter binding appears or size budget grows.
- ✅ **DONE** — **Config tags + filter chips** at the battle launcher — implemented in Group 2 (v3094-ex.5).
- ✅ **DONE** — **Spam V2 stub** — global toggle added, AI takes over uncovered turns when AutoSkill has no actions; servant-profile-driven full Spam V2 is still TODO (see below).
- ✅ **DONE** — **Per-support scripts** — "Override Script" field added to support settings; the override command string replaces the battle config's AutoSkill script when the preferred servant is found.
- [ ] **Spam V2 (full)** — servant-profile-driven skill spam (per-servant skill profiles, not just AI fallback for uncovered turns) is still TODO.
- [ ] **Multi-mapping support scripts** — multiple script overrides mapped to different possible support picks is still TODO.
- [ ] **Laplace (Chaldea) integration** — pull data from Laplace into the command editor.
      Stub done: `LaplaceService.kt` and `laplaceBaseUrl` pref added; settings entry visible
      in AI / LLM tab. Full implementation requires Laplace API documentation.
- [ ] **Battle-config storage migration** — move configs from prefs into an FGA folder
      layout so users can organize/backup them as files.
      See [`docs/design/battle-config-storage-migration.md`](design/battle-config-storage-migration.md) for the full design and blocking issues.
- ✅ **DONE** — **Auto-create Blue Apples** when the option is available in-game — `autoCreateBlueApples` toggle added to the battle launcher; when Blue (Bronze) is the selected refill resource and this option is enabled, FGA taps the Exchange button on the AP recovery screen before spending an apple.

## Upstream merge status

- upstream v3100-v3101 merges done.

## Release engineering

- [ ] Consider an F-Droid-style metadata file if distribution beyond GitHub is wanted.
- [ ] Play Store readiness: signing config + privacy disclosure for opt-in LLM calls.
      Fastlane metadata (title, short/full description, AD_ID opt-out meta-data) is now in
      place. **Still needed before actual submission**: a signing keystore and a Play Store
      developer account — these are outside the scope of code changes and must be set up
      by the developer manually.

## Housekeeping

- [ ] Rotate LLM keys if they ever appear in chat/logs again; they live in
      `local.properties` (gitignored) locally and GitHub repo secrets for CI — never code.

## Calibration Activation Checklist
- [ ] Implement real NP gauge pixel reading in CalibrationService.estimateNpGaugePercent
- [ ] Implement real enemy class detection in CalibrationService.detectEnemyClass
- [ ] Wire NpGaugeReader output into AiTurnPlanner context
- [ ] Wire NpGaugeReader output into AiCardPicker context
- [ ] Add calibration trigger to battle start flow
- [ ] Add per-config calibration support (currently global only)
- [ ] Test on multiple device aspect ratios
