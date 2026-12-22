# Screenshot Drops preference shows dynamic save-path summary

The `screenshotDrops` SwitchPreference previously showed a static summary string that didn't tell the user where files actually land. This commit makes the summary reactive: it reads the user-selected storage folder from `SettingsViewModel.storageSummary` and shows either `Saves PNG screenshots to <rootDir>/drops/ after each battle.` or a prompt to configure storage first. `battleGroup` now takes `SettingsViewModel` instead of `PrefsCore` directly. `scripts/` is untouched.

Watch for: The old `p_screenshot_drops_summary` string is now unreferenced by any Kotlin code but was not removed — a dead-resource issue (confirmed). No blocking concerns.

**Verdict**: APPROVED

---

## High-level view

The old static summary string `p_screenshot_drops_summary` remains in `localized.xml` with no code reference after this change. It won't be displayed, but translators will continue to maintain it unnecessarily.

---

<details>
<summary>Issues (1)</summary>

1. **Orphaned string `p_screenshot_drops_summary`** — the original summary string is still present in `localized.xml` but is no longer referenced by any Kotlin code. Remove it to avoid translators maintaining a string that is never displayed.

</details>

<details>
<summary>Details</summary>

### Orphaned summary string

`p_screenshot_drops_summary` ("Save a screenshot of the drops after every battle, to the 'drops' folder") was the previous static summary. The diff adds two new strings and switches the reference in `BattleGroup.kt`, but the old string is left in place with no remaining Kotlin reference. The two new strings — `p_screenshot_drops_summary_with_path` (with `%1$s` for the root dir name) and `p_screenshot_drops_summary_no_storage` — are correctly used. The dead original is the only loose end.

</details>

---

<details>
<summary>Files changed</summary>

| File | Change |
|------|--------|
| `app/…/ui/settings/BattleGroup.kt` | Signature changed to accept `SettingsViewModel`; dynamic summary computed from `vm.storageSummary` for the screenshotDrops preference |
| `app/…/ui/settings/SettingsScreen.kt` | Call site updated to pass `vm` instead of `vm.prefsCore` |
| `app/src/main/res/values/localized.xml` | Two new string resources added for the with-path and no-storage summary variants |

Full diff: `git diff HEAD~1..HEAD`

</details>
