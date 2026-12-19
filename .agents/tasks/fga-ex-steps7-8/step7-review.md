# Step 7 Review — LLM infrastructure + NL→AutoSkill + Battle Script Generator UI

Commit: `31457315` — feat: Step 7 — LLM infrastructure, NL→AutoSkill, battle script generator UI

## Build/test evidence (from commit message)

- `:scripts:test` → BUILD SUCCESSFUL (all tests pass)
- `spotlessApply` → BUILD SUCCESSFUL
- `:app:compileDebugKotlin` → not run (no Android SDK in CI environment)

---

## 7a — Dependencies

- `gradle/libs.versions.toml`: `okhttp = "4.12.0"` added in `[versions]`; `okhttp = { group = "com.squareup.okhttp3", name = "okhttp", version.ref = "okhttp" }` added in `[libraries]`. ✓
- `app/build.gradle.kts`: `implementation(libs.okhttp)` added. ✓
- `AndroidManifest.xml`: `android.permission.INTERNET` added. ✓

## 7b — LLM prefs

- `scripts/prefs/ILlmPreferences.kt`: pure Kotlin interface, three `val` properties (`llmBaseUrl`, `llmApiKey`, `llmModelName`). No Android or network imports. ✓
- `IPreferences.kt`: `val llm: ILlmPreferences` added. ✓
- `PrefsCore.kt`: `llmBaseUrl`, `llmApiKey`, `llmModelName` added via `maker.string(...)` with sensible defaults (Groq endpoint, empty key, `llama-3.3-70b-versatile`). ✓
- `PreferencesImpl.kt`: anonymous `ILlmPreferences` object delegates all three properties via property delegation. ✓

## 7c — LlmClient / AutoSkillPromptBuilder

- `LlmClient.kt` (`app/llm/`): OkHttp POST, `callTimeout(30s)`, `readTimeout(60s)`, OpenAI-compatible messages array, `org.json` for body construction, throws descriptive messages on HTTP errors or empty body, parses `choices[0].message.content`. ✓
- `AutoSkillPromptBuilder.kt`: system prompt includes full token grammar (a–i servant skills, j/k/l master skills, o command spell, 4/5/6 NPs, t+digit target, x order change, n+digit face cards, 0 no-op, comma turn separator, `#` wave separator). Three concrete few-shot examples. ✓

## 7d — AiSkillGeneratorDialog / SkillCommandGroup / ViewModel

- `AiSkillGeneratorDialog.kt`: `AlertDialog` with multiline `OutlinedTextField` (minLines=3), Generate button (disabled when blank or loading), `CircularProgressIndicator` during load, red error text, result display, Apply button (shown only after generation), Cancel `TextButton`. All required elements present. ✓
- `SkillCommandGroup.kt`: `AutoAwesome` icon button added before the existing edit button; opens `AiSkillGeneratorDialog`; Apply callback writes to `cmd`. ✓
- `BattleConfigScreenViewModel.generateSkillCommand`: `suspend fun`, `withContext(Dispatchers.IO)`, reads `prefs.llm`, constructs `LlmClient`, calls `complete()`. ✓

## 7e — LlmGroup / SettingsScreen

- `LlmGroup.kt`: `fun SettingsEntries.llmGroup(prefs: PrefsCore)` — matches the extension function pattern of `BattleGroup.kt` and `AdvancedGroup.kt`. All three `stringResource()` and `icon()` calls are inside `item { ... }` lambdas (which carry `@Composable` context via `SettingsEntry.content`). No composable calls outside item lambdas. ✓
- `SettingsScreen.kt`: `SettingsTab.Llm` added to enum, `stringRes` mapping to `R.string.p_llm_settings`, `llmGroup(vm.prefsCore)` call in the `when` branch. ✓

## String resources

All 10 strings verified in `localized.xml`: `p_llm_settings`, `p_llm_base_url`, `p_llm_api_key`, `p_llm_model_name`, `ai_skill_generator_title`, `ai_skill_generator_description_label`, `ai_skill_generator_description_hint`, `ai_skill_generator_generate`, `ai_skill_generator_apply`, `ai_skill_generator_cancel`, `ai_skill_generator_result_label`, `ai_skill_generator_error_generic`, `ai_skill_generator_button_desc`. ✓ (13 total; task said "at least" all required ones.)

## Module boundary

`ILlmPreferences` lives in `scripts/prefs/` — pure JVM Kotlin, no Android or OkHttp imports. `LlmClient` and `AutoSkillPromptBuilder` live in `app/llm/`. Boundary is maintained. ✓

## Findings

No blockers found.

**Notes (non-blocking, out of scope per review rules):**

- `LlmClient` is instantiated per `generateSkillCommand` call, creating a new `OkHttpClient` each time. OkHttp recommends a shared singleton. This is a performance note, not a correctness or data failure.
- The `Response` object in `LlmClient.complete()` is not wrapped in `use {}`. When `response.body?.string()` throws an `IOException` during read, the response (and its connection) is not closed. The common success path is unaffected because `ResponseBody.string()` closes the body after reading; the leak only occurs on a mid-read IO failure. This is a minor resource-leak edge case, not a reachable correctness or data failure for normal use.
