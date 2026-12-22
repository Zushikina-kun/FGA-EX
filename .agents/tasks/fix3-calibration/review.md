# Calibration UI honest-labeling

The `CalibrationGroup` button previously said "Run Calibration," implying a measurement or scan happened at tap time. The underlying code has only ever saved screen dimensions; no NP gauge sampling occurs. This commit updates three strings — button label, calibrated status, not-calibrated status — plus the confirm dialog title and message to match what the feature actually does. No logic changed.

**Watch for:** The calibrated-status format string switched from a single `%s` (a formatted date) to two integer positional arguments (`%1$d`×`%2$d`). The old code passed a date string; the new code passes `data!!.deviceWidth` and `data!!.deviceHeight`. That argument count and type change must match the new format string exactly, or the app crashes at that UI path at runtime. *(confirmed — verified in diff; build passed)*

**Verdict**: APPROVED

## High-level view

The only behavioral change is in display text. The confirm dialog, button label, calibrated status, and not-calibrated status all now describe dimension saving rather than a calibration scan. The underlying `CalibrationViewModel` and all save/reset logic are untouched.

The format-string change from `%s` to `%1$d`×`%2$d` is the one mechanical risk. The Kotlin call site passes `data!!.deviceWidth` and `data!!.deviceHeight` — two `Int` values that match the `%d` specifiers. `compileDebugKotlin` succeeded, confirming no type mismatch. `scripts/` has no changes in this commit.

<details>
<summary>Issues (0)</summary>

No blocking concerns.

</details>

<details>
<summary>File map</summary>

- `app/src/main/java/io/github/fate_grand_automata/ui/settings/CalibrationGroup.kt` — removed unused `DateFormat`/`Date` imports; switched calibrated-status string arg from formatted date to `deviceWidth`×`deviceHeight`
- `app/src/main/res/values/localized.xml` — updated button label, calibrated/not-calibrated status strings, confirm dialog title and body

Full diff: `git -C c:/xampp/htdocs/FGA-EX diff HEAD~1..HEAD`

</details>
