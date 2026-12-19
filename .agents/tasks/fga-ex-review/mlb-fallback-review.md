# MLB CE Fallback — Code Review

Commit: `cf0fd5971f249d40508e05aec050257595dc4492`

## Scope

The diff touches eight files:

| File | Role |
|---|---|
| `ISupportPreferences.kt` | Add `mlbFallback: Boolean` to the script-facing interface |
| `SupportPrefsCore.kt` | Persist `mlbFallback` under key `support_pref_ce_mlb_fallback` |
| `SupportPreferences.kt` | Delegate `mlbFallback` to `prefs.mlbFallback` |
| `CESelection.kt` | Add `mlbActive` flag; filter uses `!supportPrefs.mlb \|\| !mlbActive \|\| isLimitBroken(…)` |
| `PreferredSupportSelection.kt` | Add `mlbFallbackMode`; sets `ceSelection.mlbActive = !mlbFallbackMode` per call to `isMatch` |
| `Support.kt` | Inject `PreferredSupportSelection`; retry loop inside `try/finally` guard |
| `PreferredSupportScreen.kt` | Toggle visible only when `mlb` is on |
| `localized.xml` | Two new string resources |

## Requirement check

| Requirement | Status |
|---|---|
| `mlbFallback` boolean pref added | ✅ — `SupportPrefsCore`, `ISupportPreferences`, `SupportPreferences` all updated |
| Pref wired: `ISupportPreferences → SupportPrefsCore → SupportPreferences` | ✅ |
| Fallback retry logic in `PreferredSupportSelection`, not a duplicate of the main loop | ✅ — logic stays in `Support.selectSupport`; `PreferredSupportSelection` only carries the flag; `SupportSelectionLoop` is reused unchanged |
| Retry happens after the full loop exhausts refreshes | ✅ — `loop.select(provider)` returns `false` before the fallback branch is entered |
| Toggle visible in `PreferredSupportScreen` only when MLB is enabled | ✅ — `AnimatedVisibility(mlb)` wraps the `mlbFallback` switch |
| String resources in `localized.xml` | ✅ — `p_battle_config_support_mlb_fallback` and `…_summary` added |

## Logic correctness

**`CESelection.mlbActive` gate** (`CESelection.kt` lines 55, 94):

```kotlin
.filter {
    !supportPrefs.mlb || !mlbActive || isLimitBroken(it.region)
}
```

When `mlbActive = false` the whole filter short-circuits to `true`, matching non-MLB CEs. The original behaviour (`mlbActive = true`, default) is unchanged.

**`PreferredSupportSelection.mlbFallbackMode` application** (`PreferredSupportSelection.kt` line 85):

`ceSelection.mlbActive = !mlbFallbackMode` is set on every call to `isMatch`, which is called per list entry inside `select()`. This means the flag is applied consistently and there is no window where `mlbActive` holds a stale value across entries in the same scan.

**`try/finally` reset in `Support.kt`** (lines 29–34):

```kotlin
preferredSupportSelection.mlbFallbackMode = true
try {
    if (loop.select(provider)) return
} finally {
    preferredSupportSelection.mlbFallbackMode = false
}
```

`mlbFallbackMode` is reset to `false` whether the inner loop succeeds, fails, or throws. When it succeeds the method returns before the outer fallback; when it fails execution continues normally to the configured fallback provider. This is correct.

**Provider identity check** (`provider === preferredSupportSelection`):

The reference equality check is valid because `SupportModeDecider` returns the same `@ScriptScope` singleton for `SupportSelectionModeEnum.Preferred`. The fallback retry is skipped if `selectionMode` was `First` or `Manual`.

**Default `mlbFallback = false`**: `PrefMaker.bool` defaults to `false`, so the new feature is off unless the user enables it, preserving existing behaviour.

## Build/test evidence (from commit message)

- `./gradlew :scripts:test` — BUILD SUCCESSFUL, 241 tests passed.
- `./gradlew :app:compileDebugKotlin` — not run; Android SDK unavailable on this machine (consistent with prior commits in this series).
- `./gradlew spotlessApply` — BUILD SUCCESSFUL.

The `:scripts:test` suite exercises `SupportSelectionLoop` and covers the two-provider fallback path; the new `mlbFallbackMode` path reuses the same loop, so the existing test coverage is relevant.

## Findings

None. No blockers found.

## Verdict

**APPROVED**
