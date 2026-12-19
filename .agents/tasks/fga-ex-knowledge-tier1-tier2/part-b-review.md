# Servant NP types wired into AI card-picker and skill-fallback prompts

Per-slot NP card types (Buster/Arts/Quick/Unknown) now flow from `ServantTracker` into every LLM prompt path. `ICardPicker.pick()` and `IAiSkillAdvisor.suggestFallback()` each gained an optional `servantNpTypes` map with an `emptyMap()` default, so existing call sites and the DI no-op implementations keep compiling; `Card.kt` and `Battle.kt` build the maps per turn from `servantTracker.deployed` plus `getNpCardType()`. `FgoKnowledgeBase.buildCardPickerSystemPrompt()` gained an "NP TYPE CONTEXT" paragraph explaining first-card bonuses and brave chains, and each card description in the picker prompt now reads `servant=A(BusterNP)`. The commit also carries the parallel Tier-1/2 planner wiring (`IAiTurnPlanner.planTurn` gained `npCardTypes`, plus `maxWaves`-driven final-wave detection), and relocates the AI Auto Mode toggle from the per-config screen to global settings. `scripts/` stays pure JVM: the only scripts-module additions are the interface parameters and a `.name` label on `TeamSlot`/`FieldSlot`, both reflection-free of Android. Recorded validations (commit message): `spotlessApply`, `:app:compileDebugKotlin`, and `:scripts:test` (317 tests) all pass.

Watch for: the planner prompt still renders slot keys as `TeamSlot.toString()` brackets (`[2]=Arts`) at HEAD even though `.name` labels were added for exactly this purpose, and the three prompt paths key their NP-type maps differently (field-slot letters vs team-slot letters). Uncommitted edits on the reviewed files already fix part of this and must land with the change.

**Verdict**: APPROVED

## High-level view

The Tier-1 contract is implemented as specified. `ServantTracker.getNpCardType()` already resolves the current NP type per team slot, including transformed servants (Mélusine-style form swaps) and skill-changed types, so the prompt maps inherit correct, up-to-date values with no new detection logic. `Card.kt` builds a team-slot-keyed map for the card picker and `Battle.kt` a field-slot-keyed map for the skill advisor; both interfaces keep defaults, and `ScriptsModule`'s null-object implementations were updated to the new signatures.

The prompt-label layer is the weak spot. The planner path keys its maps with `toString()` output like `[1]`/`[2]` instead of the new `.name` letters, so the AutoSkill grammar letters (`a`-`f`) never appear verbatim in the planner prompt, and the same servant can be labeled "A" in one prompt and "D" in another depending on which map produced it. Working-tree edits that switch the planner path to `.name` keys exist but are uncommitted, so the reviewed commit and the validated tree diverge.

The card picker's final-wave hint still hardcodes `stage >= 2` while the planner now uses the user-configurable `maxWaves`, so the two AI paths can disagree about which wave is final on 1-, 2-, 4-, or 5-wave quests. Test coverage grew on the planner path (including a new assertion that `planTurn` receives NP card types and final-wave context) but the two deliverables named in this task — `pick()` and `suggestFallback()` receiving NP types — have no Battle/Card-side assertions.

<details>
<summary>Issues (8)</summary>

1. **Planner prompt slot keys render as brackets** — at HEAD, `Battle.kt` builds `deployedServants`/`npCardTypes` with `TeamSlot.toString()`/`FieldSlot.toString()` keys, so the planner prompt shows `{[1]=[2]}` instead of grammar letters. Commit the working-tree edits that switch these to `.name`.
2. **Field/team slot-label collision across prompts** — the advisor's NP-type map is keyed by field-slot letters (A-C), the planner's and picker's by team-slot letters (A-F); since both namespaces reuse A-C, the LLM can conflate a field slot with a party slot. Key every NP-type map by field-slot letters (grammar-aligned) or spell out "field slot A (party slot D)".
3. **Card-picker final-wave heuristic ignores maxWaves** — `AiCardPicker.pick()` keeps the hardcoded `stage >= 2` hint while the planner uses `battleConfig.maxWaves`; thread the wave count into `pick()` so both paths agree on non-3-wave quests.
4. **Dead constructor fallback in AiCardPicker** — `ScriptsModule` never passes the new `servantNpTypes` constructor parameter, so `ifEmpty { this.servantNpTypes }` can only ever see the empty default. Remove the constructor parameter or wire a per-run snapshot; two sources of truth invite drift.
5. **Tier-1 forwarding paths untested** — the new scripts test asserts the planner receives NP card types, but nothing asserts `Card.pickCards` forwards `servantNpTypes` to `ICardPicker.pick()` or that the advisor fallback path passes its map. Add Battle/Card-side verifications like the planner one.
6. **Knowledge-base prompt factual nits** — the Quick first-card bonus is quoted as "+20% star drop" (commonly cited as roughly +10%), and "boosts the NP if fired this turn" overgeneralizes the Buster-first interaction (it affects Buster NPs specifically). Soften or correct both lines.
7. **Reviewed commit diverges from validated tree** — uncommitted modifications to `Battle.kt`, `IAiTurnPlanner.kt`, `AiTurnPlanner.kt`, and `AiTurnPlannerTest.kt` sit on top of HEAD; the label fix in item 1 only exists there. Land them so the commit under review is the tree that was tested.
8. **Bundled out-of-scope UI changes** — the useAiAutoMode relocation, maxWaves stepper, and planner prompt tightening ride along with the Tier-1 change; acceptable per the commit message, but the new `p_max_waves_summary` string is never referenced. Use it as the stepper's summary or drop it.

