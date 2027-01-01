package io.github.fate_grand_automata.llm

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.util.SessionHintsManager
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads and caches the FGO farming meta knowledge base from assets.
 *
 * The prompt summaries (`farmingContextSummary`, `grammarSummary`,
 * `adaptiveRecoveryContext`, and the card-picker system prompt) are derived from
 * `assets/knowledge/fgo_farming_meta.json`, so the shipped corpus is the single source of
 * truth the LLM actually sees; the hardcoded strings below are only the fallback used when
 * the asset is missing or fails to parse.
 *
 * The adaptive recovery context is the core of FGA-EX's "AI-assisted manual mode":
 * when anything deviates from the expected script (user paused and acted manually,
 * app crash/restart, game update reset state, skill cooldowns wrong, wrong wave count),
 * the LLM uses the available state to pick the best available option rather than
 * stopping or blindly continuing.
 */
@Singleton
class FgoKnowledgeBase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionHintsManager: SessionHintsManager,
) {
    private val raw: JSONObject? by lazy {
        try {
            context.assets.open("knowledge/fgo_farming_meta.json")
                .bufferedReader()
                .use { it.readText() }
                .let { JSONObject(it) }
        } catch (e: Exception) {
            Timber.e(e, "FgoKnowledgeBase: failed to load knowledge base")
            null
        }
    }

    /** Concise farming strategy summary injected into every LLM prompt. */
    val farmingContextSummary: String by lazy {
        raw?.buildFarmingContextSummary() ?: fallbackFarmingContextSummary
    }

    /**
     * Adaptive recovery context — injected when the AI needs to handle an anomaly.
     *
     * Covers the anomaly playbook shipped in the knowledge asset: skills already on
     * cooldown, NP gauges partially charged, wave counts that differ from the config,
     * restarts, and dead servants. The AI should ALWAYS try to complete the node rather
     * than stopping, using whatever options are available.
     */
    val adaptiveRecoveryContext: String by lazy {
        raw?.buildAdaptiveRecoveryContext() ?: fallbackAdaptiveRecoveryContext
    }

    /** Summary of the AutoSkill grammar for injection into generation prompts. */
    val grammarSummary: String by lazy {
        raw?.buildGrammarSummary() ?: fallbackGrammarSummary
    }

    /**
     * Session improvement hints derived from post-run pattern analysis, scoped to
     * [configId]'s battle config so hints never leak across configs.
     * Reads up to 5 recent hints from internal storage and formats them under a header.
     * Returns an empty string when no hints are available.
     */
    fun buildSessionHintsContext(configId: String? = null): String {
        val hints = try {
            sessionHintsManager.readHints(configId)
        } catch (e: Exception) {
            return ""
        }
        if (hints.isEmpty()) return ""
        return buildString {
            appendLine("=== SESSION HINTS ===")
            hints.forEach { appendLine("- $it") }
        }.trimEnd()
    }

    /**
     * Per-servant skill guidance for Spam V2 AI decisions.
     *
     * [deployedServantDescriptions] is the servant NP-type map built by [Battle]
     * (field slot -> enriched description such as "Castoria (ArtsNP)"). A description that
     * contains a servant name known to the knowledge base ("match_names") yields one compact
     * line naming the AutoSkill tokens worth using for that servant in the slot it actually
     * occupies, so slot-letter tokens (a/b/c, d/e/f, g/h/i) always match the live lineup.
     * Returns an empty string when no deployed servant matches, which callers treat as
     * "context unavailable".
     */
    fun buildSpamV2Context(deployedServantDescriptions: Map<String, String>): String {
        val root = raw ?: return ""
        val lines = mutableListOf<String>()
        for (slot in deployedServantDescriptions.keys.sorted()) {
            val description = deployedServantDescriptions.getValue(slot).lowercase()
            val match = root.bestServantMatch(description) ?: continue
            lines += renderSpamSlot(slot, match.first, match.second)
        }
        if (lines.isEmpty()) return ""
        return buildString {
            appendLine("=== SPAM V2 SKILL GUIDANCE ===")
            lines.forEach { appendLine(it) }
        }.trimEnd()
    }

    /**
     * Builds a full prompt context for the AI card picker each turn.
     * Includes card mechanics, current state awareness, and adaptive guidance. The wave
     * position itself is per-turn context supplied by the picker's caller, which derives it
     * from the same wave count the AI turn planner sees.
     */
    fun buildCardPickerSystemPrompt(): String = buildString {
        appendLine("You are an adaptive FGO battle AI selecting face cards each turn.")
        appendLine()
        appendLine(farmingContextSummary)
        appendLine()
        appendLine("CARD SELECTION RULES:")
        appendLine("- You receive 5 face cards with their type (Buster/Arts/Quick), affinity")
        appendLine("  (Weak/Normal/Resists), and servant slot (A/B/C).")
        appendLine("- Select exactly 3 cards by their 0-based index (0-4).")
        appendLine("- NP gauge is NOT visible to you — assume DPS may need NP gain.")
        appendLine()
        appendLine("SELECTION PRIORITY:")
        appendLine("1. If affinity is Weak: pick those cards first (2x damage)")
        appendLine("2. If NP gain needed (early waves): prefer Arts cards for NP generation")
        appendLine("3. If final wave or high damage needed: prefer Buster cards")
        appendLine("4. Brave chain (3 cards from same servant) adds Extra Attack — worth it for DPS servants")
        appendLine("5. Arts chain (3 Arts cards) gives +20% NP to whole party")
        appendLine("6. Quick chain generates critical stars for next turn")
        appendLine()
        appendLine("ADAPTIVE BEHAVIOR:")
        appendLine("- If this is an early wave: prioritize Arts for NP gauge building")
        appendLine("- If this is the final wave: prioritize Buster for maximum damage")
        appendLine("- If a servant has Weak affinity cards: always include those")
        appendLine("- When unsure: Arts > Buster > Quick for general farming efficiency")
        appendLine()
        appendLine("NP TYPE CONTEXT:")
        appendLine("Each card includes the servant's NP type (e.g. servant=A(BusterNP)). Use this to:")
        appendLine(
            "- For a servant with a Buster NP: a Buster first card gives +50% dmg to that card" +
                " and boosts Buster cards, including a Buster NP fired after it this turn.",
        )
        appendLine(
            "- For a servant with Arts NP: an Arts first card gives +100% NP gain to that card, aiding NP regeneration.",
        )
        appendLine(
            "- For a servant with Quick NP: a Quick first card gives +10% star drop rate, aiding critical star generation.",
        )
        appendLine("- Brave chain (3 cards same servant) is especially valuable for the DPS servant (highest ATK).")
        appendLine()
        appendLine("WAVE POSITION GUIDANCE:")
        appendLine("The per-turn prompt tells you the wave position; follow its early/final-wave instruction:")
        appendLine(
            "- Early waves: prioritize Arts cards to build NP gauge for the DPS. Quick is also acceptable.",
        )
        appendLine("- Final wave: prioritize Buster cards for maximum damage. Include overkill hits.")
        appendLine("- NEVER fire Oberon NP except on the final wave.")
        appendLine()
        appendLine("OUTPUT FORMAT: Respond with ONLY a JSON array of exactly 3 indices, e.g.: [0,2,4]")
        appendLine("Do NOT include any explanation text, commentary, or additional content.")
    }

    // ---------------------------------------------------------------------------------------------
    // JSON-derived summary builders. Each reads the sections the knowledge asset ships and
    // renders them into prompt text; a missing section simply contributes no lines.
    // ---------------------------------------------------------------------------------------------

    private fun JSONObject.entriesLine() = keys().asSequence().joinToString(" ") { key -> "$key=${optString(key)}" }

    private fun JSONObject.buildFarmingContextSummary(): String = buildString {
        appendLine("=== FGO FARMING META ===")
        appendLine()

        optJSONObject("game_mechanics")?.let { mechanics ->
            mechanics.optJSONObject("card_chains")?.let { chains ->
                appendLine("CARD MECHANICS:")
                appendLine("- Arts chain (3 Arts cards): ${chains.optString("arts_chain")}")
                appendLine("- Buster chain (3 Buster cards): ${chains.optString("buster_chain")}")
                appendLine("- Brave chain (3 cards same servant): ${chains.optString("brave_chain")}")
                appendLine("- Quick chain (3 Quick cards): ${chains.optString("quick_chain")}")
                chains.optJSONObject("first_card_bonus")?.let { first ->
                    appendLine(
                        "- First card bonus: Buster=${first.optString("buster")}; " +
                            "Arts=${first.optString("arts")}; Quick=${first.optString("quick")}.",
                    )
                }
                appendLine()
            }

            mechanics.optJSONObject("np_looping")?.let { looping ->
                appendLine("NP LOOPING:")
                appendLine("- ${looping.optString("description")}")
                looping.optJSONArray("refund_tips")?.let { tips ->
                    for (i in 0 until tips.length()) {
                        appendLine("- ${tips.optString(i)}")
                    }
                }
                appendLine("- Looping condition: ${looping.optString("looping_condition")}")
                appendLine()
            }

            mechanics.optJSONObject("class_advantage")?.let { advantage ->
                appendLine("CLASS ADVANTAGE: ${advantage.optString("description")}")
                advantage.optJSONObject("table")?.let { table ->
                    for (className in table.keys()) {
                        val entry = table.optJSONObject(className) ?: continue
                        appendLine(
                            "- $className: strong vs ${entry.optString("strong_vs")}, " +
                                "weak vs ${entry.optString("weak_vs")}",
                        )
                    }
                }
                appendLine()
            }
        }

        optJSONObject("support_servants")?.let { supports ->
            appendLine("TOP SUPPORT SERVANTS:")
            for (key in supports.keys()) {
                val servant = supports.optJSONObject(key) ?: continue
                appendLine(
                    "- ${key.replace('_', ' ')} (${servant.optString("class")}, " +
                        "${servant.optString("np_type")}): ${servant.optString("farming_role")}",
                )
                servant.optString("critical_warning").takeIf { it.isNotEmpty() }?.let {
                    appendLine("  WARNING: $it")
                }
            }
            appendLine()
        }

        optJSONObject("dps_servants")?.let { dps ->
            appendLine("TOP FARMING DPS:")
            for (key in dps.keys()) {
                val servant = dps.optJSONObject(key) ?: continue
                appendLine(
                    "- ${key.replace('_', ' ')} (${servant.optString("class")}, " +
                        "${servant.optString("np_type")}): ${servant.optString("note")}",
                )
                servant.optString("ideal_comp").takeIf { it.isNotEmpty() }?.let {
                    appendLine("  Ideal comp: $it")
                }
            }
            appendLine()
        }

        optJSONObject("charge_math")?.let { charge ->
            appendLine("CHARGE MATH:")
            appendLine("- ${charge.optString("description")}")
            charge.optJSONObject("reference_batteries")?.let { batteries ->
                for (key in batteries.keys()) {
                    appendLine("- ${key.replace('_', ' ')}: ${batteries.optString(key)}")
                }
            }
            charge.optJSONArray("combinations")?.let { combos ->
                for (i in 0 until combos.length()) {
                    val combo = combos.optJSONObject(i) ?: continue
                    val fires = if (combo.optBoolean("fires_t1")) "fires T1" else "cannot fire T1"
                    appendLine(
                        "- ${combo.optInt("ce_start")}% CE + ${combo.optString("battery")} = " +
                            "${combo.optInt("total")}% — $fires. ${combo.optString("note")}",
                    )
                }
            }
        }
    }

    private fun JSONObject.buildAdaptiveRecoveryContext(): String = buildString {
        appendLine("=== ADAPTIVE RECOVERY RULES ===")
        appendLine()
        appendLine("You are an adaptive FGO battle AI. The expected script has failed or")
        appendLine("the game state doesn't match expectations. Your job is to assess what")
        appendLine("is actually available and pick the BEST option to finish the node.")
        appendLine("NEVER give up — always try to complete the current wave/node.")
        appendLine()
        appendLine("ANOMALY PLAYBOOK:")
        optJSONObject("strategy_patterns")?.let { patterns ->
            patterns.optJSONObject("anomaly_responses")?.let { responses ->
                for (key in responses.keys()) {
                    appendLine("- ${key.replace('_', ' ')}: ${responses.optString(key)}")
                }
            }
            patterns.optJSONObject("two_wave_vs_three_wave_nodes")?.let { waves ->
                appendLine("- Wave count mismatch: ${waves.optString("description")}")
                appendLine("- Oberon timing: ${waves.optString("oberon_timing_rule")}")
            }
            patterns.optJSONObject("np_charge_math")?.optJSONArray("examples")?.let { examples ->
                appendLine()
                appendLine("CHARGE RECOVERY MATH:")
                for (i in 0 until examples.length()) {
                    appendLine("- ${examples.optString(i)}")
                }
            }
        }
        appendLine()
        appendLine("GENERAL ADAPTIVE PRINCIPLES:")
        appendLine("- ALWAYS try to complete the node, never output 'stop' or 'give up'")
        appendLine("- If NP not available: use Arts cards to build gauge, Buster for damage")
        appendLine("- If skills exhausted: face cards with chain bonuses are still effective")
        appendLine("- Oberon S1/S2 are NEVER used unless on the FINAL wave (NP seals party)")
        appendLine("- When in doubt: use available NP battery skills → fire NP → face cards")
        appendLine("- A partial clear (killing some enemies) is better than stopping")
        appendLine()
        appendLine("OUTPUT FORMAT FOR RECOVERY:")
        appendLine("Generate a single-turn command string using the AutoSkill grammar.")
        appendLine("Examples for recovery situations:")
        appendLine("- Skills A1+B1 available, DPS in slot B: 'a1d1,5'")
        appendLine("- Only face cards (no skills available): '0' (no-op, let card picker handle)")
        appendLine("- Servant A died, swap with backline D: 'x14'")
        appendLine("- Oberon S1+S2 → DPS NP (FINAL WAVE ONLY): 'g1h1,5'")
    }

    private fun JSONObject.buildGrammarSummary(): String = buildString {
        appendLine("=== AUTOSKILL COMMAND GRAMMAR ===")
        optJSONObject("autoskill_grammar_reference")?.let { grammar ->
            grammar.optJSONObject("servant_skills")?.let { appendLine("Servant skills: ${it.entriesLine()}") }
            grammar.optJSONObject("master_skills")?.let { appendLine("Master skills: ${it.entriesLine()}") }
            grammar.optJSONObject("command_spell")?.let { appendLine("Command spells: ${it.entriesLine()}") }
            grammar.optJSONObject("np_usage")?.let { appendLine("NP usage: ${it.entriesLine()}") }
            grammar.optJSONObject("targeting")?.let { appendLine("Enemy targeting: ${it.entriesLine()}") }
            grammar.optJSONObject("order_change")?.let { appendLine("Order change: ${it.entriesLine()}") }
            grammar.optJSONObject("face_cards_before_np")?.let {
                appendLine("Face cards before NP: ${it.entriesLine()}")
            }
            grammar.optJSONObject("no_op")?.let { appendLine("No-op turn: ${it.entriesLine()}") }
            grammar.optJSONObject("turn_separator")?.let { appendLine("Turn separator: ${it.entriesLine()}") }
            grammar.optJSONObject("wave_separator")?.let { appendLine("Wave separator: ${it.entriesLine()}") }
            grammar.optJSONObject("multi_target")?.let { appendLine("Multi-target: ${it.entriesLine()}") }
            grammar.optJSONObject("example_commands")?.let { examples ->
                appendLine()
                appendLine("EXAMPLES:")
                for (key in examples.keys()) {
                    appendLine("- ${key.replace('_', ' ')}: ${examples.optString(key)}")
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Spam V2 helpers — resolve deployed servants against the knowledge base and render the
    // per-slot skill guidance consumed by the AI turn planner.
    // ---------------------------------------------------------------------------------------------

    /** Longest "match_names" alias contained in the (already lowercased) description wins. */
    private fun JSONObject.bestServantMatch(descriptionLower: String): Pair<String, JSONObject>? {
        var best: Pair<String, JSONObject>? = null
        for (section in listOf("support_servants", "dps_servants")) {
            val servants = optJSONObject(section) ?: continue
            for (key in servants.keys()) {
                val servant = servants.optJSONObject(key) ?: continue
                val names = servant.optJSONArray("match_names") ?: continue
                for (i in 0 until names.length()) {
                    val alias = names.optString(i)
                    if (alias.isEmpty() || !descriptionLower.contains(alias.lowercase())) continue
                    val current = best
                    if (current == null || alias.length > current.first.length) {
                        best = alias to servant
                    }
                }
            }
        }
        return best
    }

    private fun skillNumberForToken(token: Char?): Int? {
        if (token == null) return null
        return when (token) {
            in 'a'..'c' -> token - 'a' + 1
            in 'd'..'f' -> token - 'd' + 1
            in 'g'..'i' -> token - 'g' + 1
            else -> null
        }
    }

    private fun renderSpamSlot(slot: String, alias: String, servant: JSONObject): String {
        val slotOffset = when (slot) {
            "B" -> 3
            "C" -> 6
            else -> 0
        }
        val npToken = when (slot) {
            "A" -> "4"
            "B" -> "5"
            else -> "6"
        }

        fun token(skillNumber: Int) = ('a' + slotOffset + skillNumber - 1)
        val cooldowns = servant.optJSONObject("cooldown_max")
        val wavePriority = servant.optJSONObject("wave_priority")

        fun cooldown(skillNumber: Int) = cooldowns?.optInt(skillNumber.toString(), 0) ?: 0
        fun waves(skillNumber: Int): List<String> {
            val labels = wavePriority?.optJSONArray(skillNumber.toString()) ?: return emptyList()
            return (0 until labels.length()).map { labels.optString(it) }
        }

        val skillNumbers = listOf(1, 2, 3)
        val spamNumbers = servant.optJSONArray("spam_skills")?.let { tokens ->
            (0 until tokens.length())
                .mapNotNull { skillNumberForToken(tokens.optString(it).firstOrNull()) }
        } ?: emptyList()
        val everyWave = listOf("1", "2", "3")

        fun waveLabel(labels: List<String>) =
            labels.joinToString("/") { if (it == "final") "final wave" else "wave $it" }

        val parts = mutableListOf<String>()
        if (skillNumbers.all { waves(it) == listOf("final") }) {
            val tokens = skillNumbers.joinToString("/") { token(it).toString() }
            parts += "NEVER use $tokens except on the FINAL wave; NP token $npToken is also final-wave only"
        } else {
            if (spamNumbers.isNotEmpty()) {
                parts +=
                    "use " + spamNumbers.joinToString(" and ") { "${token(it)} (cd${cooldown(it)})" } + " every wave"
            } else {
                // No every-wave skill: compress skills sharing one wave label into a single hint.
                val scheduled = skillNumbers.filter { waves(it).isNotEmpty() && waves(it) != everyWave }
                val distinctLabels = scheduled.map { waves(it) }.distinct()
                if (scheduled.isNotEmpty() && distinctLabels.size == 1) {
                    val tokens = scheduled.joinToString("/") { token(it).toString() }
                    parts += "use $tokens on ${waveLabel(distinctLabels.first())} only"
                }
            }
            for (skillNumber in skillNumbers) {
                if (skillNumber in spamNumbers) continue
                val labels = waves(skillNumber)
                if (labels.isEmpty() || labels == everyWave) continue
                parts += "use ${token(skillNumber)} (cd${cooldown(skillNumber)}) on ${waveLabel(labels)}"
            }
        }
        return "Slot $slot ($alias): ${parts.joinToString("; ")}."
    }

    // ---------------------------------------------------------------------------------------------
    // Hardcoded fallbacks — used only when the knowledge asset is absent or unparseable, so
    // prompts degrade to a compact-but-correct summary instead of empty context.
    // ----------------------------------------------------------------------------------------------

    private val fallbackFarmingContextSummary: String = buildString {
        appendLine("=== FGO FARMING META ===")
        appendLine()
        appendLine("CARD MECHANICS:")
        appendLine("- Arts cards give most NP gain. Quick gives moderate NP + stars. Buster gives no NP gain.")
        appendLine("- Arts chain (3 Arts cards): +20% NP to whole party.")
        appendLine("- Brave chain (3 cards same servant): grants Extra Attack bonus hit.")
        appendLine("- First card type bonus: Buster=+50% dmg, Arts=+100% NP, Quick=+10% star drop.")
        appendLine("- Overkill hits (reducing HP below 0) grant NP gain bonus per hit.")
        appendLine()
        appendLine("TOP SUPPORT SERVANTS:")
        appendLine("- Castoria: S1/S2=30% NP one ally each. Double Castoria = 60% NP per turn to the DPS.")
        appendLine("- Koyanskaya of Light: S1=50% NP + Buster up. Double Koyan = 100% NP on W1.")
        appendLine("- Oberon: S1/S2=70% NP each = 140% on one ally. FINAL WAVE ONLY — his NP seals the party.")
        appendLine("- Skadi: S1=50% Quick up, S2=50% NP battery. Quick loop support.")
        appendLine("- Waver: S1=20% NP all, S2/S3=30% NP one each. F2P universal support.")
        appendLine()
        appendLine("CLASS ADVANTAGE: attacking with advantage deals 2x damage; disadvantage 0.5x.")
        appendLine("Berserker deals and takes 1.5x from everything.")
        appendLine("CLASS ADVANTAGE: Saber>Lancer>Archer>Saber. Rider>Caster>Assassin>Rider.")
        appendLine("Berserker hits ALL for 1.5x but takes 2x from all.")
        appendLine("Extra classes (Avenger, Ruler, Foreigner, Alter Ego, Moon Cancer, Pretender): neutral vs most.")
        appendLine("Mighty Chain (Q+A+B any order): ALL cards get +20% ATK/NP/Stars/Crit.")
        appendLine("Overkill bonus: 2x NP gain on hits after enemy dies — critical for NP looping.")
    }

    private val fallbackAdaptiveRecoveryContext: String = buildString {
        appendLine("=== ADAPTIVE RECOVERY RULES ===")
        appendLine()
        appendLine("You are an adaptive FGO battle AI. Assess what is actually available and")
        appendLine("pick the BEST option to finish the node. NEVER give up.")
        appendLine()
        appendLine("GENERAL ADAPTIVE PRINCIPLES:")
        appendLine("- Skills already used are on cooldown: suggest the next best available one")
        appendLine("- NP gauges may already be charged after a manual pause: fire the NP")
        appendLine("- Wave count may differ from the config: the last wave of a 2-wave node IS the final wave")
        appendLine("- Oberon S1/S2/NP are NEVER used except on the FINAL wave")
        appendLine("- If a servant died: order change (x14/x25/x36) brings in the backline")
        appendLine("- A partial clear is better than stopping")
        appendLine()
        appendLine("OUTPUT FORMAT FOR RECOVERY:")
        appendLine("Generate a single-turn command string using the AutoSkill grammar.")
        appendLine("- Skills A1+B1 available, DPS in slot B: 'a1d1,5'")
        appendLine("- Only face cards available: '0'")
        appendLine("- Servant A died, swap with backline D: 'x14'")
    }

    private val fallbackGrammarSummary: String = buildString {
        appendLine("=== AUTOSKILL COMMAND GRAMMAR ===")
        appendLine("Servant skills: a=A1 b=A2 c=A3 d=B1 e=B2 f=B3 g=C1 h=C2 i=C3")
        appendLine("Master skills: j=MasterA k=MasterB l=MasterC")
        appendLine("Command Spell NP charge: o")
        appendLine("NP usage: 4=NP_SlotA 5=NP_SlotB 6=NP_SlotC")
        appendLine("Enemy target: t1=enemy1 t2=enemy2 t3=enemy3")
        appendLine("Order change: x+frontline+backline (x14=swap A↔D, x25=swap B↔E, x36=swap C↔F)")
        appendLine("Face cards before NP: n0 n1 n2 (default n0 = NP fires immediately)")
        appendLine("No-op turn: 0 (let the card picker choose face cards)")
        appendLine("Turn separator: , (comma)")
        appendLine("Wave separator: ,#, (hash surrounded by commas)")
        appendLine("Multi-target: (xy) e.g. a(12) = skill A1 targeting servants 1 and 2")
        appendLine()
        appendLine("EXAMPLES:")
        appendLine("Double Castoria batteries + DPS NP (slot B): a1d1,5")
        appendLine("Full 3-wave Double Castoria:                  a1d1,5,#,a2d2,5,#,a1d1,5")
        appendLine("Koyanskaya+Oberon final wave nuke:            a1,5,#,a1,5,#,g1h1,5")
        appendLine("Order change then continue:                   x14,a1,5")
        appendLine("No-op (let card picker decide):               0")
    }
}
