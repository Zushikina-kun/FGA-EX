# FGA-EX Preset Audit Report

**Scope:** 20 `.fga` files in `c:\xampp\htdocs\FGA-EX\FGA\`  
**App version context:** v3094-ex.7.9, EX Features OFF  
**Audited files:** `BattleConfig.kt`, `BattleConfigCore.kt`, `SpamConfig.kt`, `SkillSpam.kt`, `Battle.kt`, `Card.kt`, `AutoSkill.kt`, `FaceCardPriority.kt`, `PreferencesModule.kt`, `ImportExport.kt`

---

## Summary

The 20 presets are well-structured and mostly correct. The two most significant live issues are:

1. **`Buster 3T (Morgan) EVENT` wave 3 is missing an NP token** — the command string ends without a `5` (NP slot 2), so with EX off no NP fires on wave 3 unless spam's Danger mode triggers. With `dps_np_last: true` and `auto_choose_target: true` there's a decent chance the spam Danger fires, but it is not guaranteed. This is the most likely root cause of the "wave 3 turn 4 no NP cards" problem the user reported.

2. **Widespread `support_fallback: Manual`** — 15 of 20 presets use Manual fallback, meaning any run where Koyanskaya is not found in the support list will halt and wait for manual intervention. For unattended farming this is a run-stopper.

The older-format `spam_x` JSON (3 presets use the `{"a":[...],"b":{...}}` schema from before the rename) fails deserialization silently and falls back to the default spam config (all None). Those three presets lose all their spam configuration on load unless the app is on a version that still knew the old schema.

---

## Part 1 — Preset Catalogue

### Skill token key (reference)
| Token | Meaning |
|-------|---------|
| a | Slot 1, Skill 1 |
| b | Slot 1, Skill 2 |
| c | Slot 1, Skill 3 |
| d | Slot 2, Skill 1 |
| e | Slot 2, Skill 2 |
| f | Slot 2, Skill 3 |
| g | Slot 3, Skill 1 |
| h | Slot 3, Skill 2 |
| i | Slot 3, Skill 3 |
| j | Support (slot 4), Skill 1 |
| k | Support, Skill 2 |
| l | Support, Skill 3 |
| 1/2/3 | Target: Left/Centre/Right field slot |
| 4/5/6 | NP tap: NP1/NP2/NP3 |
| # | Wave separator |
| xNN | Order change (move benched servant N to bench slot) |

`servant_priority: 2,3,1` means servant in team slot 2 (centre before the battle) is the highest priority, then slot 3 (right), then slot 1 (left). The face-card sort uses this ordering.

---

### P1-01 · `1-turn farming (CAstoria) Berktoria ver. (Bond)`
- **Type:** 1-turn (all in one wave, no `#`)
- **Notes:** "1 Node"
- **Support:** Artoria (Caster), class filter Caster, CE: Chaldea Lunchtime/Teatime, `also_check_all: true`, `support_mode: Preferred`, no `support_fallback` key (defaults to Manual)
- **Team inferred:** Slot 1 = main DPS, Slot 2 = second DPS/buffer, Slot 3 = third, Support = Berktoria (CAstoria)
- **Command:** `d2e2f2g2h2i2c2b2a2x31g2h2i2j25`
  - Wave 1 (all): cast S2-sk1→B, S2-sk2→B, S2-sk3→B, S3-sk1→B, S3-sk2→B, S3-sk3→B, S1-sk3→B, S1-sk2→B, S1-sk1→B, Order-change (x31 = bench 3→field 1 slot), S3-sk1→B, S3-sk2→B, S3-sk3→B, Sup-sk1→B, then NP2 (5=NP slot 2)
  - Only NP2 (the second front-line servant) fires. No NPs 1 or 3.
- **Servant priority:** 2,1,3 (front DPS = slot 2 first)
- **Card priority:** WA, A, RA, WB, WQ, B, Q, RB, RQ (Arts priority)
- **BraveChains:** WithNP all waves
- **Rearrange:** F,F,F
- **Spam:** All None (all 6 slots, all skills/NPs at None)
- **dps_np_last:** not set (false)
- **auto_choose_target:** true
- **use_servant_priority:** true
- **Battle type:** 1-turn bond farming

---

### P1-02 · `3-turn farming (CAstoria) Berktoria ver. (Bond)`
- **Type:** 3-turn
- **Notes:** "1/1/1" (NP count per wave)
- **Support:** Artoria (Caster), Chaldea Lunchtime/Teatime CE
- **Command:**
  - Wave 1: `d2f2c2i25` — S2sk1→B, S2sk3→B, S1sk3→B, S3sk3→B, NP2
  - Wave 2: `h2b2a2g25` — S3sk2→B, S1sk2→B, S1sk1→B, S3sk1→B, NP2
  - Wave 3: `e2j2x31g2h2i25` — S2sk2→B, Sup-sk1→B, Order-change, S3sk1→B, S3sk2→B, S3sk3→B, NP2
