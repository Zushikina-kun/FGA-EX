# Group I review — downloadable support servant/CE image packs

Commits under review (branch `master`, clean tree at `f218ea19`):
- `05e6186c` feat: supportImageDownloadUrl pref chain
- `51e651b7` chore: round3-ex dirty-tree inventory notes (docs only)
- `f218ea19` feat: downloadable support servant/CE image packs from manifest URL

Verification evidence: the commit messages of `05e6186c` and `f218ea19` record
`spotlessApply` (clean), `:scripts:test` (BUILD SUCCESSFUL) and
`:app:compileDebugKotlin` (BUILD SUCCESSFUL) run after the changes. No suites were
re-run, per the review brief.

## I1 — Pref chain (commit 05e6186c)

- `scripts/src/main/java/io/github/fate_grand_automata/scripts/prefs/IPreferences.kt`:
  `var supportImageDownloadUrl: String` added to `IPreferences`. Pure Kotlin
  interface property; no Android or network imports introduced into `scripts/`.
- `prefs/src/main/java/io/github/fate_grand_automata/prefs/core/PrefsCore.kt`:
  `val supportImageDownloadUrl = maker.string("support_image_download_url", default = "")`
  alongside `supportImagesExtractedVersion`. Key and default match the task spec.
- `prefs/src/main/java/io/github/fate_grand_automata/prefs/PreferencesImpl.kt`:
  `override var supportImageDownloadUrl by prefs.supportImageDownloadUrl` at class
  level, matching the existing `override var scriptMode by prefs.scriptMode` pattern
  (`var` interface property needs a read-write delegate; `Pref<T>` supports both).
- Completeness: `PreferencesImpl` is the only `IPreferences` implementor in the repo
  (grep confirms; the scripts tests use `mockk<IPreferences>(relaxed = true)`, which
  tolerates the new property). No duplicate or dead wiring from the abandoned attempt
  remains: the pref appears exactly once in each of the three layers, and the working
  tree is clean.

## I2 — DownloadSupportImagesViewModel (commit f218ea19)

`app/src/main/java/io/github/fate_grand_automata/ui/pref_support/DownloadSupportImagesViewModel.kt`:

- Manifest handling matches the required shape: `org.json.JSONObject` with
  `servants`/`ces` arrays of `{name, url}`; malformed entries are skipped with a
  Timber log (`manifestEntries`), and a missing array (`optJSONArray` → null)
  degrades to an empty list rather than crashing.
- Network: OkHttp `OkHttpClient` with `callTimeout(30s)`/`readTimeout(60s)`. OkHttp is
  already a declared dependency (`gradle/libs.versions.toml`: `okhttp = "4.12.0"` plus
  the `[libraries]` entry; `app/build.gradle.kts`: `implementation(libs.okhttp)` from the
  earlier committed LLM step), and `android.permission.INTERNET` is present in
  `AndroidManifest.xml`. No new inline dependency coordinates were added by this group.
  Both HTTP helpers wrap the `Response` in `use {}` and fail with a descriptive
  `error("HTTP <code> for <url>")` on non-2xx.
- Storage target: writes go through `storageProvider.writeSupportImage(kind, name)`
  (`StorageProvider.writeSupportImage` → `SupportImageWriter`), the same path Support
  Image Maker and `SupportImageExtractor` use. Layout verified against
  `SupportImageExtractor.extract`: servants land in `support/servant/<name>/<file>.png`
  (writer creates the `<name>` sub-directory from the `"name/file.png"` split) and CEs
  in `support/ce/<file>.png`; non-`.png` URL basenames fall back to `"<name>.png"`.
  `createNoMediaFile()` is invoked before writing, matching the extractor's behavior,
  so MediaStore keeps ignoring the folder.
- Failure tolerance: each image is fetched and written inside its own `try`/`catch`
  that increments `failed` and logs via Timber, then continues the loop; only the
  manifest fetch itself escalates to `DownloadState.Error`. Counts are reported as
  `Success(count, failed)`; the Storage group renders partial results distinctly
  (`p_download_support_images_partial`).
- Coroutine/threading: blocking OkHttp `execute()` calls and SAF writes run under
  `withContext(Dispatchers.IO)`; `MutableStateFlow.value` is safe to set from the IO
  dispatcher and collectors on the main thread pick it up.
- Module purity: the ViewModel lives in `app/` and imports only app/scripts/prefs-core
  types plus OkHttp/org.json/Timber. The only `scripts/` change in the whole group is
  the one-line `IPreferences` property; no Android, OkHttp or java.net imports were
  added under `scripts/`.

## I3 — Settings UI (commit f218ea19)

- `StorageGroup.kt`: an `EditTextPreference` bound to
  `vm.prefsCore.supportImageDownloadUrl` (title `p_download_support_images_url_label`,
  blank summary falls back to the resolved URL hint string) and a
  "Download Support Images" `Preference` whose summary is derived from the ViewModel's
  `DownloadState` (idle summary, in-progress image name, success/partial counts, error
  message) and which is disabled while the URL is blank or a download is running.
  Both components match their real signatures: `Pref<String>.EditTextPreference(title,
  icon, summary: (String) -> String)` in `ui/prefs/EditTextPreference.kt` and the
  `Preference(title, summary: String, icon, enabled, onClick)` overload in
  `ui/prefs/Preference.kt`; `Pref<T>.remember()` exists in `ui/prefs/Preference.kt`,
  covering the `ui.prefs.remember` import.
- Placement on the Storage tab (same group as "extract default support images") is the
  right scope: the action populates the same support-images folder that entry manages,
  whereas the Preferred Support screen is per-battle-config. This is a placement choice
  within the approved "Settings UI" requirement, not extra behavior.
- Wiring: `SettingsScreen` gains a `downloadVm: DownloadSupportImagesViewModel`
  parameter (default `viewModel()`), threads it into `SettingsContent` and
  `storageGroup`, and `FgaApp.kt` supplies `hiltViewModel()` at the Settings nav
  entry. `SettingsViewModel.prefsCore` is a public constructor val, so
  `vm.prefsCore.supportImageDownloadUrl` resolves. `collectAsState()` on the
  `StateFlow` comes from the imported `androidx.compose.runtime.collectAsState`.
- Dialog patterns: the EditText preference reuses the repo's existing preference
  dialog machinery; progress/success/error feedback is delivered through the summary
  line and the disabled state, consistent with how the extraction entry reports
  progress. No bespoke dialog code was added.

## I4 — localized.xml strings

All eight new strings are present in `app/src/main/res/values/localized.xml`
(`p_download_support_images`, `_summary`, `_url_label`, `_url_hint`, `_progress`,
`_success`, `_partial`, `_error`), using the file's quoting style and positional
format args (`%1$s`, `%1$d`, `%2$d`). Every string referenced from
`StorageGroup.kt` exists, and the dead attempt's unused plain `_download` label is
gone (grep shows no `p_download_support_images_download` anywhere). Per
`docs/agents/translations.md`, `values-*` copies arrive from the POEditor sync, so
their absence here is expected and correct.

## Findings

None. The pref chain is complete across all three layers, the ViewModel uses the
already-declared OkHttp dependency and writes to the real support-images storage
layout while continuing past individual image failures, `scripts/` stays pure JVM,
and every new user-visible label is present in `localized.xml`.
