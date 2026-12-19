# AI Auto Mode: LLM turn planner replacing the AutoSkill script

## Summary

AI Auto Mode adds an LLM turn planner: when the global `useAiAutoMode` pref is on and an LLM key is configured, `Battle.performBattle()` stops calling `autoSkill.execute()` and instead asks a new `AiTurnPlanner` (app/llm, built from `LlmClient` + `FgoKnowledgeBase`) for a single-turn AutoSkill command each turn, executes it via `autoSkill.executeCommand()`, and lets the existing card picker handle face cards. The planner prompt carries every required element: wave/turn position, an explicit final-wave flag derived from the new per-config `maxWaves` pref, deployed-servant and per-slot NP-type maps built from `ServantTracker`, and the full `farmingContextSummary`, `grammarSummary` and `adaptiveRecoveryContext` from `FgoKnowledgeBase`, closing with the exact mandated instruction "Output ONLY a single-turn command string. No explanations. Use '0' to skip skills." All eight numbered requirements from the brief are present, `scripts/` stays pure JVM, and the settings toggle is correctly gated on configured LLM keys. The slot-label defect flagged by the earlier sibling review (`[2]=Arts` keys) is fixed at HEAD via the new `FieldSlot.name`/`TeamSlot.name` labels.

Watch for: the working tree now diverges from the last commit — a skill-cooldown tracker, its wiring and its tests are sitting uncommitted/untracked on top of `7bc55f31`; the cooldown availability list is fed to the recovery advisor but not to the planner prompt, so AI Auto Mode can re-issue skills that are on cooldown; the planner branch's catch-all swallows `ScriptAbortException`, so stop/pause can be ignored mid-turn; a planner `null` return silently degrades the whole run to skill-less, NP-less turns even though the interface doc promises a fallback to the configured AutoSkill string; and the 885-line knowledge-asset expansion is loaded but never read.

**Verdict**: CHANGES_REQUESTED

## High-level view

The planner is gated exactly like the other two AI features — a `@ScriptScope` provider wraps `AiTurnPlannerHolder` around a real planner only when `ScriptsModuleGating.shouldUseAiTurnPlanner(hasKey, useAiAutoMode)` holds — so the pref and key state are read once per run component, matching the per-run component model in `docs/agents/automation-scripts.md`. `Battle` branches on `prefs.useAiAutoMode && holder.planner != null`; the classic AutoSkill path with its recovery-advisor fallback sits unchanged behind the `else`.

Final-wave detection is split-brained: the planner gets `isFinalWave = stage >= maxWaves - 1` from the new per-config `maxWaves` stepper, but the AI card picker still guesses "final wave" from a hardcoded `stage >= 2`. On a two-wave or five-wave quest the two AI components give the model contradictory wave guidance in the same turn.

The new skill-cooldown tracker records planner skill usage with the correct global turn index and filters the recovery advisor's prompt to off-cooldown tokens, but the planner itself never receives that availability list, so the full-auto loop — the feature's main mode — is the one path that can ask the LLM for skills it already used and cannot tell the model what is available.

The knowledge-asset expansion is dead weight as shipped: `FgoKnowledgeBase` parses `assets/knowledge/fgo_farming_meta.json` into a `raw` field that nothing reads, while every prompt summary the planner uses is a hardcoded string in the same file.

<details>
<summary>Issues (9)</summary>

