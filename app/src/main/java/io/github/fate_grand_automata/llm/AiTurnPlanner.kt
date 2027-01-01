package io.github.fate_grand_automata.llm

import io.github.fate_grand_automata.scripts.IAiTurnPlanner
import io.github.fate_grand_automata.scripts.enums.EnemyClass
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.FieldSlot
import timber.log.Timber

class AiTurnPlanner(
    private val llmClient: LlmClient,
    private val knowledgeBase: FgoKnowledgeBase,
    private val learningContext: String? = null,
    private val configId: String? = null,
) : IAiTurnPlanner {
    override fun planTurn(
        stage: Int,
        turn: Int,
        deployedServants: Map<String, String>,
        npCardTypes: Map<String, String>,
        isFinalWave: Boolean,
        waveCount: Int,
        availableSkills: List<Char>,
        npGauges: Map<String, Int?>,
        mainDpsSlot: FieldSlot?,
        enemyHpFills: Map<FieldSlot, Int?>,
        enemyClasses: Map<FieldSlot, EnemyClass?>,
        raidHint: String?,
        previousTurnSummary: String?,
        waveHistory: List<String>,
        sessionContext: String?,
        presetSkillsUsed: Set<String>,
        uncoveredSkills: List<Char>,
    ): AutoSkillCommand? = try {
        // Build layer strings and enforce combined 500-char cap (layer 3 lowest priority).
        val layer3 = sessionContext?.takeIf { it.isNotBlank() }
        val layer2 = waveHistory.takeLast(3).takeIf { it.isNotEmpty() }
            ?.let { "Battle history this run:\n${it.joinToString("\n")}" }
        val layer1 = previousTurnSummary?.takeIf { it.isNotBlank() }
            ?.let { "Previous turn result: $it" }

        val (injectL1, injectL2, injectL3) = run {
            val l1len = layer1?.length ?: 0
            val l2len = layer2?.length ?: 0
            val l3len = layer3?.length ?: 0
            val total = l1len + l2len + l3len
            if (total <= 500) {
                Triple(layer1, layer2, layer3)
            } else {
                // Drop lowest-value layers first (3→2→1) until under budget.
                // ASSUMPTION: layer 1 (previousTurnSummary) fits within 500 chars on its own.
                // This is currently guaranteed by buildTurnSummary's 200-char truncation cap.
                // If that cap is relaxed (e.g. to surface more card data), update this shedding
                // logic too — otherwise a large layer 1 would cause layers 2 and 3 to be
                // silently dropped even when the total is only marginally over budget.
                var budget = 500
                var l3: String? = null
                var l2: String? = null
                var l1: String? = null
                budget -= l1len
                if (budget >= 0) l1 = layer1
                budget -= l2len
                if (budget >= 0) l2 = layer2
                budget -= l3len
                if (budget >= 0) l3 = layer3
                Triple(l1, l2, l3)
            }
        }

        val systemPrompt = buildString {
            if (!injectL3.isNullOrBlank()) {
                appendLine(injectL3)
                appendLine()
            }
            if (!raidHint.isNullOrBlank()) {
                appendLine(raidHint)
                appendLine()
            }
            // Layer 4: KB session hints from internal storage, scoped to this battle config.
            val hintsContext = try {
                knowledgeBase.buildSessionHintsContext(configId)
            } catch (e: Exception) {
                ""
            }
            if (hintsContext.isNotBlank()) {
                appendLine(hintsContext)
                appendLine()
            }
            appendLine(knowledgeBase.farmingContextSummary)
            appendLine()
            appendLine(knowledgeBase.grammarSummary)
            appendLine()
            appendLine(knowledgeBase.adaptiveRecoveryContext)
            appendLine()
            appendLine("=== FULL AUTO MODE INSTRUCTIONS ===")
            if (presetSkillsUsed.isNotEmpty() || uncoveredSkills.isNotEmpty()) {
                appendLine("You are running in AI ASSIST MODE. A preset script ran first this turn.")
                appendLine("Your role: fill gaps and optimise. Do NOT re-cast skills the preset already used.")
            } else {
                appendLine("You are running in FULL AUTO MODE. No pre-written script exists.")
            }
            appendLine("Each turn you decide which skills to use based on wave position and deployed servants.")
            appendLine(
                "Wave strategy: early waves = build NP gauge (prefer using battery skills efficiently); final wave = use ALL available batteries and fire all NPs.",
            )
            appendLine("NEVER fire Oberon NP except on the FINAL wave — it seals the whole party's skills and NPs.")
            appendLine(
                "NEVER use Oberon S1 or S2 except on the FINAL wave — they are wasted if the party is sealed before firing NP.",
            )
            appendLine(
                "Output ONLY a single-turn command string. No explanations. Use '0' to skip skills.",
            )
            appendLine("No wave separators (no '#'), no commas between turns — just the command for THIS turn.")
        }
        val wavePosition = "Wave ${stage + 1} of $waveCount"
        val waveLabel = if (isFinalWave) "FINAL WAVE ($wavePosition)" else wavePosition
        // Spam V2: per-servant skill guidance for the servants actually on the field this
        // turn. npCardTypes carries Battle's servantNpTypes map (field slot -> enriched
        // description like "Castoria (ArtsNP)"), so the context is built here instead of
        // threading a new parameter through the scripts-side planner interface.
        val spamV2Context = knowledgeBase.buildSpamV2Context(npCardTypes)

        // Enemy HP fill context — only injected when at least one slot has real data.
        val validHpFills = enemyHpFills.filter { it.value != null }
        val highestHpEntry = validHpFills.entries.maxByOrNull { it.value!! }

        val userPrompt = buildString {
            if (spamV2Context.isNotBlank()) {
                appendLine(spamV2Context)
                appendLine()
            }
            if (!learningContext.isNullOrBlank()) {
                appendLine("Learning context: $learningContext")
                appendLine()
            }
            // Layer 2: wave history (earlier waves this run)
            if (!injectL2.isNullOrBlank()) {
                appendLine(injectL2)
                appendLine()
            }
            // Layer 1: previous turn summary
            if (!injectL1.isNullOrBlank()) {
                appendLine(injectL1)
                appendLine()
            }
            appendLine("$waveLabel, Turn ${turn + 1}.")
            appendLine("Deployed servants (field slot -> team slot): $deployedServants")
            appendLine("Deployed servant NP card types (team slot -> Buster/Arts/Quick): $npCardTypes")
            // NP gauge percentages — null means unreadable (coordinates not yet verified for this device)
            if (npGauges.any { it.value != null }) {
                val gaugeStr = npGauges.entries.joinToString(", ") { (slot, pct) ->
                    "$slot=${if (pct != null) "$pct%" else "unknown"}"
                }
                appendLine("NP gauge: $gaugeStr. Servants at 100% can fire their NP this turn.")
            }
            val skillTokensForPrompt = if (uncoveredSkills.isNotEmpty()) uncoveredSkills else availableSkills
            appendLine(
                "Available skill tokens this turn: $skillTokensForPrompt. " +
                    "Skill letters outside this list are on cooldown; " +
                    "NP tokens (4/5/6) and the command spell (o) are always usable. Only use tokens from this list.",
            )

            // Main DPS buff-focusing hint — omitted when not configured.
            if (mainDpsSlot != null) {
                appendLine(
                    "Main DPS this wave: slot ${mainDpsSlot.name}. Direct ATK up, NP damage up, and all offensive buffs at this servant.",
                )
            }

            // Enemy HP context — only when at least one slot has real data.
            if (validHpFills.isNotEmpty() && highestHpEntry != null) {
                val hpStr = listOf(FieldSlot.A, FieldSlot.B, FieldSlot.C).joinToString(", ") { slot ->
                    val pct = enemyHpFills[slot]?.let { "$it%" } ?: "?"
                    val cls = enemyClasses[slot]?.takeIf { it != EnemyClass.Unknown }
                    if (cls != null) "${slot.name}=$pct (${cls.name})" else "${slot.name}=$pct"
                }
                appendLine(
                    "Enemy HP fill: $hpStr. Highest threat: slot ${highestHpEntry.key.name}. Direct NPs and face cards at slot ${highestHpEntry.key.name}.",
                )
            }

            if (presetSkillsUsed.isNotEmpty()) {
                appendLine(
                    "Preset already cast this turn: ${presetSkillsUsed.sorted().joinToString(", ")}. " +
                        "These are on cooldown — do not include them.",
                )
                if (uncoveredSkills.isNotEmpty()) {
                    appendLine(
                        "Uncovered available skills: ${uncoveredSkills.sorted().joinToString(", ")}. " +
                            "You may cast any of these if beneficial.",
                    )
                } else {
                    appendLine("No uncovered skills remain this turn.")
                }
            } else if (uncoveredSkills.isNotEmpty()) {
                appendLine(
                    "No preset moves for this turn. All available skills: ${uncoveredSkills.sorted().joinToString(
                        ", ",
                    )}. Use as beneficial.",
                )
            } else {
                appendLine("Decide which skills to use this turn for maximum farming efficiency.")
            }

            // P1-D: Wave-difficulty hint (replaces the simpler wave hint from earlier versions).
            if (isFinalWave) {
                val bossDetected = validHpFills.any { it.value != null && it.value!! > 80 }
                appendLine(
                    "Wave $waveCount of $waveCount (FINAL — spend ALL batteries and fire ALL charged NPs; this is the last wave).",
                )
                if (bossDetected) {
                    val bossSlot = validHpFills.entries
                        .filter { it.value != null && it.value!! > 80 }
                        .maxByOrNull { it.value!! }
                        ?.key?.name
                    appendLine(
                        "Boss detected (HP fill >80%). Prioritise NP and Buster face cards on the highest-HP enemy${if (bossSlot != null) " (slot $bossSlot)" else ""}.",
                    )
                }
                appendLine(
                    "If Oberon is in slot C (g/h/i skills), use g1 and h1 now. Fire all NPs.",
                )
            } else if (waveCount >= 3 && stage + 1 == waveCount - 1) {
                appendLine(
                    "Wave ${stage + 1} of $waveCount (penultimate — enemy HP typically higher; consider spending one battery here if needed; direct NPs at the highest-HP enemy).",
                )
            } else if (stage == 0) {
                appendLine(
                    "Wave 1 of $waveCount (opening — build NP gauge; use utility skills; save batteries for later waves).",
                )
            } else {
                appendLine(
                    "Wave ${stage + 1} of $waveCount — balance gauge building with damage output.",
                )
            }
        }
        val response = llmClient.complete(systemPrompt, userPrompt, maxTokens = 128, timeoutMs = 5000L)
        val trimmed = response.trim()
        val parsed = AutoSkillCommand.parse(trimmed)
        // Reject parsed commands that resolve to empty at [0,0] — the LLM returned a no-op
        // that is indistinguishable from a deliberate skip; return null to fall back.
        if (parsed[0, 0].isEmpty() && trimmed != "0") {
            Timber.w(
                "AiTurnPlanner: LLM returned empty action list at [0,0] for non-zero response '%s', returning null",
                trimmed,
            )
            null
        } else {
            parsed
        }
    } catch (e: Exception) {
        Timber.e(e, "AiTurnPlanner.planTurn failed")
        null
    }
}
