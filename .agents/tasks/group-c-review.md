# AI skill fallback and anomaly recovery

When `AutoSkill.execute()` throws during a battle turn, the new path queries an LLM for a one-turn recovery command and either executes it or skips skills rather than immediately halting the run. The feature is wired through a full prefs chain (`use_ai_skill_fallback`), a pure-JVM interface (`IAiSkillAdvisor`) in `scripts/`, a network-capable implementation (`AiSkillAdvisor`) in `app/llm/`, and a Hilt provider in `ScriptsModule` that returns a no-op when no key is configured or the toggle is off. `AutoSkill` gains a public `executeCommand()` for the fallback path.

**Watch for:** The `return` that exits `performBattle()` after a successful AI fallback skips the entire attack phase — `skillSpam`, `clickAttack`, and `card.clickCommandCards` are never called — leaving the turn without a card selection (**confirmed** blocking). The `"0"` special-case in Battle.kt is also semantically wrong: `AutoSkillCommand.parse("0")` succeeds (char `'0'` maps to `SpecialCommand.NoOp`), so the skip-execution branch and the execute branch converge on the same broken early `return` (**confirmed**).

**Verdict**: NEEDS_CHANGES

---

## High-level view

The fallback execution block in `Battle.performBattle()` returns early after a successful AI command, but `performBattle()` is responsible for the entire turn — skill phase, spam, attack button, and card selection. Returning after only the AI skill phase means the game never receives a card tap for that turn, which will stall or desync the automation loop.

`AiSkillAdvisor.suggestFallback` validates the LLM response by parsing it, discards the parsed object, and returns the raw string; `Battle.kt` then parses the same string a second time before executing. Harmless, but returning the parsed command from the advisor would tighten the contract.

The fallback path has no test coverage anywhere — neither the Battle catch-block behaviour nor the advisor's null-on-exception contract.

---

<details>
<summary>Issues (5)</summary>

1. **Early return skips attack phase** — `return` in the AI fallback branch exits `performBattle()` before `skillSpam.spamSkills()`, `clickAttack()`, and `card.clickCommandCards()` are reached. The turn has no card selection and the run will stall. Remove the `return` and continue into the normal attack flow, assigning `npUsage` from `executeCommand` (or `NPUsage.none` for a skip). (**confirmed**)

2. **`"0"` special-case is semantically wrong** — `AutoSkillCommand.parse("0")` does not throw; `'0'` is `SpecialCommand.NoOp.autoSkillCode` and parses to `AutoSkillAction.Atk.noOp()`. Both the skip-execution path and the execute path currently hit the same broken `return`. Executing the parsed `"0"` command already produces `NPUsage.none` with no skill taps, so the guard can be dropped once the early return is removed. (**confirmed**)

3. **No test coverage for the fallback path** — there are no tests for `Battle.performBattle()` with a throwing `autoSkill` and a non-null advisor response, nor for `AiSkillAdvisor.suggestFallback()` returning `null` on exception. (**confirmed**)

4. **Hardcoded untranslated string in LlmGroup** — `summary = { it.ifBlank { "Leave blank for Ollama" } }` replaces `stringResource(R.string.p_llm_custom_key_hint)` with a literal English string, bypassing the localization pipeline that `localized.xml` exists to serve. Restore the string resource (or add the literal to `localized.xml` and drop the now-unused `p_llm_custom_key_hint` entry). (**confirmed**)

5. **Build artifacts and research notes bundled in the diff** — the commit includes the `scripts/bin/` mirror tree catch-up, a stale `Battle_Factory.class` binary, and `.agents/tasks/fga-ex-animation-skip-research.md`. The `bin` mirror of `AutoBattle.kt` carries a `skipNp` timing change that already landed in `scripts/src` in an earlier commit, so it is catch-up rather than a new behaviour change, but committed `.class` files will keep producing meaningless diffs. Consider untracking `scripts/bin/`. (**confirmed**)

</details>

<details>
<summary>Details</summary>