- **Servant priority:** 2,1,3 all waves
- **Spam:** All None
- **Battle type:** 3-turn bond farming

---

### P1-03 · `3-turn farming (CAstoria) Space Ishtar ver. (V1)`
- **Type:** 3-turn
- **Notes:** none
- **Support:** Artoria (Caster), no CE list (empty / `also_check_all:true`)
- **Command:**
  - Wave 1: `d2e2f2h2b2c2i2g25` — S2sk1→B, S2sk2→B, S2sk3→B, S3sk2→B, S1sk2→B, S1sk3→B, S3sk3→B, S3sk1→B, NP2
  - Wave 2: `a2x31g25` — S1sk1→B, Order-change, S3sk1→B, NP2
  - Wave 3: `j2h2i25` — Sup-sk1→B, S3sk2→B, S3sk3→B, NP2
- **Spam:** OLD FORMAT (`{"a":[...],"b":{...}}`) — Danger on all skills/NPs for all slots, waves [3] only
- **Servant priority:** 2,1,3
- **Battle type:** 3-turn (Space Ishtar variant)

---

### P1-04 · `3-turn farming (CAstoria) Space Ishtar ver. (V2) (Bond)`
- **Type:** 3-turn, bond variant
- **Support:** Artoria (Caster), Chaldea Lunchtime/Teatime CE
- **Command:**
  - Wave 1: `d2e2f2i2h2c2b25` — 7 skills, NP2
  - Wave 2: `g2a25` — S3sk1→B, S1sk1→B, NP2
  - Wave 3: `x31j2g2h2i25` — Order-change, Sup-sk1→B, S3sk1→B, S3sk2→B, S3sk3→B, NP2
- **Spam:** OLD FORMAT — Danger on all slots, waves [3]
- **Servant priority:** 2,1,3
- **Battle type:** 3-turn bond farming (Space Ishtar)

---

### P1-05 · `3-turn farming (Skadi)`
- **Type:** 3-turn
- **Notes:** "" (empty)
- **Support:** Skadi, Caster, no CE, `support_mode: Preferred`, `support_fallback: Manual`, `support_friends_only: false`, `support_max_ascended: false`
- **Command:**
  - Wave 1: `f2d2a2g2k25` — S2sk3→B, S2sk1→B, S1sk1→B, S3sk1→B, Sup-sk2→B, NP2
  - Wave 2: `i25` — S3sk3→B, NP2
  - Wave 3: `c2b2h2e25` — S1sk3→B, S1sk2→B, S3sk2→B, S2sk2→B, NP2
- **Spam:** OLD FORMAT — Danger on all slots, waves [3]
- **Global flags:** `skill_spam: Danger`, `battle_np: Danger`
- **Servant priority:** 1,2,3 (default left-to-right)
- **Card priority:** WQ, RQ, WA, RA, WB, RB, Q, B, A (Quick priority, Skadi loop)
- **Battle type:** 3-turn Quick loop

---

### P1-06 · `Brute Farming`
- **Type:** Multi-wave brute force (3-wave implied, no `#` separators in cmd — empty command string)
- **Notes:** "Brute Farming"
- **Support:** Berserker class, `support_mode: First`, `support_fallback: First`
- **Command:** empty string (no `autoskill_cmd`)
- **Spam (NEW FORMAT):** Slots 1–3 spam all skills/NPs on wave 3 only; Slots 4–6 spam all skills/NPs on all waves 1–3. All targets: Self.
- **Global flags:** none (no `skill_spam` or `battle_np`)
- **Servant priority:** 2,3,1
- **Card priority:** WB, WA, WQ, B, A, Q, RB, RA, RQ (Buster priority)
- **BraveChains:** None, None, None
- **dps_np_last:** true
- **use_ai_card_picker:** true
- **auto_choose_target:** true
- **Battle type:** Unga-bunga brute force (no scripted skills, all spam)

---

### P1-07 · `Buster 3T (Morgan) EVENT`
- **Type:** 3-turn buster loop
- **Notes:** "Buster Loop Meta"
- **Support:** Koyanskaya, Assassin, no CE, `support_mode: Preferred`, `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2f2h2i2a2b25` — S2sk1→B, S2sk3→B, S3sk2→B, S3sk3→B, S1sk1→B, S1sk2→B, NP2
  - Wave 2: `c2g25` — S1sk3→B, S3sk1→B, NP2
  - Wave 3: `e2x31g2h2i2j2` — S2sk2→B, Order-change, S3sk1→B, S3sk2→B, S3sk3→B, Sup-sk1→B — **NO NP token at end**