1. **Uncommitted cooldown wiring diverges from the reviewed tree** (confirmed) — `SkillCooldownTracker.kt`, its test, the `AutoSkill`/`Battle`/advisor/interface/test edits for cooldown tracking are uncommitted or untracked on top of `7bc55f31`; the notes' recorded validation runs predate them. Commit them and record fresh spotless/test/compile results.
2. **Planner prompt lacks cooldown context** (confirmed) — `IAiTurnPlanner.planTurn` has no `availableSkills` parameter and `Battle` never passes `skillCooldownTracker.availableSkills(...)` to the planner, though usage is recorded. Add the parameter, wire it in `Battle`, and append the availability list to the planner user prompt like the advisor does.
3. **Stop/pause swallowed in AI Auto Mode** (confirmed) — the planner branch's `catch (_: Exception)` around `autoSkill.executeCommand` also catches `ScriptAbortException` (and `AutoBattle.BattleExitException` thrown by caster clicks/waits), unlike the classic path which rethrows when no fallback saves the turn. Rethrow abort/exit exceptions explicitly before falling back to `NPUsage.none`.
4. **Planner-null degrade contradicts its interface doc and is silent** (confirmed) — `IAiTurnPlanner` documents "returns null to fall back to the configured AutoSkill command string", but `Battle` returns `NPUsage.none` (no skills, NPs never reserved) and emits no `ScriptNotify`/log-visible signal; persistent LLM failure silently disables skills and NPs for the whole run. Either implement the documented AutoSkill fallback or fix the doc, and notify the user when the planner yields null repeatedly.
5. **Final-wave detection inconsistent between AI paths** (confirmed) — planner uses `battleConfig.maxWaves`, `AiCardPicker` uses hardcoded `stage >= 2`. Pass `isFinalWave`/`waveCount` into `ICardPicker.pick` (or the picker prompt) so both components agree on 2-wave and 5-wave quests.
6. **Knowledge asset loaded but never consumed** (confirmed) — the 885-line `fgo_farming_meta.json` expansion parses into `FgoKnowledgeBase.raw`, which no code reads; `farmingContextSummary`/`grammarSummary`/`adaptiveRecoveryContext` are hardcoded. Either derive the summaries from the JSON or trim the asset to avoid shipping dead bytes under a "knowledge base expansion" commit message.
7. **Unused string resource** (confirmed) — `p_max_waves_summary` is defined but no UI references it; give the Quest Waves stepper a summary slot or drop it.
8. **Prompt factual nits in the new NP-type guidance** (confirmed) — the card-picker system prompt states Quick first-card gives "+20% star drop" (commonly cited near +10–12%) and that a Buster first card "boosts the NP if fired this turn" (specific to Buster NPs). Correct or hedge both lines.
9. **No planner-side parse-guard tests** (likely) — the app test module covers `AiSkillAdvisor`'s junk-output and empty-`[0,0]` guards, but nothing covers `AiTurnPlanner`'s equivalent guard or its "0" handling, which live in the same untested prompt seam. Add an `AiTurnPlannerTest` with a mocked `LlmClient`.

</details>

<details>
<summary>Details</summary>

### Planner replaces AutoSkill per turn, gated per run

The Hilt wiring keeps the scripted path intact: `ScriptsModule` gained `provideAiTurnPlannerHolder`, which constructs `AiTurnPlanner(LlmClient(...), knowledgeBase)` when gating holds and otherwise wraps null in `AiTurnPlannerHolder` — a clean way to hand a nullable collaborator through constructor injection. `Battle` then calls `planTurn(stage, turn, deployedServants, npCardTypes, isFinalWave, waveCount)` and executes the returned command with `autoSkill.executeCommand(plannedCommand, 0, 0, cooldownTurn = state.stage * 10 + state.turn)`. The pref split also matches the brief: `useAiAutoMode` is global (`IPreferences` → `PreferencesImpl` → `PrefsCore`) while the wave count the planner needs is per-config (`IBattleConfig` → `BattleConfigCore.maxWaves`), since waves belong to the selected battle config.

Two behavioral holes sit in this branch. First, when the planner returns null — total LLM failure across the fallback chain, or any parse of model output that throws — the branch yields `NPUsage.none` and moves on to `skillSpam` and card selection. `NPUsage.none` means no NP cards are reserved, so an NP-charged party never fires; repeated nulls turn AI Auto Mode into "auto-attack only" with no notification, which is exactly the class of silent stall the user originally reported ("app stops doing anything after picking cards"). The `IAiTurnPlanner` doc explicitly promises the configured AutoSkill string as the null fallback, so either implement that (`autoSkill.execute(state.stage, state.turn)` guarded by the config having a command) or correct the doc — and surface at least one `ScriptNotify` when the planner fails, mirroring how the scripted path notifies on `ManualRecoveryNeeded`.

Second, the branch wraps `executeCommand` in `catch (_: Exception) { NPUsage.none }`. `ScriptAbortException` is a plain `Exception` subclass thrown by the stop/pause machinery from inside click/wait primitives, and `AutoSkillCommand`/caster paths can raise `AutoBattle.BattleExitException` (for instance `SkillCommandParseError`). The classic path's identical catch ends by rethrowing `e` when no fallback command saves the turn, so abort signals still propagate; the planner branch has no rethrow anywhere, so a stop request arriving during planner-driven skill taps is eaten and the battle continues through card selection. Catch `ScriptAbortException` and `AutoBattle.BattleExitException` first and rethrow them; keep swallowing only genuine execution failures.

### Cooldown context reaches the advisor, not the planner

The working tree (not yet any commit) adds `SkillCooldownTracker`, resets it per run in `Battle.resetState`, records servant/master skill usage inside `AutoSkill.executeCommand` under a `cooldownTurn` parameter that the two AI call sites now populate with `state.stage * 10 + state.turn`, and passes `availableSkills = skillCooldownTracker.availableSkills(...)` into the advisor prompt with "Only use tokens from this list." That closes the advisor-side cooldown loop. The planner loop is still open on both halves: nothing constrains the planner's suggested tokens (a model that re-issues `a1` on cooldown will have `Caster` attempt a greyed skill, burning the turn's skill phase), and nothing tells the model which tokens are free, so the strongest strategic signal the tracker now collects never reaches the feature that acts on it every turn. Extending `IAiTurnPlanner.planTurn` with an `availableSkills: List<Char>` parameter, wiring it in `Battle` symmetrically with the advisor call, and appending the availability line to the planner user prompt would make the two AI skill paths behave identically. Separately, this entire delta — including the untracked tracker source and test — is uncommitted, so the tree under review is not the tree whose spotless/test/compile results the notes record; land it before this review can count it as done.