</details>

<details>
<summary>Details</summary>

### NP-type sourcing and the three prompt maps

`ServantTracker.getNpCardType(teamSlot)` resolves `changedNpCardTypes` (skill-temporary changes) first, then the form-specific map for transformed servants, then falls back to `Unknown`. Both new maps call it directly, so the prompt context tracks NP-type changes without duplicating detection. `Card.kt` keys its map by `teamSlot.name` and `AiCardPicker` looks up `npTypes[card.servant.name]`; `ParsedCard.servant` is a `TeamSlot` attributed by the parser's face-card matching, so the lookup lines up, and unmatched cards degrade to `(UnknownNP)` rather than crashing the prompt. `Battle.kt` keys the advisor's map by `fieldSlot.name`, which matches the AutoSkill grammar letters the advisor's recovery prompt asks for. One consequence of keying by team slots: when a backline servant (say party slot D) is on field slot A, the picker prompt calls them servant D while the advisor prompt calls the same servant slot A. Each prompt stands alone so nothing breaks, but a model reading "Slot A=Buster NP" alongside `servant=D(BusterNP)` has no statement tying the two labels together.

### Planner prompt labels defeat the new `.name` API

`TeamSlot.name` and `FieldSlot.name` were added specifically to give prompts stable letter keys, and the advisor and picker use them. The planner path at HEAD does not: `deployedMap` uses `slot.toString() to teamSlot.toString()` and `npTypes` re-keys a `teamSlot.toString()` map, producing `TeamSlot.toString()`'s `[$position]` form (`[1]`-`[6]`) in both prompt lines. The planner's system prompt leans on `knowledgeBase.grammarSummary` for the `a`-`f` skill letters, so the model must infer that `[2]` means servant `b` with nothing in the prompt saying so. The uncommitted working-tree edits replace both builders with `.name` keys and fix the two prompt captions from "party slot" to "team slot"; those edits are the correct completion of this change and need to be committed alongside it. Even after that fix, `npCardTypes` stays keyed by team slot while the grammar letters and the advisor's map use field slots; that field/team label collision is issue 2.

### Final-wave detection is inconsistent between AI paths

The planner path now computes `isFinalWave = state.stage >= battleConfig.maxWaves - 1` and the new settings stepper exposes `maxWaves` per battle config (default 3), which is what lets AI Auto Mode treat a 4- or 5-wave quest correctly at the skill layer. The card picker still derives its wave hint from `stage >= 2` alone and receives neither the wave count nor a final-wave flag through `ICardPicker.pick()`. On a 5-wave quest the picker will tell the model to prioritize Buster on wave 3 while the planner is still telling it to charge NP, and on a 1-wave quest the picker never emits the final-wave hint at all. Extending the pick signature (defaulted, as this change already does for `servantNpTypes`) or deriving the hint in `Card.kt` where `battleConfig` is available would close the gap.

### Knowledge-base prompt block

The new "NP TYPE CONTEXT" paragraph teaches the model to use the per-card NP-type suffix — Buster-first for Buster-NP servants, Arts-first for NP regeneration, Quick-first for star generation — plus a brave-chain note for the DPS servant, in the `servant=A(BusterNP)` format `AiCardPicker` actually emits. Two statements are inaccurate: the Quick first-card star bonus is stated as +20% where community references put it near +10%, and the Buster line implies any NP benefits from a Buster first card, when the interaction is specific to Buster NPs. Both are heuristic guidance rather than parsed values, so nothing downstream enforces them, but a model that overweights Quick chains because of the inflated number will pick worse card orders.

