package io.github.fate_grand_automata.scripts.prefs

import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.MaterialEnum
import io.github.fate_grand_automata.scripts.enums.ShuffleCardsEnum
import io.github.fate_grand_automata.scripts.models.CardPriorityPerWave
import io.github.fate_grand_automata.scripts.models.ServantPriorityPerWave
import io.github.fate_grand_automata.scripts.models.ServantSpamConfig
import io.github.fate_grand_automata.scripts.models.battle.ChainPriorityPerWave

interface IBattleConfig {
    val id: String
    var name: String

    /** Comma-separated tags used to filter the config list, like "lotto,arash,90++". */
    val configTags: String
    var skillCommand: String
    var cardPriority: CardPriorityPerWave

    /** One value per wave. Waves past the end use the last value. */
    val useServantPriority: List<Boolean>
    val servantPriority: ServantPriorityPerWave

    /** One value per wave. Waves past the end use the last value. */
    val useChainPriority: List<Boolean>
    val chainPriority: ChainPriorityPerWave
    val rearrangeCards: List<Boolean>
    val braveChains: List<BraveChainEnum>
    val party: Int
    val materials: Set<MaterialEnum>
    val support: ISupportPreferences
    val shuffleCards: ShuffleCardsEnum
    val shuffleCardsWave: Int

    var spam: List<ServantSpamConfig>
    val autoChooseTarget: Boolean

    val server: GameServer?

    val addRaidTurnDelay: Boolean
    val raidTurnDelaySeconds: Int

    val autoDetectRaidMode: Boolean
    val raidModeMaxSpeed: Boolean

    val useAiCardPicker: Boolean

    val servantNameA: String
    val servantNameB: String
    val servantNameC: String

    val maxWaves: Int

    val skipBattleIntro: Boolean

    val dpsNpLast: Boolean

    val startWave: Int
    val startTurn: Int

    fun export(): Map<String, *>

    fun import(map: Map<String, *>)
}

/**
 * Splits comma-separated config tags, trimming whitespace and dropping empty entries.
 */
fun parseConfigTags(configTags: String): List<String> = configTags
    .split(',')
    .map { it.trim() }
    .filter { it.isNotEmpty() }

/**
 * Whether any tag in [configTags] contains [filterTag], case-insensitively.
 */
fun configTagsMatch(configTags: String, filterTag: String): Boolean =
    parseConfigTags(configTags).any { it.contains(filterTag.trim(), ignoreCase = true) }

/**
 * Whether this config has a tag matching [filterTag], for the tag filter in the config list.
 */
fun IBattleConfig.matchesTag(filterTag: String): Boolean = configTagsMatch(configTags, filterTag)

/**
 * Returns the user-supplied name for the given field-slot label ("A", "B", or "C"),
 * or an empty string when not configured.
 */
fun IBattleConfig.servantNameFor(slotLabel: String): String = when (slotLabel) {
    "A" -> servantNameA
    "B" -> servantNameB
    "C" -> servantNameC
    else -> ""
}

/**
 * Enriches an NP-type string with the servant name when one is configured:
 * "Arjuna Alter (BusterNP)" when the name is set, "BusterNP" when it is empty.
 */
fun IBattleConfig.enrichNpDescription(slotLabel: String, npType: String): String {
    val name = servantNameFor(slotLabel)
    return if (name.isNotEmpty()) "$name (${npType}NP)" else "${npType}NP"
}