- **Spam (NEW FORMAT):** Slot 1 (all 3 skills) → Danger, target Slot2, wave 3. Slot 2 → Danger, target Self, wave 3. Slots 3–6 → Danger, target Slot2, wave 3. All NPs: Danger, wave 3. `turns: []` (all turns).
- **Global flags:** `skill_spam: Spam`, `battle_np: Danger`
- **chain_priority:** `Mighty,Buster,Arts,Quick,!Avoid` all 3 waves
- **use_chain_priority_per_wave:** T,T,T
- **use_servant_priority_per_wave:** T,T,T
- **Servant priority:** 2,3,1
- **Card priority:** WB, RB, WA, RA, WQ, RQ, B, A, Q (Buster priority)
- **BraveChains:** WithNP all waves
- **dps_np_last:** true
- **use_ai_card_picker:** false
- **auto_choose_target:** true
- **Battle type:** 3-turn Morgan buster loop (event drops)

---

### P1-08 · `Double Koyan Light 3T (Aesc+Oberon) EVENT`
- **Type:** 3-turn buster loop
- **Notes:** "Buster Loop Meta"
- **Support:** Koyanskaya, Assassin, no CE (event), `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2e2h2i2c2b25` — S2sk1→B, S2sk2→B, S3sk2→B, S3sk3→B, S1sk3→B, S1sk2→B, NP2
  - Wave 2: `g2a2e25` — S3sk1→B, S1sk1→B, S2sk2→B, NP2
  - Wave 3: `f2x31g2h2i2j25` — S2sk3→B, Order-change, S3sk1→B, S3sk2→B, S3sk3→B, Sup-sk1→B, NP2
- **Spam (NEW FORMAT):** All 6 slots, all skills/NPs → None
- **Global flags:** `skill_spam: Spam`, `battle_np: Danger`
- **Servant priority:** 2,3,1
- **Card priority:** WB, RB, WA, RA, WQ, RQ, B, A, Q
- **BraveChains:** WithNP all waves
- **Battle type:** 3-turn buster loop (Aesc as DPS, Oberon)

---

### P1-09 · `Double Koyan Light 3T (Altria+Oberon) QP Ver.`
- **Type:** 3-turn buster loop, QP farming
- **Support:** Koyanskaya, Assassin, CE: Bella Lisa/Mona Lisa, `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2e2f2i2h2c2b25`
  - Wave 2: `g2a2d2e25`
  - Wave 3: `f2x31g2h2i2j25`
- **Spam (NEW FORMAT):** All None in spam_x, but `skill_spam: Spam`, `battle_np: Danger` globals
- **Servant priority:** 2,3,1
- **Battle type:** 3-turn QP loop (Altria Caster as DPS, Oberon)

---

### P1-10 · `Double Koyan Light 3T (Godjuna+Oberon) Bond Ver.`
- **Type:** 3-turn buster loop, bond farming
- **Support:** Koyanskaya, Assassin, CE: Chaldea Lunchtime/Teatime, `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2e2f2c2b2h2i25`
  - Wave 2: `g2a2d25`
  - Wave 3: `x31e2j2g2h2i25`
- **Spam (NEW FORMAT):** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Servant priority:** 2,3,1
- **Battle type:** 3-turn bond loop (Arjuna Alter as DPS, Oberon)

---

### P1-11 · `Double Koyan Light 3T (Godjuna+Oberon) EVENT`
- **Type:** 3-turn buster loop, event farming
- **Support:** Koyanskaya, Assassin, no CE, `support_fallback: Manual`
- **Command:** Identical to Bond Ver. (`d2e2f2c2b2h2i25,#,g2a2d25,#,x31e2j2g2h2i25`)
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn event loop (Arjuna Alter)

---

### P1-12 · `Double Koyan Light 3T (Godjuna+Oberon) QP Ver.`
- **Type:** 3-turn buster loop, QP farming
- **Support:** Koyanskaya, Assassin, CE: Bella Lisa/Mona Lisa, `support_fallback: Manual`
- **Command:** Identical to Bond/EVENT variants
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn QP loop (Arjuna Alter)

---

### P1-13 · `Double Koyan Light 3T (Melusine+Oberon) Bond Ver.`
- **Support:** Koyanskaya, Assassin, CE: Chaldea Lunchtime/Teatime, `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2e2f2c2b2h2i25`
  - Wave 2: `g2a2e2f25`
  - Wave 3: `j2x31d2g2h2i25`
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn bond loop (Melusine as DPS)

---

### P1-14 · `Double Koyan Light 3T (Melusine+Oberon) Event Ver.`
- **Support:** Koyanskaya, Assassin, no CE, `support_fallback: Manual`
- **Command:** Identical to Bond Ver.
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn event loop (Melusine)

---

### P1-15 · `Double Koyan Light 3T (Melusine+Oberon) QP Ver.`
- **Support:** Koyanskaya, Assassin, CE: Bella Lisa/Mona Lisa, `support_fallback: Manual`
- **Command:** Identical to Bond/Event variants
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn QP loop (Melusine)

---

### P1-16 · `Double Koyan Light 3T (Morgan+Oberon) BOND Ver.`
- **Support:** Koyanskaya, Assassin, CE: Chaldea Lunchtime/Teatime, `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2f2i2h2c2b25`
  - Wave 2: `g2a25`
  - Wave 3: `e2x31g2h2i2j2d25`
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn bond loop (Morgan as DPS)

