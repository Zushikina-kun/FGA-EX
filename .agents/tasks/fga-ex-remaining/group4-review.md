# Per-support script override when preferred servant is selected

When a preferred support servant is found, the user can configure a separate AutoSkill command string that replaces the battle config's script for that entire run. The preference is stored per-battle-config in `SupportPrefsCore` as `supportOverrideScript`. `PreferredSupportSelection` writes it to an in-memory `pendingScriptOverride` on `IPreferences` after a successful match; `Battle.resetState()` clears it at the start of each run; `Battle.performBattle()` reads it on the non-AI-Auto-Mode path and calls `AutoSkillCommand.parse()` + `autoSkill.executeCommand()` instead of the normal `autoSkill.execute()`.

Watch for: **possible** — `AutoSkillCommand.parse(overrideScript)` is called inside `performBattle()` on every turn rather than once per run. Not a correctness issue, but worth fixing before shipping to avoid unnecessary repeated allocation across multi-wave battles.

**Verdict**: APPROVED

---

## High-level view

The override's data flow is clean: `ISupportPreferences.supportOverrideScript` is a plain persisted string, `IPreferences.pendingScriptOverride` is a non-persisted `var` that acts as a one-run signal, and `resetState()` is the clearing site.

UI validation added in the fix commit uses `runCatching { AutoSkillCommand.parse(value) }` to block syntactically invalid strings at save time. Without this, a malformed override string would reach the uncaught `parse()` call inside `performBattle()` and throw mid-battle. The summary string was updated to tell users the override has no effect under AI Auto Mode, which is accurate since the override sits in the `else` branch of the AI Auto Mode gate.

The override path calls `autoSkill.executeCommand(overrideCommand, state.stage, state.turn)` without passing `cooldownTurn`, but `executeCommand` defaults `cooldownTurn` to `skillCooldownTracker.currentTurn`, so skills cast under an override are attributed to the correct turn — same as the normal path.

Spam V2 interaction is consistent: Spam V2 fires when `autoSkillResult == NPUsage.none`, and an override command with no NP specified will return `NPUsage.none` and trigger Spam V2 as expected.

The fix commit's test coverage addresses the three cases that matter: `pendingScriptOverride` set vs not set in `PreferredSupportSelection`, and `executeCommand` vs `execute` chosen in `Battle`.

---

<details>
<summary>Issues (1)</summary>

1. **Override parse re-runs every turn** — `AutoSkillCommand.parse(overrideScript)` is called on every call to `performBattle()` for the duration of the override run. The string is fixed once `pendingScriptOverride` is set; cache a `pendingScriptOverrideCommand: AutoSkillCommand?` alongside it, or parse once at assignment time, to avoid repeated allocation across waves.

</details>

<details>
<summary>Details</summary>

## Per-turn parse inside performBattle

Inside the non-AI-Auto-Mode branch, `Battle.performBattle()` does:

```kotlin
val overrideScript = prefs.pendingScriptOverride
if (overrideScript != null) {
    val overrideCommand = AutoSkillCommand.parse(overrideScript)
    autoSkill.executeCommand(overrideCommand, state.stage, state.turn)
} else {
    autoSkill.execute(state.stage, state.turn)
}
```

`AutoSkillCommand.parse` is called on every turn. For a 3-wave battle that's three parses of the same string. Parsing is deterministic and the UI-side validation guarantees the string is well-formed, so there is no correctness risk — but the allocation is unnecessary. The natural fix is a `pendingScriptOverrideCommand: AutoSkillCommand?` field on `IPreferences`/`PreferencesImpl`, set at the same time as the string, so `performBattle` reads the already-parsed command directly.

</details>

---

<details>
<summary>File map</summary>

- `scripts/.../prefs/ISupportPreferences.kt` — added `supportOverrideScript: String` to the interface
- `scripts/.../prefs/IPreferences.kt` — added `pendingScriptOverride: String?` in-memory var with KDoc
- `scripts/.../supportSelection/PreferredSupportSelection.kt` — sets `pendingScriptOverride` after a successful match
- `scripts/.../modules/Battle.kt` — clears override in `resetState()`; routes to `executeCommand` when override is set
- `prefs/.../core/SupportPrefsCore.kt` — persists `support_override_script` as a string pref
- `prefs/.../SupportPreferences.kt` — delegates `supportOverrideScript` to the core pref
- `prefs/.../PreferencesImpl.kt` — implements `pendingScriptOverride` as a plain nullable var
- `app/.../pref_support/PreferredSupportScreen.kt` — adds `EditTextPreference` for override script with parse-validation lambda
- `app/src/main/res/values/localized.xml` — adds `support_override_script` and updated summary string
- `scripts/.../SupportNpLevelSelectionTest.kt` — stubs `supportOverrideScript = ""` for interface compliance
- `scripts/.../SupportOverrideScriptTest.kt` — new test: set vs not-set behaviour in `PreferredSupportSelection`
- `scripts/.../BattleFallbackTest.kt` — two new tests: override → `executeCommand`, null override → `execute`

Full diff: `git -C c:\xampp\htdocs\FGA-EX\.worktrees\fga-ex-remaining show 888a9691` and `git ... show 94f7201b`

</details>