`skillSpam.spamSkills()` still runs after the planner's command in AI Auto Mode. It only acts when the config's per-slot spam settings are populated and skill images match on screen, so an AI-Auto user with no spam prefs is unaffected, but a user with spam configured on the same config gets a second, uncoordinated skill source layered on top of the LLM's plan. Worth either gating spam off in AI Auto Mode or documenting the interaction.

### Final-wave detection split between planner and card picker

The planner path derives `isFinalWave` from the new Quest Waves stepper (`maxWaves`, default 3) and labels the prompt "Wave N of M" / "FINAL WAVE (...)", which satisfies the brief's final-wave requirement and encodes the Oberon guardrails ("NEVER fire Oberon NP except on the FINAL wave") in both the planner instructions and the knowledge summaries. The card picker, however, still infers finality from `stage >= 2` in `AiCardPicker` and mirrors that as static "WAVE POSITION GUIDANCE" in `buildCardPickerSystemPrompt()`. On a two-wave node the picker tells the model "early wave, build Arts gauge" on the actual last wave, and on a 4+ wave node it declares finals one wave early — the same turn in which the planner prompt says the opposite. Since `Card.pickCards` already sits next to the `battleConfig`, extending `ICardPicker.pick` with `isFinalWave`/`waveCount` (as was done for the planner) is the small, symmetric fix; the hardcoded hint then disappears from `AiCardPicker`.

### Knowledge asset expansion is behaviorally inert

`FgoKnowledgeBase` opens and parses `assets/knowledge/fgo_farming_meta.json` into `private val raw`, and then never references it — `farmingContextSummary`, `adaptiveRecoveryContext`, `grammarSummary` and `buildCardPickerSystemPrompt()` are all hardcoded `buildString` blocks. The JSON itself is valid and well-structured (top-level keys for game mechanics, support/DPS servants, team compositions, CEs, charge math, strategy patterns, and an autoskill grammar reference), so the expansion is a real corpus, but none of it reaches a prompt: the Part A commit message ("massively expand FGO farming knowledge base") promises behavior the code does not deliver, and the asset only costs APK size and review surface. Two acceptable resolutions: serialize the summaries out of the JSON (single source of truth, editable without a rebuild) or drop the loader/asset until a consumer exists. If the JSON stays as the source, note that per `docs/agents/servers-and-assets.md` assets are server-agnostic here only because prompt text is English regardless of game server — worth keeping the file out of the per-server template folders, as it currently is.

While reading that seam, two factual claims in the new NP-type guidance block are loose: the Quick first-card bonus is quoted as "+20% star drop" where roughly +10–12% is the commonly cited figure, and "a Buster first card … boosts the NP if fired this turn" generalizes a Buster-NP-specific interaction to all NP types. Both are prompt text, so both are one-line corrections in `FgoKnowledgeBase`.

### Prompt construction and output discipline

Every prompt element the brief mandates is present and attributable to a specific line: the planner's system prompt concatenates `farmingContextSummary`, `grammarSummary`, and `adaptiveRecoveryContext` in full, then a FULL AUTO MODE block stating the no-script premise, the early/final-wave strategy split, the Oberon prohibitions, and the verbatim sentence "Output ONLY a single-turn command string. No explanations. Use '0' to skip skills.", plus a ban on wave/turn separators. The user prompt adds the wave label ("Wave N of M" / "FINAL WAVE (...)"), turn, the deployed-servant and NP-type maps keyed by the stable `.name` labels, and a final-wave-specific Oberon-in-slot-C example (`g1`/`h1`). The `.name` keys render as `A=B` rather than the earlier `[1]`/`[2]` brackets, so the grammar's `a`–`i` letters and the prompt's slot letters finally agree; that closes the headline issue from the sibling Tier-1/2 review. Output handling parses the trimmed response and rejects commands whose `[0,0]` slice is empty unless the raw response was exactly `"0"` — the same guard the advisor uses, correctly distinguishing a real skip from junk that merely parses. What is missing is any sanitization or retry for prose-wrapped answers (an `AutoSkillCommand.parse` throw becomes a silent null, i.e. issue 4's degrade path); `maxTokens = 128` is also generous for a grammar-only reply — the model can spend it on the explanation the prompt forbids.

### Settings surface and strings