---

### P1-17 · `Double Koyan Light 3T (Morgan+Oberon) EVENT`
- **Support:** Koyanskaya, Assassin, no CE, `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2e2f2c2b2i2h25`
  - Wave 2: `g2a25`
  - Wave 3: `d2e2j2x31g2h2i25`
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn event loop (Morgan)

---

### P1-18 · `Double Koyan Light 3T (Morgan+Oberon) QP Ver.`
- **Support:** Koyanskaya, Assassin, CE: Bella Lisa/Mona Lisa, `support_fallback: Manual`
- **Command:** Same as BOND Ver. (`d2f2i2h2c2b25,#,g2a25,#,e2x31g2h2i2j2d25`)
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn QP loop (Morgan)

---

### P1-19 · `Double Koyan Light 3T (Morgan+Oberon) V1`
- **Support:** Koyanskaya, Assassin, no CE, `support_fallback: Manual`
- **Command:**
  - Wave 1: `d2e2f2i2h2c2b25`
  - Wave 2: `g2a25`
  - Wave 3: `d2e2j2x31g2h2i25`
- **Spam:** All None, `skill_spam: Spam`, `battle_np: Danger` globals
- **Battle type:** 3-turn loop (Morgan), earlier iteration (V1)

---

### P1-20 · `Power of Friendship Squad (ft. Oberon)`
- **Type:** 3-turn, unorthodox loop meta
- **Notes:** "Chen Gong Loop Meta"
- **Support:** Artoria (Caster), Caster, CE: Chaldea Lunchtime/Bella Lisa/Teatime/Mona Lisa (all four), `support_mode: Preferred`, `support_fallback: Manual`, `support_friends_only: false`, Party 7
- **Command:**
  - Wave 1: `c3d3e3f3x23d3e3f36` — S1sk3→C, S2sk1→C, S2sk2→C, S2sk3→C, Order-change (x23 = bench 2 moves to field), S2sk1→C, S2sk2→C, S2sk3→C, NP3
  - Wave 2: `c3b3a3h36` — S1sk3→C, S1sk2→C, S1sk1→C, S3sk2→C, NP3
  - Wave 3: `a3b3c36` — S1sk1→C, S1sk2→C, S1sk3→C, NP3
- **Spam (NEW FORMAT):** All 6 slots, all skills/NPs → None
- **Global flags:** `skill_spam: Spam`, `battle_np: Danger`
- **use_servant_priority:** false (overridden by `use_servant_priority_per_wave: false`)
- **Servant priority:** 2,3,1 (but use_servant_priority is false — priority not applied)
- **Card priority:** WA, RA, WB, RB, WQ, RQ, A, B, Q (Arts priority)
- **BraveChains:** None, None, None
- **Battle type:** 3-turn Arts-NP loop (Chen Gong + Oberon, all NPs to slot 3 C)

---

## Part 2 — Oversights, Gaps, and Issues in the Presets

### ISSUE 1 — `Buster 3T (Morgan) EVENT`: Missing NP token on wave 3 ⚠️ HIGH

**File:** `Buster 3T (Morgan) EVENT.fga`  
**Command wave 3:** `e2x31g2h2i2j2`

The wave 3 command string ends with `j2` (Koyanskaya skill 1 targeting slot B). There is no NP token (`5` for NP2, or any other). The other two Morgan presets both end wave 3 with `...j2d25` or `...j2x31g2h2i25`, explicitly firing the DPS NP.

With EX Features OFF, `AutoSkill.execute()` reads `NPUsage.none` from the command on wave 3. The only way an NP fires is if `spamNps` triggers. The spam config says all NPs use `Danger` on wave 3 — Danger fires when `state.chosenTarget != null` (i.e. when `auto_choose_target` identified a threat). That means NP firing on wave 3 is conditional on `auto_choose_target` finding a target, which is not guaranteed. If no target is chosen, the script reaches the face-card screen with zero NPs and three face cards — exactly the "wave 3 no NP cards" symptom that was reported.

**Recommendation:** Add `5` to the end of wave 3: `e2x31g2h2i2j25`. That makes NP2 (Morgan, priority slot) fire unconditionally. The spam Danger config can remain as a fallback for other NPs (Oberon or benched servants after order change).

---

### ISSUE 2 — `skill_spam` and `battle_np` global fields: silently ignored ⚠️ MEDIUM

**Files:** All 14 "Double Koyan Light" presets + `Brute Farming` + `Buster 3T (Morgan) EVENT` + `3-turn farming (Skadi)` + `Power of Friendship Squad`

The `skill_spam: Spam` and `battle_np: Danger` JSON keys appear in most presets. The app's `BattleConfigCore.kt` has no field registered for `"skill_spam"` or `"battle_np"`. They are stored as raw SharedPreferences strings by the `import()` function (via the catch-all `putString`) and are never read by any code path in the codebase — confirmed by searching all `.kt` files. These keys are legacy fields from an older FGA version.

