# AI skill fallback recovery loop closed out

This change adds an AI-assisted recovery path for battle turns where `AutoSkill.execute()` throws: a pure-JVM `IAiSkillAdvisor` interface in `scripts/`, a network-backed `AiSkillAdvisor` in `app/llm/`, a public `AutoSkill.executeCommand()` that runs a caller-supplied command, and a full prefs chain plus settings toggle (`use_ai_skill_fallback`) gating the whole thing. The Hilt provider in `ScriptsModule` returns a null-only no-op advisor when no LLM key is configured or the toggle is off, so the feature is inert by default. This is the second review pass over the Group C commit: every blocking issue from the prior review (early return skipping the attack phase, the broken `"0"` special-case, missing fallback tests, the hardcoded string in `LlmGroup`, and the committed `scripts/bin` artifacts) has been fixed and verified in the current tree.

**Watch for:** A fallback string that parses successfully but carries wave/turn separators (for example `"1,a1b2"`) validates in the advisor yet executes an empty action list at index `[0,0]`, silently producing a skill-less turn instead of surfacing the failure (**likely**). Nothing else blocking remains.

**Verdict**: APPROVED

---

## High-level view

The fallback turn now flows through the complete normal turn sequence: the AI command's `NPUsage` is assigned into the existing `npUsage` slot and execution continues into skill spam, the attack tap, and card selection. When the advisor returns null, the pref is off, or the suggested command itself throws, the original exception propagates through the unchanged manual-recovery notification path, so behavior with the toggle off is byte-for-byte the pre-existing failure mode.

The advisor's validation and Battle's execution are two separate parses of the same string: `AiSkillAdvisor` parses to validate and returns the raw string, `Battle.kt` parses again before calling `executeCommand`. Because execution always reads the command at `[0, 0]`, parse success alone does not guarantee the string does anything at that index.

Test coverage now spans both halves of the contract: `BattleFallbackTest` exercises the executing, null-advice, failing-command, and disabled paths and asserts card selection still happens on surviving turns; `AiSkillAdvisorTest` pins the null-on-error and parse-validated-response behavior, with `mockk` added to the app module's test dependencies.

<details>
<summary>Issues (3)</summary>

1. **Fallback validation ignores wave/turn indexing** — `AiSkillAdvisor` accepts any string `AutoSkillCommand.parse` succeeds on, but `Battle` executes `command[0, 0]`. A response like `"1,a1b2"` (actions under wave 1, wave 0 empty) validates and then executes an empty action list, yielding `NPUsage.none` and a skill-less turn with no error surfaced — indistinguishable from a deliberate `"0"` skip. Validate `command[0, 0].isNotEmpty()` (or reject wave/turn separator codes in the fallback prompt/response) before returning the string. (**likely**)

2. **Double parse across the advisor boundary** — the same string is tokenized once inside `suggestFallback` for validation and again in `Battle.performBattle()` for execution. Harmless at this call frequency, but returning the parsed `AutoSkillCommand` (or validating at the point of use only) would remove the second tokenization and make the "validated" claim structural. (**confirmed**, cosmetic)

3. **Hilt provider gating untested** — the `provideAiSkillAdvisor` branches (no-op advisor when keyless or toggled off, real advisor otherwise) have no test coverage; only the Battle-side gating and the advisor itself are tested. (**confirmed**, gap)

</details>

<details>
<summary>Details</summary>

### Fallback turn no longer abandons the attack phase

The prior pass's blocking bug — a bare `return` after the AI skill phase that left the turn without a card tap — is gone. The catch block now computes a nullable `fallbackNpUsage` and returns it as the value of the `npUsage` expression, so the surviving path runs `skillSpam.spamSkills()`, `clickAttack()`, shuffle checking, and `card.clickCommandCards(...)` exactly as a healthy turn does. The `"0"` special-case was dropped rather than repaired: `'0'` is `SpecialCommand.NoOp`, so parsing and executing `"0"` already yields `NPUsage.none` with no skill taps, which is precisely the intended "skip skills, still click cards" behavior. `BattleFallbackTest` locks all of this in, including the assertion that a disabled fallback never consults the advisor and that a suggested command which also throws rethrows the original exception rather than the secondary one.

