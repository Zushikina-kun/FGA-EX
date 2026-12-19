# Group E Review

**Base SHA:** `907159f0`  
**Commits reviewed:** `4f081907` (original Group E), `b4417505` (review blocker fixes)  
**Build evidence:** `:scripts:test` BUILD SUCCESSFUL, `:app:compileDebugKotlin` BUILD SUCCESSFUL (recorded in both commit messages)

---

## E1 — skipBattleIntro pref chain

**IBattleConfig** (`scripts/prefs/IBattleConfig.kt`): `val skipBattleIntro: Boolean` added.

**BattleConfigCore** (`prefs/core/BattleConfigCore.kt`): `maker.bool("skip_battle_intro", true)` — key name and default match the task.

**BattleConfig** (`prefs/BattleConfig.kt`): `override val skipBattleIntro by prefs.skipBattleIntro` — delegation is correct. `export()`/`import()` use `sharedPrefs.all`, so the new pref is automatically included without extra wiring.

**AutoBattle.support()** (`scripts/entrypoints/AutoBattle.kt`): The tap loop uses `for (i in 0 until 5)` with an inner `break` (not `return@repeat`), so early exit on `BattleScreen` detection is genuine. The final `screenCheckRegion.exists` call is branched: 10 s on the `skipBattleIntro=true` path and 15 s on the `false` path, preserving D1's event-driven wait without regression. Both `battleSafeMiddleOfScreenClick` and `screenCheckRegion` exist in `BattleScreenLocations.kt`.

**UI** (`ui/battle_config_item/BattleConfigScreen.kt`): Toggle placed in `CommandCard` composable, correctly reads from `config.skipBattleIntro` (a `BattleConfigCore` property, consistent with how `useAiCardPicker` is wired in the same file). The toggle is not gated on `vm.llmConfigured`, which is correct — it is independent of LLM.

**Strings** (`res/values/localized.xml`): `p_skip_battle_intro` and `p_skip_battle_intro_summary` added.

---

## E2a — Non-empty command validation

**IAiSkillAdvisor** (`scripts/IAiSkillAdvisor.kt`): Return type changed from `String?` to `AutoSkillCommand?`. Contract comment updated.

**AiSkillAdvisor** (`llm/AiSkillAdvisor.kt`): Parses once; checks `parsed[0, 0].isEmpty()` and returns `null` with a `Timber.w` log if the slice is empty. The prompt was updated to forbid wave/turn separators. The `",#,a1b2"` rejection path is correct: `",#,"` is the wave separator, so `",#,a1b2"` splits into `["", "a1b2"]` — wave-0 is the empty string, which parses to an empty action list, triggering the null return.

**`"0"` (NoOp)** parses as `SpecialCommand.NoOp` → `AutoSkillAction.Atk.noOp()`, producing a one-element list at [0,0], so it correctly passes the non-empty check and is returned as a valid command.

---

## E2b — Single parse

**Battle.kt** (`scripts/modules/Battle.kt`): The `?.let { parsedCommand -> autoSkill.executeCommand(parsedCommand, 0, 0) }` block uses the already-parsed `AutoSkillCommand` directly. The old `AutoSkillCommand.parse(it)` second parse is gone. The unused `import` of `AutoSkillCommand` in `Battle.kt` was also removed.

---

## E2c — Provider gating tests

**ScriptsModuleGating** (`app/di/script/ScriptsModuleGating.kt`): Pure `object` with no Android or Hilt imports — `hasLlmKey`, `shouldUseAiSkillAdvisor`, `shouldUseAiCardPicker`. All three methods are delegated from `ScriptsModule` providers.

**ScriptsModuleGatingTest** (`app/src/test/.../ScriptsModuleGatingTest.kt`): 14 tests covering all branch combinations (blank/whitespace keys, single-key-set cases, toggle on/off, both-false). Located in `app/src/test/` with only `kotlin.test` imports — runs as a plain JVM test.

**ScriptsModule** (`app/di/script/ScriptsModule.kt`): Both `provideCardPicker` and `provideAiSkillAdvisor` now delegate key detection and feature gating to `ScriptsModuleGating`. Behavior is preserved; the unused `AutoSkillCommand` import was cleaned up in the no-key stub lambda.

---

## Tests updated

**AiSkillAdvisorTest**: Updated for `AutoSkillCommand?` return type. Added tests for the empty-[0,0] rejection case and the `"0"` NoOp case. The dual `every { client.complete(...) }` stub in the empty-actions test is intentional — the second `every` replaces the first, so only `",#,a1b2"` runs.

**BattleFallbackTest**: All four mock stubs updated from `returns "a1b2"` / `returns "0"` to `returns AutoSkillCommand.parse("a1b2")` / `returns AutoSkillCommand.parse("0")`. Test logic and assertions are unchanged.

---

## Verdict

No blockers. All five requirement areas (E1 pref chain, E1 tap loop, E2a validation, E2b single parse, E2c gating tests) are correctly implemented and covered. Build evidence is complete.