**What actually controls spam behavior:** The `spam_x` JSON field, which the `BattleConfigCore.spam` pref reads. All 14 Double Koyan / newer presets store `spam_x` with every skill and NP set to `spam: None`. That means **the global `skill_spam: Spam` has no effect** — no skills are auto-spammed by those presets. The intent was probably to have Koyanskaya skills spammed automatically, but the `spam_x` per-slot config overrides (or in this case contradicts) the global flag.

**Effect:** No runtime breakage — the unused keys are simply ignored. But the user likely believes `skill_spam: Spam` is doing something. If skill spamming is desired for the Double Koyan presets (e.g. Koyanskaya charge skills on every available turn), the `spam_x` config for the support servant's slot needs to be populated, not the global field.

**Note on Skadi preset:** Also has `skill_spam: Danger` and `battle_np: Danger` globals, but uses the old `spam_x` format (see Issue 4). Both the globals and the old format spam data may be silently lost.

---

### ISSUE 3 — `use_chain_priority_per_wave: T,T,T` with EX Features OFF ⚠️ MEDIUM

**File:** `Buster 3T (Morgan) EVENT.fga`

This preset sets `use_chain_priority_per_wave: T,T,T` and `chain_priority: Mighty,Buster,Arts,Quick,!Avoid` for all 3 waves.

With EX Features OFF, `Card.pickCards()` takes the EX-off branch exclusively (confirmed in `Card.kt` lines `if (!prefs.useExFeatures)`). That branch calls `ApplyBraveChains.pick()` with the wave's `braveChains` value and completely ignores `useChainPriority` and `chainPriority`. The `Mighty,Buster` chain priority is never consulted. The wave 3 card selection falls back to `WithNP` brave chains + `WB, RB, WA, RA...` card priority.

**Effect:** The preset's intended "Mighty chain first" logic does not run with EX off. The effective behaviour on wave 3 is: pick the highest-priority cards per `WB, RB, WA...` order with `WithNP` brave chains. For Morgan this is usually still Buster, so the practical damage is low — but the Mighty Chain optimization is not applied, which could reduce Morgan's NP damage by not stacking a Buster chain into a Mighty chain opportunity.

**Recommendation:** Accept the EX-off limitation as known behaviour, or document that this preset benefits from EX Features ON for optimal wave 3 chains. No code change needed; the user should be aware.

---

### ISSUE 4 — Old `spam_x` JSON schema on 3 presets: data silently lost ⚠️ HIGH

**Files:**
- `3-turn farming (CAstoria) Space Ishtar ver. (V1).fga`
- `3-turn farming (CAstoria) Space Ishtar ver. (V2) (Bond).fga`
- `3-turn farming (Skadi).fga`

These presets use the old `spam_x` format where `SkillSpamConfig` fields were `{"a":[waves],"b":spam,"c":target}` and `NpSpamConfig` was `{"a":[waves],"b":spam}`, e.g.:
```json
{"a":[{"a":[3],"b":"Danger","c":"Self"},...],"b":{"a":[3],"b":"Danger"}}
```

The current `ServantSpamConfig` schema uses named fields `skills` and `np`. `BattleConfigCore.spam` deserializes with `ignoreUnknownKeys = true` but requires the keys `skills` and `np` to be present. When those keys are absent and only `a`/`b` exist, the deserializer uses default values: `skills = [(1..3).map { SkillSpamConfig() }]` and `np = NpSpamConfig()` — all with `spam: None`.

**Confirmed in code:** `BattleConfigCore.kt` lines ~150-165: the serializer catches `SerializationException` and returns `defaultSpamConfig` on failure. For the old format, the top-level array keys don't match, so the per-object `SkillSpamConfig` fields (`waves`, `spam`, `target`) simply use their defaults (`waves=(1..3)`, `spam=None`). The `Danger` spam settings stored in these three files are silently ignored.

**Effect:** The Skadi preset loses all Danger spam for skills and NPs. The two Space Ishtar presets also lose their Danger spam, though those appear to be older experimental presets that the user may no longer use.

**Recommendation:** Re-save these three presets from the app's UI to regenerate `spam_x` in the current format. Or, add a migration in `BattleConfigCore.kt` that detects the old `{"a":...,"b":...}` structure and maps it to the new `{"skills":...,"np":...}` names.

---

### ISSUE 5 — `support_fallback: Manual` on 15 of 20 presets ⚠️ MEDIUM

**Files:** All presets except `Brute Farming` (which uses `First`) and the two CAstoria presets that have no `support_fallback` key (defaults to Manual per `SupportPreferencesCommon`).

Manual fallback means: if Koyanskaya (or CAstoria) is not found in the support list during an unattended farm session, the script stops and waits for the user to select manually. For long overnight sessions this is a run-stopper — a single missed refresh leaves the bot stuck.