### Validation-to-execution gap at command index [0,0]

`AutoSkillCommand.get(stage, turn)` returns an empty list whenever the index falls outside the parsed table, and `AutoSkill.executeCommand` treats an empty action list as a no-op returning `NPUsage.none`. Meanwhile `AutoSkillCommand.parse` happily accepts wave (`WaveTurn.Wave`) and turn separators, building a multi-stage table from a single string. The advisor's prompt asks for a single-turn command and its validation only checks that parse succeeds, so a model answer containing separators — or a command whose wave-0/turn-0 slice is empty — passes validation and then silently executes nothing. The turn still completes with cards, so nothing stalls, but a genuine provider misfire is reported as a successful recovery. One line of `command[0, 0].isNotEmpty()` in the advisor (plus rejecting responses containing the separator codes outright) closes it; `LlmClient.parseContent` already guarantees the response body is non-blank, so blank strings cannot reach this path. The same gap is why the interface returns `String?` and forces the second parse in `Battle.kt`; returning the parsed command instead would collapse both this and the double-parse note.

### Failure-mode boundaries

With the toggle off, the catch block skips the advisor entirely and rethrows through the manual-recovery notification path, preserving pre-fallback behavior exactly (verified by the disabled-path test). With the toggle on, every failure mode is fail-closed: a null suggestion, an LLM exception, or an exception from the fallback command itself all converge on rethrowing the original battle exception — no path silently swallows a failure except the empty-`[0,0]` case above. `AiSkillAdvisor.suggestFallback` wraps its entire body in a single try/catch returning null, satisfying the never-throws contract the interface documents.

### Purity and repo hygiene

`IAiSkillAdvisor.kt` is import-free, keeping `scripts/` clear of Android and network dependencies The `scripts/bin/` mirror tree and stale `.class` binaries flagged last pass are deleted and now covered by `.gitignore`, leaving a clean working tree with no tracked binaries. The `LlmGroup` literal was restored to `stringResource(R.string.p_llm_custom_key_hint)` resolved outside the non-composable summary lambda, so the localization pipeline is back in play for all key fields.

</details>

<details>
<summary>File map</summary>

- `scripts/src/.../IAiSkillAdvisor.kt` — new pure-JVM one-method interface documenting the never-throws contract
- `scripts/src/.../modules/AutoSkill.kt` — `execute()` deduplicated through the new public `executeCommand()`; no exception handling added
- `scripts/src/.../modules/Battle.kt` — advisor constructor param; catch block computes fallback `NPUsage` and falls through to the normal attack flow
- `scripts/src/.../prefs/IPreferences.kt` — `useAiSkillFallback` added to the interface
- `scripts/src/test/.../modules/BattleFallbackTest.kt` — fallback path tests: execute, skip, null advice, failing command, disabled toggle
- `prefs/.../core/PrefsCore.kt` — `use_ai_skill_fallback` raw pref delegate
- `prefs/.../PreferencesImpl.kt` — interface delegation for the new pref
- `app/.../llm/AiSkillAdvisor.kt` — LLM call with parse validation, null on any exception
- `app/.../di/script/ScriptsModule.kt` — `@ScriptScope` provider returning a no-op advisor when keyless or toggled off
- `app/.../ui/settings/BattleGroup.kt` — toggle entry next to manual recovery
- `app/src/main/res/values/localized.xml` — English strings for the toggle title and summary
- `app/.../ui/settings/LlmGroup.kt` — key-field hints moved to blank-fallback summaries; custom-key hint back on the string resource
- `app/build.gradle.kts` — `mockk` added to app test dependencies
- `.gitignore` — `scripts/bin/` and agent research notes excluded
- `scripts/bin/...` — mirror sources and compiled classes removed from tracking

Full diff: `git -C c:\xampp\htdocs\FGA-EX diff HEAD~1...HEAD`

</details>