### Early return leaves the turn without an attack phase

`Battle.performBattle()` owns the full turn sequence: wait → servant tracking → skills → spam → attack button → card selection. The new fallback block sits inside the `catch` on `autoSkill.execute()`, and when the advisor returns a non-null command it ends with a bare `return`:

```kotlin
if (fallbackCmd != null) {
    if (fallbackCmd != "0") {
        try {
            val parsed = AutoSkillCommand.parse(fallbackCmd)
            autoSkill.executeCommand(parsed, 0, 0)
        } catch (_: Exception) { }
    }
    // AI handled it (or suggested 0 = skip skills) — do NOT throw
    return   // ← exits performBattle() here
}
```

Everything after this point in `performBattle()` — `skillSpam.spamSkills()`, `clickAttack()`, `card.clickCommandCards()` — is unreachable on the fallback path. The game is now waiting for a card tap that will never come, which typically causes the automation loop to time out or mis-detect the battle state on the next iteration. The fix is to remove the `return` and let execution fall through to the existing attack logic; `npUsage` must be assigned first (it is declared as a definite `val`), which the compiler will enforce.

### `"0"` guard does not match the parser's behaviour

The intent for `"0"` is "skip skills this turn". In the parser, `'0'` is `SpecialCommand.NoOp.autoSkillCode`, which produces `AutoSkillAction.Atk.noOp()` — an `Atk` with an empty NP set and zero cards-before-NP. `AutoSkillCommand.parse("0")` succeeds and returns a valid command that, when executed, fires no skill taps and yields `NPUsage.none`. The `if (fallbackCmd != "0")` guard therefore adds no behaviour: executing the parsed `"0"` command is already a skill-less turn. Both branches reach the same `return`, which is the actual bug; once that return is removed the guard can be deleted outright.

### Double parse in the validation/execution round-trip

`AiSkillAdvisor.suggestFallback` calls `AutoSkillCommand.parse(trimmed)` purely to validate and discards the result; `Battle.kt` parses the same string again before executing. Two full tokenisations per fallback event is cheap, but returning `AutoSkillCommand` from `suggestFallback` instead of a raw string would make the advisor's "validated" claim structural rather than incidental, and remove the possibility of the string mutating between validation and execution.

</details>

---

<details>
<summary>File map</summary>

- `scripts/src/.../IAiSkillAdvisor.kt` — new one-method interface for skill fallback
- `scripts/src/.../modules/AutoSkill.kt` — new public `executeCommand()` mirroring `execute()` against a caller-supplied command
- `scripts/src/.../modules/Battle.kt` — AI fallback catch block; `IAiSkillAdvisor` constructor param
- `scripts/src/.../prefs/IPreferences.kt` — `useAiSkillFallback: Boolean` added
- `app/.../llm/AiSkillAdvisor.kt` — concrete implementation: LLM call plus parse validation, null on any exception
- `app/.../di/script/ScriptsModule.kt` — `@ScriptScope` provider for `IAiSkillAdvisor`, no-op when keyless or toggled off
- `app/.../ui/settings/BattleGroup.kt` — toggle UI item for the new pref
- `app/.../res/values/localized.xml` — string resources for the toggle
- `prefs/.../PrefsCore.kt` — raw `use_ai_skill_fallback` pref delegate
- `prefs/.../PreferencesImpl.kt` — interface delegation for the new pref
- `app/.../ui/settings/LlmGroup.kt` — `hint` → `summary` lambdas for key fields; one string literal replaces a resource
- `scripts/bin/.../AutoBattle.kt` — bin-mirror catch-up of an earlier `skipNp` timing change (src already had it)
- `scripts/.../SupportSelectionTest.kt` — mock for `mlbFallback` added to satisfy the interface
- `.agents/tasks/fga-ex-animation-skip-research.md` — research note on animation skips; not production code
- `scripts/bin/...` — mirror copies of the src changes plus an updated `Battle_Factory.class`

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`

</details>