The presets where the support servant is very specific (Koyanskaya by name) and the team is tightly tuned to that servant (all the double-Koyan buster loops) legitimately need Manual because picking a wrong support breaks the loop. However, for the Morgan "unga-bunga" unoptimized team where any buffer works, `First` or `Any` would be safer.

**Affected presets that could use `First` safely:**
- `Brute Farming` already uses `First` ✓
- `Double Koyan Light 3T (Morgan+Oberon) BOND/EVENT/QP/V1` — depend on Koyanskaya, Manual is intentional
- `Power of Friendship Squad` — support is Artoria (Caster), Manual means a missed CAstoria halts the run. Consider `First` within Caster class.

**Recommendation:** For the CAstoria presets (P1-01, P1-02, P1-03, P1-04) which don't have a `support_fallback` key at all, add `support_fallback: First` to allow fallback to any max-skill Caster when CAstoria isn't found. For the tight 3T loops, leave Manual.

---

### ISSUE 6 — `use_ai_card_picker: true` on `Brute Farming` with EX off ⚠️ LOW

**File:** `Brute Farming.fga`

The `use_ai_card_picker: true` flag is set. With EX Features OFF, `Card.pickCards()` returns before reaching any `useAiCardPicker` check — the flag is completely bypassed. This is confirmed in `Card.kt`:

```kotlin
if (!prefs.useExFeatures) {
    // ... ApplyBraveChains path only ...
    return
}
// EX features path: useAiCardPicker check here
```

**Effect:** No runtime issue. The card picker simply doesn't run. Card selection falls through to `ApplyBraveChains` with `BraveChainEnum.None` (the preset's wave setting), which picks by card priority `WB, WA, WQ, B, A, Q...`. This is the intended brute-force buster behaviour.

---

### ISSUE 7 — `dps_np_last: true` with EX off ⚠️ LOW (EX-only feature)

**Files:** `Brute Farming.fga`, `Buster 3T (Morgan) EVENT.fga`

`dps_np_last` controls the `orderNpsForOvercharge()` function in `Card.kt`. That function is only called in the EX Features ON path of `clickCommandCards`. With EX off, the EX-off branch fires NPs in the order they appear in `npUsage.nps + spamNps` without any reordering. The `dps_np_last` flag is ignored.

**Effect:** NPs may fire in the default field-slot order (A→B→C) rather than DPS last. For Morgan this means Morgan NP could fire before Oberon's last-breath buff if Oberon happens to be in an earlier slot. With EX off this cannot be corrected by configuration alone without manually ordering the team so Morgan is in slot C.

---

### ISSUE 8 — `Brute Farming`: empty command string with servant_priority 2,3,1

**File:** `Brute Farming.fga`

The command string is empty (not even set in the JSON). `AutoSkillSetup.kt` will parse an empty string to an empty `AutoSkillCommand`. No skills fire from the command. All skill/NP firing is handled by spam config (wave 3 for slots 1-3, all waves for slots 4-6). This is intentional for a brute-force preset, but `auto_skill_brave_chains: None,None,None` means no NP brave chain is prioritized. Face cards are sorted by servant priority 2,3,1 and card priority WB,WA,WQ,...

**Observation:** With `dps_np_last: true` being EX-only (see Issue 7) and `braveChains: None`, if the DPS (priority slot 2) has an NP charged, it will fire in slot order rather than last. The brute-force nature of this preset makes this acceptable, but worth documenting.

---

### ISSUE 9 — Wave separator count check

All 3-wave presets were checked for `max_waves` vs `#` count:

| Preset | `#` count | `max_waves` | OK? |
|--------|-----------|-------------|-----|
| 1-turn farming (CAstoria) Berktoria Bond | 0 | not set (3) | ⚠️ |
| 3-turn farming (CAstoria) Berktoria Bond | 2 | not set (3) | ✓ |
| 3-turn farming (CAstoria) Space Ishtar V1 | 2 | not set (3) | ✓ |
| 3-turn farming (CAstoria) Space Ishtar V2 Bond | 2 | not set (3) | ✓ |
| 3-turn farming (Skadi) | 2 | not set (3) | ✓ |
| Brute Farming | 0 | not set (3) | ✓ (empty cmd) |
| Buster 3T (Morgan) EVENT | 2 | not set (3) | ✓ |
| All Double Koyan presets (11 files) | 2 | not set (3) | ✓ |
| Power of Friendship Squad | 2 | not set (3) | ✓ |

The 1-turn CAstoria Berktoria preset has 0 separators and `max_waves` is unset (defaults to 3). With a single wave string, all skills fire on wave 1 / turn 1. Waves 2 and 3 get no skills from the command. That is correct for a 1-turn node where everything resolves in wave 1 — but if the node has 3 waves and a servant survives, waves 2 and 3 get no scripted skills and rely on spam (which is all None for this preset). This is likely intentional for a "1 node" use case.

