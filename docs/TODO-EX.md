# FGA-EX Future Tasks / TODO

Items intentionally deferred. Update this file as things land.

## Assets needing real-device capture

- [ ] **KR `support_region_tool.png`** — currently the Jp copy (88×42) as a placeholder.
      Works for template matching but a real KR-server capture at 720p (88×43) is the
      proper fix. Requires a KR FGO account and the process in
      `docs/agents/servers-and-assets.md` + `docs/agents/coordinates.md`.
      Upstream PR #2357 has the reference screenshot if a KR account becomes available.
- [ ] **NP level templates (NP1–NP5 badges)** — support-selection NP level detection is
      wired up with a `preferMinNpLevel` pref, but detection returns null until digit
      templates for the NP badge region are captured from support list screenshots.

## Deferred fork ports (from ArthurKun21 fork research)

- [ ] **PaddleOCR-based NP level reading** — rejected for now due to ~20–40MB per ABI
      APK size cost; revisit if a lighter binding appears or size budget grows.
- [ ] **Config tags + filter tags** at the battle launcher for easier config search.
- [ ] **Spam V2** — servant-profile-driven skill usage once the command list is empty.
- [ ] **Laplace (Chaldea) integration** — pull data from Laplace into the command editor.
- [ ] **Battle-config storage migration** — move configs from prefs into an FGA folder
      layout so users can organize/backup them as files.
- [ ] **Auto-create Blue Apples** when the option is available in-game.
- [ ] **Per-support scripts** — different scripts depending on the support actually picked.

## Release engineering

- [ ] Cut a proper `v3094-ex.2` tag release (changelog section exists after round 3).
- [ ] Consider an F-Droid-style metadata file if distribution beyond GitHub is wanted.
- [ ] Play Store readiness: signing config + privacy disclosure for opt-in LLM calls.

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