The toggle sits in the global settings battle group inside `AnimatedVisibility(llmConfigured)`, re-derived from the four key prefs including the custom endpoint, so it satisfies "only shown when LLM keys configured" and matches what `LlmClient` actually tries first. The Quest Waves stepper (range 1..5) was added to the per-config start wave/turn group, and the new English strings live in `values/localized.xml` per `docs/agents/translations.md`, with translated copies left to the POEditor sync as that guide prescribes. The remaining loose end is the unreferenced `p_max_waves_summary` (issue 7).

### Test coverage

The scripts-side suite pins the Battle contract from both sides: a planner command replaces `autoSkill.execute`; a null planner result skips skills without touching AutoSkill; a null holder falls back to the scripted path; an `executeCommand` failure is swallowed; and a context test pins `planTurn` receiving stage/turn, `.name`-keyed servant and NP-type maps, `isFinalWave` and `waveCount` against a real `BattleState` advanced past its initial `-1`. The app-module gating tests enumerate all four `shouldUseAiTurnPlanner` truth combinations, and the advisor tests cover its output guards. Gaps: the swallow test above should be amended to assert abort exceptions still propagate once issue 3 is fixed; final-wave propagation is only tested with `maxWaves = 1`, so the `stage == maxWaves - 1` boundary on a normal 3-wave quest is untested; nothing covers the planner receiving cooldown availability (issue 2's seam); and the app module tests the advisor's output guards but has no counterpart for `AiTurnPlanner`'s junk-output/`"0"`/empty-`[0,0]` guards even though the class is plain Kotlin plus Timber and a mockable `LlmClient` — the same shape `AiSkillAdvisorTest` already uses.

### File map

Full diff: `git diff 2cb41ec1..HEAD` plus the uncommitted working-tree delta listed below.

- `scripts/.../IAiTurnPlanner.kt` (new) — pure-JVM planner interface with per-turn context parameters and no-throw contract (doc/behavior mismatch noted in issue 4).
- `scripts/.../AiTurnPlannerHolder.kt` (new) — nullable-planner wrapper for Hilt injection.
- `app/.../llm/AiTurnPlanner.kt` (new) — LLM-backed planner; full knowledge summaries plus full-auto instructions in the system prompt, wave/NP-type context in the user prompt, guarded parse.
- `app/.../di/script/ScriptsModule.kt`, `ScriptsModuleGating.kt` — `AiTurnPlannerHolder` provider gated on key+pref; no-op picker/advisor overrides track the widened signatures.
- `scripts/.../modules/Battle.kt` — AI Auto Mode branch calling `planTurn` instead of `autoSkill.execute`; advisor fallback preserved; (uncommitted) cooldown reset/availability/`cooldownTurn` wiring.
- `scripts/.../modules/AutoSkill.kt` — (uncommitted) cooldown recording in `executeCommand` with explicit `cooldownTurn`.
- `scripts/.../modules/SkillCooldownTracker.kt`, its test (untracked) — per-run skill cooldown state and availability list.
- `scripts/.../IAiSkillAdvisor.kt`, `ICardPicker.kt` — widened signatures with NP-type (and advisor cooldown) context parameters.
- `scripts/.../models/FieldSlot.kt`, `TeamSlot.kt` — stable `.name` labels for prompt slot keys.
- `scripts/.../modules/Card.kt` — per-turn NP-type map passed into the card picker.
- `app/.../llm/AiCardPicker.kt`, `AiSkillAdvisor.kt`, `FgoKnowledgeBase.kt` — NP-type prompt context, cooldown prompt line, new NP-type/wave/output guidance blocks.
- `app/src/main/assets/knowledge/fgo_farming_meta.json` — 885-line corpus expansion (currently unread by code, issue 6).
- `scripts/.../prefs/IPreferences.kt`, `IBattleConfig.kt`; `prefs/.../PreferencesImpl.kt`, `PrefsCore.kt`, `BattleConfig.kt`, `BattleConfigCore.kt` — `useAiAutoMode` global pref chain and `maxWaves` per-config chain.
- `app/.../ui/settings/BattleGroup.kt` — AI Auto Mode switch shown only when an LLM key/custom endpoint is configured.
- `app/.../ui/battle_config_item/StartWaveTurn.kt` — Quest Waves stepper.
- `app/src/main/res/values/localized.xml` — AI Auto Mode and Quest Waves strings (one unused).
- `scripts/src/test/.../AiTurnPlannerTest.kt` (new), `BattleFallbackTest.kt`; `app/src/test/.../ScriptsModuleGatingTest.kt`, `AiSkillAdvisorTest.kt` context — planner contract tests, updated fallback tests, gating truth table, advisor parse guards.
- `.agents/tasks/ai-auto-mode-optionBC/part1/notes.md` — base sha, commit chain, validation log.
- Untracked `.agents/tasks/fga-ex-knowledge-tier1-tier2/` — sibling task's review artifacts; harmless, but keep out of this feature's commits.

</details>
