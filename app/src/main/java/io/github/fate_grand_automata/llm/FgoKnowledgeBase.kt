package io.github.fate_grand_automata.llm

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONObject
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads and caches the FGO farming meta knowledge base from assets.
 * Provides structured summaries the LLM can use as context for generating
 * AutoSkill commands, card decisions, and adaptive anomaly recovery strategies.
 *
 * The adaptive recovery context is the core of FGA-EX's "AI-assisted manual mode":
 * when anything deviates from the expected script (user paused and acted manually,
 * app crash/restart, game update reset state, skill cooldowns wrong, wrong wave count),
 * the LLM uses the available state to pick the best available option rather than
 * stopping or blindly continuing.
 */
@Singleton
class FgoKnowledgeBase @Inject constructor(@ApplicationContext private val context: Context) {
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
        buildString {
            appendLine("=== FGO FARMING META (2026) ===")
            appendLine()
            appendLine("CARD MECHANICS:")
            appendLine("- Arts cards give most NP gain. Quick gives moderate NP + stars. Buster gives no NP gain.")
            appendLine("- Arts chain (3 Arts cards): +20% NP to whole party.")
            appendLine("- Brave chain (3 cards same servant): grants Extra Attack bonus hit.")
            appendLine("- First card type bonus: Buster=+50% dmg, Arts=+100% NP, Quick=+20% stars.")
            appendLine("- Overkill hits (reducing HP below 0) grant NP gain bonus per hit.")
            appendLine()
            appendLine("TOP SUPPORT SERVANTS:")
            appendLine("- Castoria (Altria Caster): S1=30% NP one ally, S2=30% NP one ally. Arts loop support.")
            appendLine("  Double Castoria = 60% NP per turn to DPS. Best with Arts AoE DPS.")
            appendLine("- Koyanskaya of Light: S1=50% NP + Buster up to one ally. Buster loop support.")
            appendLine("  Double Koyan = 100% NP on W1. Use with Oberon on W3 for final nuke.")
            appendLine("- Oberon: S1=70% NP + NP effectiveness, S2=70% NP + Buster up. Universal nuke enabler.")
            appendLine("  WARNING: Oberon NP inflicts party-wide skill seal + NP seal. USE ONLY ON FINAL WAVE.")
            appendLine("- Skadi: S1=50% Quick up, S2=50% NP battery. Quick loop support.")
            appendLine("- Waver: S1=20% NP all, S2=30% NP one, S3=30% NP one + atk up. F2P universal support.")
            appendLine()
            appendLine("TOP FARMING DPS:")
            appendLine("- Arjuna Alter (Berserker Buster AoE): Needs Double Koyan or Koyan+Oberon.")
            appendLine("- Space Ishtar (Avenger Arts/Quick/Buster AoE selectable): Best in Double Castoria.")
            appendLine("- Morgan (Lancer Buster AoE): High dmg vs Human attribute. Double Koyan comp.")
            appendLine("- CIEL (Avenger Buster/Arts AoE + card lock): Brave chain focused.")
            appendLine("- Mélusine (Lancer Arts AoE/ST selectable): Self-sufficient. Double Castoria comp.")
            appendLine("- Arash (Archer Buster AoE): Wave 1 clearer — dies after NP, allows backline swap.")
            appendLine()
            appendLine("CHARGE MATH:")
            appendLine("- 50% CE + Castoria S1(30%) + S2(30%) = 110% NP → fires T1")
            appendLine("- 50% CE + Koyanskaya S1(50%) = 100% NP → fires T1")
            appendLine("- Oberon S1(70%) + S2(70%) = 140% NP → FINAL WAVE ONLY")
            appendLine("- Double Koyanskaya S1+S1 = 100% NP → fires T1 with 0% CE")
            appendLine()
            appendLine("CLASS ADVANTAGE: Saber>Lancer>Archer>Saber. Rider>Caster>Assassin>Rider.")
            appendLine("Berserker hits all 1.5x but takes 1.5x. Extra class hits most neutrally.")
        }
    }

    /**
     * Adaptive recovery context — injected when the AI needs to handle an anomaly.
     *
     * Covers all the common situations where the expected script no longer matches
     * actual game state: user paused and acted manually, app crash/restart, game
     * update, skill cooldowns wrong, different wave count, servant died unexpectedly.
     *
     * The AI should ALWAYS try to complete the node rather than stopping, using
     * whatever options are available.
     */
    val adaptiveRecoveryContext: String by lazy {
        buildString {
            appendLine("=== ADAPTIVE RECOVERY RULES ===")
            appendLine()
            appendLine("You are an adaptive FGO battle AI. The expected script has failed or")
            appendLine("the game state doesn't match expectations. Your job is to assess what")
            appendLine("is actually available and pick the BEST option to finish the node.")
            appendLine("NEVER give up — always try to complete the current wave/node.")
            appendLine()
            appendLine("COMMON ANOMALY SCENARIOS AND HOW TO HANDLE THEM:")
            appendLine()
            appendLine("1. USER PAUSED AND ACTED MANUALLY (most common)")
            appendLine("   - Skills may already be used (on cooldown) that the script expected to use")
            appendLine("   - NP gauges may be partially or fully charged already")
            appendLine("   - Enemy HP may be lower than expected (some enemies already killed)")
            appendLine("   - Wave number may differ from script expectation")
            appendLine("   → Adapt: check what skills are still available (not on cooldown)")
            appendLine("     Use available skills to charge NP as much as possible")
            appendLine("     Fire NP if available, otherwise use face cards (prefer Arts for NP gain)")
            appendLine("     If no NP available, use Arts chains to build gauge toward NP next turn")
            appendLine()
            appendLine("2. APP CRASHED AND RESTARTED / FGA RESTARTED MID-RUN")
            appendLine("   - FGA loses all turn/wave tracking state on restart")
            appendLine("   - Script starts from Wave 1 Turn 1 but game may be on Wave 2 or 3")
            appendLine("   - Skills used in previous turns are on cooldown")
            appendLine("   - Some enemies may already be dead")
            appendLine("   → Adapt: treat current state as a fresh assessment")
            appendLine("     Count visible enemies to determine actual wave")
            appendLine("     Use whatever skills are off cooldown")
            appendLine("     Prioritize NP charge skills → fire NP → face cards")
            appendLine()
            appendLine("3. GAME ITSELF RESTARTED (phone call, background kill, etc.)")
            appendLine("   - Game restores to last save point, usually before the current battle")
            appendLine("   - FGA may try to re-enter the quest from the quest selection screen")
            appendLine("   - If already in battle: treat as scenario 2")
            appendLine()
            appendLine("4. WRONG WAVE COUNT (node has 2 waves but script expects 3, or vice versa)")
            appendLine("   - Most 90++ nodes have 3 waves (W1→W2→W3)")
            appendLine("   - Some event nodes have 2 waves")
            appendLine("   - If script expects W3 but only 2 waves exist, W2 IS the final wave")
            appendLine("   → Adapt: on a 2-wave node, treat W2 as final wave")
            appendLine("     Use Oberon batteries on W2 (not W3) if that's the last wave")
            appendLine("     Fire all available NPs on the final wave")
            appendLine()
            appendLine("5. SKILL ALREADY ON COOLDOWN (expected skill not available)")
            appendLine("   - User may have used a skill manually during a pause")
            appendLine("   - App crash caused script to retry skills already used")
            appendLine("   → Adapt: skip cooldown skills, use next best available")
            appendLine("     If main battery skill on cooldown: use secondary battery or face cards")
            appendLine("     If DPS has no NP charge available: use Arts face cards to build gauge")
            appendLine("     If all charge options exhausted: NP with current gauge (even partial)")
            appendLine()
            appendLine("6. SERVANT DIED UNEXPECTEDLY")
            appendLine("   - Enemy had stronger attack than anticipated")
            appendLine("   - 90++ nodes have high HP (500K-1M) and strong attacks")
            appendLine("   → Adapt: use Order Change to bring in backline servant")
            appendLine("     Token: x+frontline_slot+backline_slot (e.g. x14 = swap A with D)")
            appendLine("     Continue with remaining servants")
            appendLine("     If DPS died: use sub-DPS from backline")
            appendLine("     If support died: adjust NP charge strategy (use self-charge skills only)")
            appendLine()
            appendLine("7. UNEXPECTED EXTRA ENEMY / HP HIGHER THAN EXPECTED")
            appendLine("   - Some nodes have waves with 1 high-HP enemy instead of 3 low-HP")
            appendLine("   - 90++ nodes can have mixed compositions")
            appendLine("   → Adapt: stack all available buffs before NP")
            appendLine("     Use all damage-up skills, NP effectiveness skills")
            appendLine("     Fire highest-damage NP first")
            appendLine("     If NP doesn't kill: use face cards to finish (Buster chain preferred)")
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
    }

    /** Summary of the AutoSkill grammar for injection into generation prompts. */
    val grammarSummary: String by lazy {
        buildString {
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

    /**
     * Builds a full prompt context for the AI card picker each turn.
     * Includes card mechanics, current state awareness, and adaptive guidance.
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
            "- For a servant with Buster NP: a Buster first card gives +50% dmg bonus to that card AND boosts the NP if fired this turn.",
        )
        appendLine(
            "- For a servant with Arts NP: an Arts first card gives +100% NP gain to that card, aiding NP regeneration.",
        )
        appendLine(
            "- For a servant with Quick NP: a Quick first card gives +20% star drop, aiding critical star generation.",
        )
        appendLine("- Brave chain (3 cards same servant) is especially valuable for the DPS servant (highest ATK).")
        appendLine()
        appendLine("WAVE POSITION GUIDANCE:")
        appendLine(
            "- Early waves (not final): prioritize Arts cards to build NP gauge for the DPS. Quick also acceptable.",
        )
        appendLine("- Final wave: prioritize Buster cards for maximum damage. Include overkill hits.")
        appendLine("- NEVER fire Oberon NP except on the final wave.")
        appendLine()
        appendLine("OUTPUT FORMAT: Respond with ONLY a JSON array of exactly 3 indices, e.g.: [0,2,4]")
        appendLine("Do NOT include any explanation text, commentary, or additional content.")
    }
}