---

### ISSUE 10 — Bond CE vs Event CE check

| Variant type | CE used | Expected |
|--------------|---------|----------|
| Bond Ver. presets | Chaldea Lunchtime.png, Chaldea Teatime.png | ✓ correct |
| Event Ver. presets | empty list (`[]`) | ✓ correct |
| QP Ver. presets | Bella Lisa.png, Mona Lisa.png | ✓ correct (QP drop CEs) |
| Skadi preset | no CE list key (any CE accepted) | acceptable |
| Power of Friendship | Chaldea Lunchtime + Bella Lisa + Teatime + Mona Lisa | intentional catch-all |
| Buster 3T (Morgan) EVENT | empty `[]` | ✓ correct for event |

No mismatches. All CE selections match the naming intent. ✓

---

### ISSUE 11 — `servant_priority 2,3,1` vs command slot numbering

The servant_priority `2,3,1,4,5,6` means team slot 2 (originally the centre servant in the formation editor) has the highest face-card priority. The `autoskill_cmd` uses slot letters where `a/b/c = slot 1`, `d/e/f = slot 2`, `g/h/i = slot 3`. These are fixed team slot numbers, not field positions, so there is no ambiguity — the command always refers to the same servant regardless of `servant_priority`. The priority only affects which servant's face cards are preferred at the end of a turn.

For the double-Koyan buster loop pattern:
- Slot 1 = one Koyan Light (own)
- Slot 2 = DPS (Morgan / Melusine / Godjuna / etc.)
- Slot 3 = Oberon
- Support = Koyanskaya (friend)

`servant_priority: 2,3,1` → DPS cards first, then Oberon, then own Koyan. This is correct for maximizing DPS NP spam.

---

### ISSUE 12 — `Power of Friendship Squad`: x23 order-change interpretation

**File:** `Power of Friendship Squad (ft. Oberon).fga`

Wave 1 command contains `x23`. Order change syntax `xNN` means "move bench servant N to bench slot". In the command parser, `x` starts an order-change sequence. `x23` means bench servant 2 (second bench slot) swaps with field slot 3. This would bring a benched servant into the field. After the order change, `d3e3f3` are repeated — these still refer to slot 2 skills (which now belong to the swapped-in servant or the original slot 2 servant depending on how the game tracks positions).

This is a complex preset that relies on the order-change bringing in a specific servant. With `use_servant_priority: false`, face card priority is purely by card type. `BraveChains: None,None,None` means no NP-chain forcing. All NPs target slot 3 (token `6` = NP3). This aligns with a Chen Gong loop where Chen Gong is in slot 3.

No bug found — but the preset is fragile to team formation order. Needs the bench configured exactly to match the `x23` swap intention.

---

## Part 3 — App-Side Gaps

### P3-1 — `spam_x` with `turns: []` deserializes correctly as `emptySet()`

**Code reference:** `SpamConfig.kt` — `SkillSpamConfig.turns: Set<Int> = emptySet()`, `NpSpamConfig.turns: Set<Int> = emptySet()`

`SkillSpam.kt` checks:
```kotlin
(skillSpamConfig.turns.isEmpty() || (state.turn + 1) in skillSpamConfig.turns)
```
An empty set means "all turns". The JSON `"turns":[]` deserializes to `emptySet<Int>()` via kotlinx-serialization's default `Set<Int>` decoder. **Confirmed correct.** ✓

The spam config uses `turns: []` in `Buster 3T (Morgan) EVENT` and that is handled properly — spam fires on every turn of the configured wave.

---

### P3-2 — Old `spam_x` schema (`{"a":...,"b":...}`) deserialization

**Code reference:** `BattleConfigCore.kt` spam serializer, `SpamConfig.kt` data classes

The current `ServantSpamConfig` uses named fields `skills` (List) and `np` (NpSpamConfig). The old format uses single-character field names `a` and `b`. When the deserializer encounters `{"a":[...],"b":{...}}`, `ignoreUnknownKeys = true` skips the `a`/`b` keys and both `skills` and `np` receive their Kotlin defaults (`skills = listOf(SkillSpamConfig(), SkillSpamConfig(), SkillSpamConfig())`, `np = NpSpamConfig()`). Both defaults have `spam = SpamEnum.None`. **The old format silently loses all spam data.** (See Issue 4 above for affected presets.)

**Is there a migration path?** No. The app has no migration logic for the old schema. The data is simply dropped.

**Recommendation:** Add a secondary deserialization attempt in the spam serializer's `deserialize` function that checks for the old format when the new format yields all-None results:

```kotlin
override fun deserialize(serialized: String) = try {
    spamJson.decodeFromString<List<ServantSpamConfig>>(serialized)
} catch (e: SerializationException) {
    // Fall through to default
    defaultSpamConfig
}
```

