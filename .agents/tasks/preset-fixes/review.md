# Review — v3094-ex.8.0 (`bc13c04e`)

## Verification evidence (from commit body)

| Check | Result |
|---|---|
| `:scripts:compileKotlin` | PASS |
| `:app:compileDebugKotlin` | PASS |
| `:scripts:test` | PASS — 365 tests, 34 failures (all pre-existing) |
| `spotlessApply` | PASS |
| Commit message | Matches required text exactly |
| Tag `v3094-ex.8.0` | Present and pushed (confirmed in `git tag` listing) |

---

## Requirement 1 — Morgan EVENT `autoskill_cmd` wave 3 ends with `j25`

`FGA/Buster 3T (Morgan) EVENT.fga` (new file in this commit):

```
autoskill_cmd: d2f2h2i2a2b25,#,c2g25,#,e2x31g2h2i2j25
```

Wave 3 segment (after second `#`): `e2x31g2h2i2j25` — ends with `j25`. ✓  
`support_fallback` is `"Manual"` — unchanged as required. ✓

---

## Requirement 2 — Spam deserializer two-pass migration

`BattleConfigCore.kt` lines 166–200 (new code):

- Primary decode into `List<ServantSpamConfig>` on success, `defaultSpamConfig` on `SerializationException`. Unchanged behavior for valid current-format data.
- Guard condition: `allNone && "\"a\":[" in serialized` — both conditions must hold before the secondary path runs.
  - `allNone` is true when every `spam` field on every servant/skill/NP decoded to `SpamEnum.None`.
  - `"a":[` substring matches the old single-character field names present in old-format presets (confirmed by grep: e.g. `3-turn farming (CAstoria) Space Ishtar ver. (V2) (Bond).fga` contains `"a":[{\"a\":[3],\"b\":\"Danger\"`).
  - Current-format presets use `"waves":[`, `"spam":`, `"target":` — none contain `"a":[` as a JSON key/array pair. No false-positive risk on the files in this repo.
- `OldServantSpamConfig(@SerialName("a") skills, @SerialName("b") np)` / `OldSkillSpamConfig(@SerialName("a") waves, @SerialName("b") spam, @SerialName("c") target)` / `OldNpSpamConfig(@SerialName("a") waves, @SerialName("b") spam)` — field mapping matches the old on-disk format exactly.
- Mapping into current types: `turns = emptySet()` (default) is correct — old format had no `turns` field.
- `spamJson` has `ignoreUnknownKeys = true`, so extra keys in either direction are tolerated.
- Files that already decode with at least one non-`None` spam value: `allNone` is false, secondary path is skipped — existing behavior preserved. ✓
- Secondary decode failure falls through to return `primary` (all-None config), not `defaultSpamConfig` — conservative and correct.

---

## Requirement 3 — `support_fallback` values

| File | `support_fallback` | Required |
|---|---|---|
| `1-turn farming (CAstoria) Berktoria ver. (Bond) .fga` | `"First"` | `"First"` ✓ |
| `3-turn farming (CAstoria) Berktoria ver. (Bond).fga` | `"First"` | `"First"` ✓ |
| `Power of Friendship Squad (ft. Oberon).fga` | `"First"` | `"First"` ✓ |
| `Buster 3T (Morgan) EVENT.fga` | `"Manual"` | `"Manual"` ✓ |

---

## Requirement 4 — `CHANGELOG-EX.md`

`## v3094-ex.8.0` section present at top of file, covering all three changes (Morgan NP fix, old spam schema migration, support fallback for three presets). ✓

---

## Findings

None.

## Verdict

**APPROVED**
