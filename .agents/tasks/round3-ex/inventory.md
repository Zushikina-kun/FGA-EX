# Round 3-EX dirty-tree inventory

- Branch: `master`
- HEAD: `2f02bf753ae452ebbe164f70009c97027bbd48b9` (matches the round base; the previous attempt left no commits)
- Total dirty/untracked entries: 5 (4 modified, 1 untracked). Nothing else is dirty.

## Modified files (all additions only, 12 insertions total)

| Path | Partial change |
|---|---|
| `prefs/src/main/java/io/github/fate_grand_automata/prefs/core/PrefsCore.kt` | Adds one pref: `val supportImageDownloadUrl = maker.string("support_image_download_url", default = "")` next to `supportImagesExtractedVersion`. |
| `prefs/src/main/java/io/github/fate_grand_automata/prefs/PreferencesImpl.kt` | Adds `override var supportImageDownloadUrl by prefs.supportImageDownloadUrl` in the support prefs object, wiring the new pref to the interface. |
| `scripts/src/main/java/io/github/fate_grand_automata/scripts/prefs/IPreferences.kt` | Adds `var supportImageDownloadUrl: String` to `IPreferences` (1 line). |
| `app/src/main/res/values/localized.xml` | Adds 8 lines: a `Download Support Images` comment block plus 7 new strings (`p_download_support_images`, `_summary`, `_url_label`, `_url_hint`, `_download`, `_success`, `_error`). |

## Untracked files

| Path | Partial change |
|---|---|
| `app/src/main/java/io/github/fate_grand_automata/ui/pref_support/DownloadSupportImagesViewModel.kt` | New Hilt `@HiltViewModel` for the feature: fetches a JSON manifest (`servants`/`ces` arrays of `{name, url}`) over OkHttp, downloads each image and writes it via `StorageProvider.writeSupportImage(kind, name)`; exposes `DownloadState` (Idle/Downloading/Success/Error). |

## State assessment of the partial work

- All symbols the untracked ViewModel references already exist in tracked code: `SupportImageKind` (`scripts/`), `StorageProvider.writeSupportImage`, `PrefsCore`, and the `okhttp` dependency (`gradle/libs.versions.toml` + `app/build.gradle.kts`, added in an earlier committed step).
- Missing to complete the feature: no Compose UI/screen consumes `DownloadSupportImagesViewModel` (nothing references it yet), none of the 7 new `localized.xml` strings are referenced anywhere outside `localized.xml`, and no values-* translations were synced (expected, they come from POEditor).
- No build/test run was performed for this inventory, per instructions.
