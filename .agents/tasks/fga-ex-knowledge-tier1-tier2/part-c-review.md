# Skill cooldown tracking feeding the AI skill advisor

A new `@ScriptScope SkillCooldownTracker` in `scripts/modules` records every servant and master skill token (`a`-`i`, `j`-`l`) as `AutoSkill.executeCommand` executes it, keyed by a derived global turn index, and exposes `availableSkills()` for prompts. `IAiSkillAdvisor.suggestFallback()` gained an `availableSkills` parameter defaulting to the full token list, `AiSkillAdvisor` appends the list to the recovery user prompt with an "only use tokens from this list" instruction, and `Battle` forwards `skillCooldownTracker.availableSkills(state.stage * 10 + state.turn)` at the fallback call site while resetting the tracker in `resetState()`. Both AI call sites pass the real stage/turn-derived index as the new `cooldownTurn` parameter so single-turn AI commands are attributed to the correct turn. Unit tests cover recording, cooldown-gated availability, list filtering, and reset, and the coder's commit message records green `spotlessApply`, `:scripts:test`, and `:app:compileDebugKotlin` runs.

Watch for: the commit's headline ("AI only suggests available skills") holds only for the fallback advisor — the primary AI Auto Mode planner still receives no cooldown context and its commands are executed unfiltered, so the main AI path can still cast skills that are on cooldown. The `stage * 10 + turn` turn encoding over-reports availability at wave boundaries and collides once a wave runs past ten turns, and skills cast by `SkillSpam` and the shuffle path are never recorded, both of which push tokens into the "available" list that the game still considers on cooldown.

**Verdict**: NEEDS_CHANGES

## High-level view

The tracker itself is the right shape: pure JVM, constructor-injected under `@ScriptScope`, a single mutable map of token to last-used turn index, reset from `Battle.resetState()` so state never leaks across runs. Because `AutoSkill.execute()` delegates to `executeCommand`, preset-driven runs record usage through the same funnel as AI-generated commands, and both AI call sites pass an explicit `cooldownTurn` that maps the single-turn AI command onto the battle's real stage/turn.

The turn index is the weakest link. `state.stage * 10 + state.turn` treats every wave as at most ten turns and every wave as ten index steps, so a skill used early in a wave that ends quickly shows as available one real turn later at the next wave's start, and waves longer than ten turns produce colliding indices. Combined with the blanket six-turn cooldown applied to every skill regardless of its real per-skill cooldown, the availability list is a heuristic that errs in both directions.

The cooldown gate reaches only the recovery advisor. `IAiTurnPlanner.planTurn` has no availability parameter, `Battle` executes the planner's command without filtering it against the tracker, and `SkillSpam` plus the shuffle path's master-skill cast bypass `executeCommand` entirely, so those casts never mark tokens as used.

Tests cover the tracker's contract directly (record, cooldown-gated availability, filtering, reset) and the existing suites were updated for the widened signatures, but nothing asserts that `Battle` forwards the filtered list into `suggestFallback` or the real turn index into `cooldownTurn`; the mockk verifications use `any()` for exactly those arguments.

<details>
<summary>Issues (6)</summary>

1. **Planner path bypasses cooldown gating** — AI Auto Mode's `planTurn` receives no available-skills context and its returned command is executed unfiltered, so the primary AI path can still plan on-cooldown skills. Thread the availability list into `planTurn` (or filter the planned command's skill tokens in `Battle`) the same way the fallback advisor now gets it.
2. **Turn-index encoding over-reports availability across waves** — `stage * 10 + state.turn` advances ten index steps per wave boundary while only one real turn passes, so a skill used early in a wave that ends quickly appears available at the next wave's turn 0; waves longer than ten turns also produce colliding indices. Track a monotonic per-run turn counter (e.g. increment in `onTurnStarted`) instead of deriving it from stage/turn.
3. **Blanket six-turn cooldown for every skill** — `TYPICAL_COOLDOWN_MAX = 6` is applied to all servant and master skills, withholding skills whose real cooldown is shorter and offering tokens whose real cooldown is longer. Acceptable as a heuristic, but state the assumption in the tracker's docs and prefer erring unavailable (raise the constant or track per-skill values when known).
4. **Off-tracker skill casts** — `SkillSpam.spamSkills()` casts servant skills directly via `Caster` and `Battle.shuffleCards()` casts master skill C, neither of which records usage in the tracker, so the availability list over-reports after spam or a shuffle. Record those casts (or gate spam off in AI Auto Mode, as the earlier option-BC review already suggested).
5. **Availability list silently narrows the fallback grammar** — `availableSkills` contains only `a`-`l`, while the recovery prompt says "Only use tokens from this list", so the advisor can no longer emit NP tokens (`4`/`5`/`6`) or the command spell (`o`) that `grammarSummary` documents and `AutoSkillCommand.parse` accepts. Include those tokens in the list alongside the cooldown-gated skill letters, or reword the instruction to bind only skill letters.
6. **Battle-side forwarding untested** — no test asserts that the fallback path passes `skillCooldownTracker.availableSkills(...)` into `suggestFallback` or that either AI call site passes `state.stage * 10 + state.turn` as `cooldownTurn`; the updated verifications use `any()` for those arguments. Add assertions capturing those argument values (e.g. a seeded tracker whose filtered list is verified verbatim).

</details>

<details>
<summary>Details</summary>

### Turn-index encoding and the blanket cooldown model

