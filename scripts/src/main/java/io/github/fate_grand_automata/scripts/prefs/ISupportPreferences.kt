package io.github.fate_grand_automata.scripts.prefs

import io.github.fate_grand_automata.scripts.enums.BondCEEffectEnum
import io.github.fate_grand_automata.scripts.enums.SupportClass
import io.github.fate_grand_automata.scripts.enums.SupportSelectionModeEnum

interface ISupportPreferences {
    val friendNames: List<String>
    val preferredServants: List<String>
    val mlb: Boolean
    val mlbFallback: Boolean

    /**
     * Minimum NP level (1-5) a preferred support servant must have for the entry to stay
     * selectable. 0 means no minimum: entries are never filtered on NP level.
     */
    val preferMinNpLevel: Int
    val preferredCEs: List<String>
    val friendsOnly: Boolean
    val selectionMode: SupportSelectionModeEnum
    val fallbackTo: SupportSelectionModeEnum
    val supportClass: SupportClass
    val alsoCheckAll: Boolean

    val maxAscended: Boolean

    val skill1Max: Boolean
    val skill2Max: Boolean
    val skill3Max: Boolean

    val grandServant: Boolean
    val bondCEEffect: BondCEEffectEnum
    val requireBothNormalAndRewardMatch: Boolean

    /**
     * If set, use this AutoSkill command string for the entire battle when the preferred
     * support servant is found, instead of the battle config's script.
     */
    val supportOverrideScript: String
}
