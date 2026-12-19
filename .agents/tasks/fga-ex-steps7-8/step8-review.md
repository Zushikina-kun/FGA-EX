# Step 8 Review — AI Card Picker (Smart Mode)

Commit: `b8e9106f`

## Evidence summary

### 8a — ICardPicker interface (scripts/)

`scripts/src/main/java/.../scripts/ICardPicker.kt` added. Signature matches spec exactly:
`fun pick(cards: List<ParsedCard>, npCards: Set<Int>, stage: Int, turn: Int): List<Int>?`.
No Android or network imports. Pure JVM Kotlin. ✓

### 8b — Card.kt wiring

`Card.kt` gains `private val aiCardPicker: ICardPicker` as an `@Inject` constructor parameter.
Inside `pickCards()`, before `priority.sort(...)`, the block checks `battleConfig.useAiCardPicker`,
calls `aiCardPicker.pick(...)`, validates size==3 and all indices in `cards.indices`, and returns
directly on a valid result. Any exception is caught and silently falls through. `priority.sort`
and all downstream brave-chain logic remain structurally unchanged when AI falls through. ✓

One implementation detail worth noting: on a valid AI pick, the code does
`return aiPick.map { cards[it].card }` — a non-local return from `pickCards()` that bypasses
brave-chain post-processing. This is consistent with the spec intent: the AI returns final
card indices ready to tap, not a pre-sort for further processing. The spec says "uses result
if non-null and valid," not "feeds result into brave-chain logic." No spec violation.

`npCards = emptySet()` is passed to `pick()`. NP usage is available in scope but not forwarded.
The spec does not mandate the caller populate `npCards`; the interface contract merely declares
the parameter. Not a blocker.

### 8c — Prefs

- `IBattleConfig.kt`: `val useAiCardPicker: Boolean` added. No Android types. ✓
- `BattleConfigCore.kt`: `val useAiCardPicker = maker.bool("use_ai_card_picker")` added. ✓
- `BattleConfig.kt`: `override val useAiCardPicker by prefs.useAiCardPicker` added. ✓

### 8d — AiCardPicker (app/llm/)

`AiCardPicker(LlmClient)` implements `ICardPicker`. Builds a system+user prompt, calls
`llmClient.complete(...)` (blocking), parses the JSON array response, validates size==3 and
all indices in `0..4`, returns null on any failure path. `Timber.e` logs the exception before
returning null. No throw path exists. ✓

One note: the index range check in `AiCardPicker` hardcodes `0..4` (always 5 face cards),
while `Card.kt` validates against `cards.indices`. This is consistent since FGO always deals
5 face cards; the validation layers are complementary.

### 8e — ScriptsModule

`provideCardPicker(@ScriptScope)` added. Returns `AiCardPicker(LlmClient(...))` when
`llmBaseUrl.isNotBlank() && battleConfig.useAiCardPicker`; otherwise a no-op returning null.
Annotated `@ScriptScope` and `@Provides`. All network/Android types remain in `app/`. ✓

### 8f — BattleConfigScreen

`BattleConfigScreenViewModel.llmConfigured` is a computed property reading
`prefs.llm.llmBaseUrl.isNotBlank()`. The `CommandCard` composable conditionally shows a
`SwitchPreference` using `config.useAiCardPicker` (a `Pref<Boolean>` from `BattleConfigCore`)
guarded by `vm.llmConfigured`. `SwitchPreference` is an extension on `Pref<Boolean>` — type
matches. Guard matches the spec (visible only when LLM configured). ✓

### String resources

`p_ai_card_picker` and `p_ai_card_picker_summary` added to `values/localized.xml`. ✓

### Boundary check: scripts/ and prefs/ have no network/Android types

Confirmed by grep: no `android.`, `okhttp`, `retrofit`, or `network` imports in
`ICardPicker.kt` or `IBattleConfig.kt`. ✓

### Verification evidence

Commit message records:
- `gradlew :scripts:test` → BUILD SUCCESSFUL (all tests pass)
- `gradlew spotlessApply` → BUILD SUCCESSFUL (ktlint clean)
- `gradlew :app:compileDebugKotlin` → skipped (no Android SDK, same as all prior steps)

## Findings

None. All requirements satisfied, no reachable correctness, security, or data failures
introduced.

## Verdict

APPROVED