`AutoSkill.executeCommand` attributes each recorded skill to `cooldownTurn`, and both AI call sites plus the preset path derive it from `state.stage * 10 + state.turn`. The mapping is sound only while each wave spans at most ten turns and each wave boundary is worth ten turns of cooldown. Neither assumption reflects the game. `RunState` resets `turn` to -1 on every stage change, so within a wave the index is exact, but crossing from wave `s` to wave `s+1` always jumps the index by ten minus the source turn, while the game ticks skill cooldowns by exactly one turn across that boundary. The failure direction is the harmful one: a skill used on turn 0 of a wave that the party clears in one or two turns is reported available at the next wave's turn 0 (index difference ≥ 10 ≥ the six-turn threshold) after a single real turn has passed, and the advisor is then explicitly told to use it. Waves that run past ten turns collide outright — stage `s` turn 10 and stage `s+1` turn 0 share an index, which can make a freshly used skill look stale or vice versa; long boss fights are exactly where this matters. **Confirmed** for the arithmetic; the gameplay impact is **likely** severity because a bad suggestion turns into a failed cast attempt rather than a crash.

The cooldown value itself is one constant for every token. Real FGO cooldowns vary per skill (commonly five to nine turns depending on rank and upgrades), so a rank-ten short-cooldown skill is withheld for six turns while a long-cooldown skill is re-offered too early. Since the tracker exists to stop the LLM from suggesting unusable skills, the safer bias is to over-withhold: raise the default, or key per-skill cooldowns when the knowledge base eventually knows them.

### Cooldown context reaches the advisor, not the planner

The deliverables named for this tier are present on the fallback side, but the primary AI Auto Mode path is untouched by this change. `IAiTurnPlanner.planTurn` takes stage, turn, deployed servants, NP card types, final-wave and wave-count context but no availability information, and `Battle` executes `plannedCommand` without checking its skill tokens against the tracker. A planner that re-suggests `a1` every turn — precisely the repetitive behavior LLMs drift toward — will keep attempting a cast that the game rejects, and each attempt is even recorded as a fresh use, freezing the token out of the fallback list too. The prior AI Auto Mode review already called out this asymmetry; it remains unaddressed while the commit message claims "AI only suggests available skills". **Confirmed** by reading `Battle.performBattle` and `IAiTurnPlanner`. The same turn's `skillSpam.spamSkills()` still runs after the planner command in AI Auto Mode, so spam-configured users get a second uncoordinated skill source whose casts are also invisible to the tracker.

### Unrecorded casts outside executeCommand

Every path that casts skills through `AutoSkillCommand` actions now records usage, which is the right funnel, but two cast paths sit outside it. `SkillSpam.spamSkills()` matches each configured skill's icon on screen and calls `caster.castServantSkill` directly, and `Battle.shuffleCards()` casts master skill C (`l`) for the shuffle without going through the command executor. Neither marks the token as used, so after a spam-heavy turn the tracker still lists those skills as available and the advisor will recommend them again next turn. **Confirmed** by reading both call paths.

### Availability list as a prompt contract, and test coverage

The tracker unit tests deliver the task's stated contract directly: availability before first use, unavailability immediately after use and before the six-turn threshold, availability at and after the threshold, list filtering of used tokens, full-list restoration after reset, and a reset-clears-everything sweep. What the suite still does not pin down is the wiring this tier was actually about. The updated `BattleFallbackTest` verifications construct `suggestFallback(-1, -1, 0, "boom")` and `executeCommand(any(), 0, 0, any())`, matching the new arguments only through mockk's default-parameter equality — the test passes a real tracker precisely so its untouched output equals the interface's default full list, a coupling the in-code comment acknowledges but that silently stops matching the moment `Battle` seeds the tracker or the default list changes shape. No test asserts the fallback path forwards a *filtered* list or that either AI call site computes `state.stage * 10 + state.turn` for `cooldownTurn`; both are exactly the regressions this change could ship. A tracker seeded with `recordSkillUsed('a', ...)` before the fallback scenario, verified by capturing the sixth argument, would close the gap.

One prompt-level consequence deserves a decision: the availability list holds only the skill letters, and the instruction reads "Only use tokens from this list." `grammarSummary` documents NP tokens and the command spell, and `AutoSkillCommand.parse` accepts them, so a recovery command like `4j1` is now discouraged by the prompt even though the executor handles it. Since NPs and command spells are not cooldown-gated skills, appending them to the listed tokens (or scoping the instruction to skill letters) preserves the intent without narrowing what the advisor may emit. The app-module prompt builder remains outside the JVM test module by design, so this constraint is enforced nowhere but in the prompt text. **Likely** impact: fewer recovery options offered to the model in exactly the stuck-state scenarios the fallback exists for.

### File map

- `scripts/.../modules/SkillCooldownTracker.kt` — new pure-JVM `@ScriptScope` tracker: per-token last-used turn map, `recordSkillUsed`, `isAvailable` with a six-turn default cooldown, `availableSkills` over `a`-`l`, `reset`.
- `scripts/.../modules/AutoSkill.kt` — constructor gains the tracker; `executeCommand` gains `cooldownTurn` (defaulting to `stage * 10 + turn`) and records servant/master skill tokens after each cast.
- `scripts/.../modules/Battle.kt` — tracker injected; `resetState` resets it; both AI call sites pass the stage/turn-derived `cooldownTurn`; fallback call forwards `availableSkills`.
- `scripts/.../IAiSkillAdvisor.kt` — `suggestFallback` gains `availableSkills: List<Char>` defaulting to the full token list.
- `app/.../llm/AiSkillAdvisor.kt` — recovery user prompt appends the availability list with an only-use-these-tokens instruction.
- `app/.../di/script/ScriptsModule.kt` — no-op advisor override widened for the new parameter.
- `scripts/src/test/.../SkillCooldownTrackerTest.kt` — new six-test coverage of record/availability/filter/reset.
- `scripts/src/test/.../BattleFallbackTest.kt`, `AiTurnPlannerTest.kt` — constructor and mock/verify arities updated for the tracker and the four-argument `executeCommand`.

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`
</details>