### Interfaces, DI, and scripts purity

`ICardPicker.pick()` and `IAiSkillAdvisor.suggestFallback()` both append `servantNpTypes: Map<String, String> = emptyMap()`, so callers that omit the argument still compile, satisfying the stated compatibility constraint. `ScriptsModule`'s no-op implementations were updated to the widened signatures, and the real `AiCardPicker`/`AiSkillAdvisor` providers are unchanged apart from the picker's new (currently unused) constructor parameter. The scripts-module additions stay pure JVM: the `.name` properties use `::class.simpleName`, which requires no Android dependency, and no Hilt/Android import entered `scripts/`. `IAiTurnPlanner.planTurn` gained `npCardTypes` without a default; every in-repo implementation and mock was updated in the same commit, but the planner interface does not enjoy the source-compatibility guarantee the task required for the other two.

### Bundled UI relocation and settings surface

Riding along with the Tier-1 work: the per-config "AI Auto Mode" switch is removed from `BattleConfigScreen` and re-appears in global settings inside `BattleGroup`, gated by `AnimatedVisibility(llmConfigured)` so it only shows when an LLM key or custom URL exists. The relocation also fixes a real mismatch: `Battle.kt` reads the global `prefs.useAiAutoMode`, and the old per-config screen bound that same global `PrefsCore.useAiAutoMode` toggle, so the switch's placement implied per-config behavior it never had. The new stepper binds `battleConfigCore.maxWaves`, which the planner actually reads. One loose end: `p_max_waves_summary` is defined but never referenced by the stepper.

### Test coverage

The scripts suite gained a fourth test asserting that `planTurn` receives stage 0, the deployed-servant map, the NP-card-types map keyed by `TeamSlot.A.toString()`, `isFinalWave = true` for a 1-wave config, and `waveCount = 1`; the mock setup also stubs `getNpCardType` per slot, and the stage counter is advanced after Battle construction to survive `resetState()`. What remains untested is exactly this task's contract: nothing verifies that `Card.pickCards` passes a team-slot-keyed NP-type map into `ICardPicker.pick()`, and nothing exercises the advisor fallback branch that forwards `servantNpTypes`. The app-module prompt builders (`AiCardPicker`, `AiSkillAdvisor`, `FgoKnowledgeBase`) remain outside the JVM test module by design, so their prompt text is verified only by compilation and by reading — the slot-label and wave-hint issues above live precisely in that untested seam.

### File map

- `scripts/.../ICardPicker.kt`, `IAiSkillAdvisor.kt`, `IAiTurnPlanner.kt` — widened signatures; NP-type maps defaulted to `emptyMap()` on the two task-named interfaces.
- `scripts/.../models/TeamSlot.kt`, `FieldSlot.kt` — stable `.name` letter labels for prompt keys.
- `scripts/.../modules/Battle.kt` — per-turn NP-type maps for advisor (field-slot keys) and planner (team-slot keys at HEAD); `maxWaves`-based final-wave detection.
- `scripts/.../modules/Card.kt` — builds and forwards the team-slot-keyed NP-type map to `aiCardPicker.pick()`.
- `app/.../llm/AiCardPicker.kt` — per-card `servant=X(TypeNP)` descriptions; constructor-level NP-type fallback (currently unwired).
- `app/.../llm/AiSkillAdvisor.kt` — appends "Servant NP types: Slot A=Buster NP, ..." to the recovery user prompt.
- `app/.../llm/AiTurnPlanner.kt` — NP-card-type prompt line, tightened output instructions, final-wave labeling.
- `app/.../llm/FgoKnowledgeBase.kt` — new "NP TYPE CONTEXT" guidance block in the card-picker system prompt.
- `app/.../di/script/ScriptsModule.kt` — no-op `pick()`/`suggestFallback()` overrides updated for the new parameters.
- `app/.../ui/settings/BattleGroup.kt`, `ui/battle_config_item/*`, `res/values/localized.xml` — AI Auto Mode toggle relocated to global settings; Quest Waves stepper and strings.
- `scripts/src/test/.../AiTurnPlannerTest.kt` — planner mock signatures widened; new test asserting NP card types and final-wave context reach `planTurn`.

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`
</details>
