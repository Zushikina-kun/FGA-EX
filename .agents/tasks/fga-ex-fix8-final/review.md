# Fix 8 review — Per-servant skill guidance in KB for Spam V2

Verdict: **APPROVED** (no blockers).

## Scope reviewed
`git diff 4907b254...HEAD` (single commit c9d08fdc; working tree clean) touching:
- `app/src/main/assets/knowledge/fgo_farming_meta.json`
- `app/src/main/java/io/github/fate_grand_automata/llm/FgoKnowledgeBase.kt`
- `app/src/main/java/io/github/fate_grand_automata/llm/AiTurnPlanner.kt`

## KB completeness (fgo_farming_meta.json)
Re-parsed the shipped asset with `ConvertFrom-Json` (independent spot-check of the
coder's recorded validation). Both sections referenced by the new code exist
(`support_servants`, `dps_servants`) and every entry carries the required fields:
`match_names`, `spam_skills`, `cooldown_max` (keys 1/2/3), `wave_priority`
(labels 1/2/3/final) and `spam_notes`. 12 support entries (Castoria, Skadi,
Koyanskaya, Oberon, Merlin, Waver, Reines, Nero Bride, Da Vinci Rider, Tamamo,
Helena, Himiko & Iyo) and 19 DPS entries (Arjuna Alter, Space Ishtar, Morgan,
CIEL, Melusine, Arash, Raikou, Dantes, Atalante, Achilles, Kintoki Rider,
Super Orion, Artoria Archer + Summer, Artoria Lancer Alter, Drake, Saber Alter,
Vlad III, Nitocris) — zero entries missing any field, so the "complete any
missing servant entries" requirement (Arash, Nitocris were named in the commit)
is met.

Reference-servant spot-checks against the brief:
- Castoria `spam_skills` ["a","b"] (skill-number tokens 1/2 — the two batteries), S3 wave_priority ["1"] opener.
- Koyanskaya ["a","b"], Skadi ["a","b"], Waver ["a","b","c"] — all three charged skills every wave, matching the stated priorities.
- Arjuna Alter ["e","f"] → skills 2 and 3 every wave, skill 1 wave 1 only; Space Ishtar ["d","f"] → skills 1 and 3 every wave.
- Oberon: `spam_skills` [] with all three `wave_priority` values ["final"] — no early-wave spam token, final-wave-only posture enforced in data and in rendering.
- Arash: `spam_skills` [], wave-1-only priorities, notes state wave-1 NP and revive not needed.

Cooldown/wave numbers follow the implementer's brief as recorded in the commit
message ("Cooldowns corrected to the reference data (Castoria S1 cd6; Oberon
S1/S2 cd6 final-wave-only)"). Nothing in the pre-existing KB fields contradicts
them.

## FgoKnowledgeBase.buildSpamV2Context
- Signature is exactly `fun buildSpamV2Context(deployedServantDescriptions: Map<String, String>): String`.
- Matching: lowercases each description and finds the longest `match_names` alias contained in it across `support_servants` then `dps_servants` (FgoKnowledgeBase.kt:322-345 alias scan). `enrichNpDescription` (scripts/prefs/IBattleConfig.kt:98) produces exactly those strings ("Castoria (ArtsNP)", or bare "BusterNP" when no name is configured); unmatched lineups return "" and the planner omits the section — graceful degradation, no crash path. Longest-alias comparison makes "Artoria Archer Summer" win over "Artoria Archer", and accented aliases ("Mélusine") are included.
- Token translation is correct against the real AutoSkill grammar in `scripts/models/Skill.kt`: a/b/c, d/e/f, g/h/i are the field-slot skill tokens and 4/5/6 the NP tokens (CommandCard.kt). `renderSpamSlot` computes `token(n) = 'a' + slotOffset + n - 1` and `npToken` per slot A/B/C, so guidance names slot-correct tokens regardless of where a support or DPS actually sits (double-Castoria in slots A and B renders a/b for one and d/e for the other). FieldSlot only has A/B/C (`FieldSlot.kt`), so the `else` branches in the slot switch are unreachable for real inputs.
- The JSON's stored letter tokens are treated as skill-number encodings (`skillNumberForToken` maps a-c/d-f/g-i → 1-3), which is internally consistent with every committed entry; the emitted prompt tokens are slot-relative as required.
- Oberon path: when all three wave priorities are `["final"]`, the renderer emits "NEVER use a/b/c (or d/e/f, g/h/i for slots B/C) except on the FINAL wave; NP token 4/5/6 is also final-wave-only" — the required final-wave warning with slot-correct tokens; the literal "g or h" phrasing appears whenever Oberon occupies slot C.
- Compactness: spam_notes are deliberately not emitted. Worst realistic three-slot output (header + three one-or-two-part slot lines, e.g. Koyanskaya / Arjuna Alter / Oberon) renders to roughly 300-450 characters ≈ 85-115 tokens by the chars/4 heuristic — under the 150-token budget.

## AiTurnPlanner / wiring
`AiTurnPlanner.planTurn()` computes `knowledgeBase.buildSpamV2Context(npCardTypes)` and prepends the non-blank section at the top of the user prompt ahead of learning context and wave state (AiTurnPlanner.kt:45-57). `npCardTypes` is the existing planner parameter already fed from `Battle.kt` with `servantNpTypes` — the field-slot-keyed map built per turn from `servantTracker.deployed` (Battle.kt:150-158, 175, 293). That is the cleanest existing parameter: no scripts-side interface change, no Battle/ScriptsModule edit needed, and the map is rebuilt each planning turn so order-change lineups stay correct.

## Constraints
- Only `app/` sources and an asset changed; `scripts/` is untouched, so scripts/ stays pure JVM per AGENTS.md / docs/agents/automation-scripts.md. The planner interface change avoided also respects the Hilt/module-boundary guidance.
- The asset is a knowledge JSON, not a per-server template image, so docs/agents/servers-and-assets.md image-fallback rules do not apply.
- Recorded verification in the commit message (spotlessApply, :app:compileDebugKotlin, and the listed :scripts:test classes — 78 tests) was accepted per instructions; suites were not re-run.

## Non-blocking observation
- Arash renders as "use a/b/c on wave 1 only": the compressed scheduled hint includes token `a` (his revive) alongside skills 2/3. The brief says the revive is not needed, and `spam_notes` records that, but the renderer cannot exclude a single scheduled skill. Consequence is at most one harmless extra skill press on the wave-1 turn (a valid AutoSkill command; Arash dies after Stella anyway), so it is guidance noise rather than a correctness, security or data failure. If desired, set Arash `wave_priority.1` to [] so the hint collapses to "use b/c on wave 1 only".