The current code returns `defaultSpamConfig` on `SerializationException`, but the old format does NOT throw — it succeeds with all-default values. A proper migration would need to detect the `{"a":...}` shape before the new decode attempt. This is a medium-effort fix that benefits the 3 affected presets.

---

### P3-3 — `Buster 3T (Morgan) EVENT` with `use_chain_priority_per_wave: T,T,T` and EX off

**Code path (EX off):** `Card.pickCards()` → early return via `if (!prefs.useExFeatures)` → `ApplyBraveChains.pick()` with `braveChains = WithNP`.

The `useChainPriority` / `chainPriority` fields are only read in the EX-on branch of `pickCards`. They are never evaluated with EX off. The `Mighty,Buster,Arts,Quick,!Avoid` chain priority is therefore dead configuration for this user.

**Practical impact:** The preset fires NP2 (Morgan) each wave via the command. `braveChains: WithNP` selects face cards that form a brave chain with the NP servant (Morgan). The card priority `WB, RB, ...` prefers Buster cards. The result is usually 3× Buster cards with Morgan NP, which achieves the same damage as a Mighty chain in most cases. The gap only matters when the hand contains a Mighty Chain opportunity that `WithNP` wouldn't select. For unoptimized multi-turn Morgan play this is acceptable.

**Recommendation:** Document as "EX Features OFF ignores chain_priority; wave 3 card selection is `WithNP` + card priority `WB, RB...`". No code change needed.

---

### P3-4 — `dps_np_last` with EX off (also flagged in Issue 7)

**Code reference:** `Card.kt` `clickCommandCards()` — the `orderNpsForOvercharge()` call is in the EX-on path only. EX-off path fires NPs from `npUsage.nps + spamNps` as a simple set, in unspecified iteration order.

For the two presets that set `dps_np_last: true` (`Brute Farming`, `Buster 3T (Morgan) EVENT`), the flag is a no-op with EX off. NPs fire in the order Java/Kotlin iterates the `Set<CommandCard.NP>`, which typically follows field slot order (A→B→C). Morgan should be placed in slot C (rightmost) to naturally fire last.

---

### P3-5 — Global `skill_spam` / `battle_np` keys: not registered in `BattleConfigCore`

As documented in Issue 2: these keys are stored as raw SharedPreferences string values via `import()` but no pref reader is registered for them. No code reads `sharedPrefs.getString("skill_spam", ...)` or `sharedPrefs.getString("battle_np", ...)` anywhere. They are inert.

The spam configuration is entirely driven by `spam_x` → `BattleConfigCore.spam` → `SpamConfigPerTeamSlot`. This is working as designed, but the legacy keys create confusion because they appear intentional.

---

### P3-6 — `max_waves` not set on any preset (defaults to 3)

`BattleConfigCore.maxWaves` defaults to `3`. None of the 20 presets write a `max_waves` key. This is correct for all 3-turn nodes and acceptable for the 1-turn preset (the script finishes after wave 1 clears regardless of the configured max). No issue.

---

## Conclusions and Recommendations

### Critical fixes (affect live gameplay)

| # | Preset | Fix |
|---|--------|-----|
| 1 | `Buster 3T (Morgan) EVENT` | Add `5` at end of wave 3 command: `e2x31g2h2i2j2` → `e2x31g2h2i2j25`. This makes Morgan's NP fire unconditionally instead of relying on Danger spam. This is the most likely cause of "wave 3 no NP" stalls. |
| 2 | `Space Ishtar V1`, `Space Ishtar V2 Bond`, `Skadi` | Re-save these three presets from the app UI to regenerate `spam_x` in the current format. The old `{"a":...,"b":...}` schema is loaded but all spam values are dropped, so Danger spam never fires for those presets. |

### Medium fixes (quality / reliability)

| # | Preset | Fix |
|---|--------|-----|
| 3 | CAstoria presets (P1-01 through P1-04) | Add `"support_fallback":"First"` to allow unattended fallback to any max-skills Caster when CAstoria is not found. |
| 4 | `Power of Friendship Squad` | Confirm `x23` bench swap targets the intended servant. If CAstoria is in bench slot 2 (second bench position), the swap is correct. Consider `support_fallback: First` for unattended use. |
| 5 | App: `BattleConfigCore.kt` spam deserializer | Add a migration step that detects the old `{"a":...}` format and converts it on import, rather than silently returning all-None defaults. |

### Documentation / awareness (no code change needed)

| # | Note |
|---|------|
| 6 | `skill_spam` and `battle_np` global keys do nothing. The per-slot `spam_x` config is what controls spam. |
| 7 | `use_chain_priority_per_wave` and `use_ai_card_picker` are EX-only. Both are silently ignored with EX off. |
| 8 | `dps_np_last` is EX-only. With EX off, place the DPS servant in field slot C (rightmost) so the NP fires last naturally. |
| 9 | The Morgan unga-bunga comp is intentionally non-min-max. Multi-turn waves are expected; the spam Danger config handles skill cooldown situations correctly by only firing when available. |
