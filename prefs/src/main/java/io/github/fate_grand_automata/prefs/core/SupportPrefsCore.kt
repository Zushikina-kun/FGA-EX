package io.github.fate_grand_automata.prefs.core

import com.fredporciuncula.flow.preferences.Serializer
import io.github.fate_grand_automata.scripts.enums.BondCEEffectEnum
import io.github.fate_grand_automata.scripts.enums.SupportClass
import io.github.fate_grand_automata.scripts.enums.SupportSelectionModeEnum
import io.github.fate_grand_automata.scripts.models.SupportScriptMapping
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

private val supportMappingsJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

class SupportPrefsCore(maker: PrefMaker) {
    val friendNames = maker.stringSet("support_friend_names_list")
    val preferredServants = maker.stringSet("support_pref_servant_list")
    val mlb = maker.bool("support_pref_ce_mlb")
    val mlbFallback = maker.bool("support_pref_ce_mlb_fallback")
    val preferMinNpLevel = maker.stringAsInt("support_pref_prefer_min_np_level")
    val preferredCEs = maker.stringSet("support_pref_ce_list")
    val friendsOnly = maker.bool("support_friends_only")

    val selectionMode = maker.enum(
        "support_mode",
        SupportSelectionModeEnum.Preferred,
    )

    val fallbackTo = maker.enum(
        "support_fallback",
        SupportSelectionModeEnum.Manual,
    )

    val supportClass = maker.enum(
        "autoskill_support_class",
        SupportClass.None,
    )

    val alsoCheckAll = maker.bool("also_check_all")

    val maxAscended = maker.bool("support_max_ascended")

    val skill1Max = maker.bool("support_skill_max_1")
    val skill2Max = maker.bool("support_skill_max_2")
    val skill3Max = maker.bool("support_skill_max_3")

    val grandServant = maker.bool("support_grand_servant")
    val bondCEEffect = maker.enum(
        "support_bond_ce_effect",
        BondCEEffectEnum.Ignore,
    )
    val requireBothNormalAndRewardMatch = maker.bool("support_require_both_normal_and_reward_match")
    val supportOverrideScript = maker.string("support_override_script", "")

    val supportScriptMappings = maker.serialized(
        "support_script_mappings",
        serializer = object : Serializer<List<SupportScriptMapping>> {
            override fun deserialize(serialized: String): List<SupportScriptMapping> = try {
                supportMappingsJson.decodeFromString(serialized)
            } catch (e: SerializationException) {
                emptyList()
            }

            override fun serialize(value: List<SupportScriptMapping>) = supportMappingsJson.encodeToString(value)
        },
        default = emptyList(),
    )
}
