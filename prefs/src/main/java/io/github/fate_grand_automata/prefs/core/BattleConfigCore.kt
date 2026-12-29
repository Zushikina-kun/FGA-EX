package io.github.fate_grand_automata.prefs.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.fredporciuncula.flow.preferences.Serializer
import io.github.fate_grand_automata.prefs.import
import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.enums.MaterialEnum
import io.github.fate_grand_automata.scripts.enums.ShuffleCardsEnum
import io.github.fate_grand_automata.scripts.enums.SpamEnum
import io.github.fate_grand_automata.scripts.models.CardPriorityPerWave
import io.github.fate_grand_automata.scripts.models.NpSpamConfig
import io.github.fate_grand_automata.scripts.models.ServantPriorityPerWave
import io.github.fate_grand_automata.scripts.models.ServantSpamConfig
import io.github.fate_grand_automata.scripts.models.SkillSpamConfig
import io.github.fate_grand_automata.scripts.models.SkillSpamTarget
import io.github.fate_grand_automata.scripts.models.battle.ChainPriorityPerWave
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/*
 * A config exported from a newer version has to stay loadable here, and one exported from here
 * loadable there: unknown keys are skipped, and every field is written out even at its default.
 */
private val spamJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
private data class OldSkillSpamConfig(
    @SerialName("a") val waves: Set<Int> = (1..3).toSet(),
    @SerialName("b") val spam: SpamEnum = SpamEnum.None,
    @SerialName("c") val target: SkillSpamTarget = SkillSpamTarget.None,
)

@Serializable
private data class OldNpSpamConfig(
    @SerialName("a") val waves: Set<Int> = (1..3).toSet(),
    @SerialName("b") val spam: SpamEnum = SpamEnum.None,
)

@Serializable
private data class OldServantSpamConfig(
    @SerialName("a") val skills: List<OldSkillSpamConfig> = emptyList(),
    @SerialName("b") val np: OldNpSpamConfig = OldNpSpamConfig(),
)

class BattleConfigCore(val id: String, val context: Context) {
    val sharedPrefs: SharedPreferences = context.getSharedPreferences(
        id,
        Context.MODE_PRIVATE,
    )

    private val maker = PrefMaker(sharedPrefs)

    /**
     * When set, called on every SharedPreferences change with the full exported map.
     * Used by the app module to flush the config to its JSON file on every write.
     * Must not block; should dispatch to a background thread internally.
     */
    var onJsonFlush: ((Map<String, *>) -> Unit)? = null

    private val flushListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        onJsonFlush?.invoke(sharedPrefs.all)
    }

    init {
        sharedPrefs.registerOnSharedPreferenceChangeListener(flushListener)
    }

    fun import(map: Map<String, *>) = sharedPrefs.edit {
        import(map)
    }

    fun export(): Map<String, *> = sharedPrefs.all

    /**
     * Whether nothing is saved yet. The editor asks for the name before anything else, so this
     * is a new config that hasn't been named.
     */
    fun isEmpty() = sharedPrefs.all.isEmpty()

    val name = maker.string("autoskill_name", "--")
    val skillCommand = maker.string("autoskill_cmd")
    val notes = maker.string("autoskill_notes")
    val configTags = maker.string("config_tags")

    val cardPriority = maker.serialized(
        "card_priority",
        serializer = object : Serializer<CardPriorityPerWave> {
            override fun deserialize(serialized: String) = CardPriorityPerWave.of(serialized)

            override fun serialize(value: CardPriorityPerWave) = value.toString()
        },
        default = CardPriorityPerWave.default,
    )

    private val booleanListSerializer = object : Serializer<List<Boolean>> {
        private val separator = ","
        private val Yes = "T"
        private val No = "F"

        override fun deserialize(serialized: String) = serialized
            .split(separator)
            .map { m -> m == Yes }

        override fun serialize(value: List<Boolean>) = value
            .joinToString(separator) { m -> if (m) Yes else No }
    }

    val rearrangeCards = maker.serialized(
        "auto_skill_rearrange_cards",
        serializer = booleanListSerializer,
        default = emptyList(),
    )

    val braveChains = maker.serialized(
        "auto_skill_brave_chains",
        serializer = object : Serializer<List<BraveChainEnum>> {
            private val separator = ","

            override fun deserialize(serialized: String) = serialized
                .split(separator)
                .map { m ->
                    try {
                        enumValueOf(m)
                    } catch (e: Exception) {
                        BraveChainEnum.None
                    }
                }

            override fun serialize(value: List<BraveChainEnum>) = value
                .joinToString(separator) { m -> m.toString() }
        },
        default = emptyList(),
    )

    val shuffleCards = maker.enum("shuffle_cards", ShuffleCardsEnum.None)
    val shuffleCardsWave = maker.int("shuffle_cards_wave", 3)

    val useServantPriority = PerWaveSwitch(
        perWave = maker.serialized("use_servant_priority_per_wave", booleanListSerializer, default = emptyList()),
        allWaves = maker.bool("use_servant_priority"),
    )
    val servantPriority = maker.serialized(
        "servant_priority",
        serializer = object : Serializer<ServantPriorityPerWave> {
            override fun deserialize(serialized: String): ServantPriorityPerWave = try {
                ServantPriorityPerWave.of(serialized)
            } catch (e: Exception) {
                ServantPriorityPerWave.default
            }

            override fun serialize(value: ServantPriorityPerWave) = value.toString()
        },
        default = ServantPriorityPerWave.default,
    )

    val useChainPriority = PerWaveSwitch(
        perWave = maker.serialized("use_chain_priority_per_wave", booleanListSerializer, default = emptyList()),
        allWaves = maker.bool("use_chain_priority"),
    )
    val chainPriority = maker.serialized(
        "chain_priority",
        serializer = object : Serializer<ChainPriorityPerWave> {
            override fun deserialize(serialized: String): ChainPriorityPerWave = ChainPriorityPerWave.of(serialized)

            override fun serialize(value: ChainPriorityPerWave) = value.toString()
        },
        default = ChainPriorityPerWave.default,
    )

    private val defaultSpamConfig = (1..6).map { ServantSpamConfig() }

    val spam = maker.serialized(
        "spam_x",
        serializer = object : Serializer<List<ServantSpamConfig>> {
            override fun deserialize(serialized: String): List<ServantSpamConfig> {
                val primary = try {
                    spamJson.decodeFromString<List<ServantSpamConfig>>(serialized)
                } catch (e: SerializationException) {
                    return defaultSpamConfig
                }

                // Check if data looks like old format: all spam fields are None AND the
                // serialized string uses old single-character field names ("a":[...)
                val allNone = primary.all { servant ->
                    servant.skills.all { it.spam == SpamEnum.None } && servant.np.spam == SpamEnum.None
                }
                if (allNone && "\"a\":[" in serialized) {
                    try {
                        val old = spamJson.decodeFromString<List<OldServantSpamConfig>>(serialized)
                        return old.map { o ->
                            ServantSpamConfig(
                                skills = o.skills.map { s ->
                                    SkillSpamConfig(waves = s.waves, spam = s.spam, target = s.target)
                                },
                                np = NpSpamConfig(waves = o.np.waves, spam = o.np.spam),
                            )
                        }
                    } catch (e: SerializationException) {
                        // secondary decode failed; fall through to return primary
                    }
                }

                return primary
            }

            override fun serialize(value: List<ServantSpamConfig>) = spamJson.encodeToString(value)
        },
        defaultSpamConfig,
    )

    val party = maker.stringAsInt("autoskill_party", -1)
    val materials = maker.stringSet("battle_config_mat").map(
        defaultValue = emptySet(),
        convert = {
            it
                .mapNotNull { mat ->
                    try {
                        enumValueOf<MaterialEnum>(mat)
                    } catch (e: Exception) {
                        null
                    }
                }
                .toSet()
        },
        reverse = {
            it
                .map { m -> m.name }
                .toSet()
        },
    )

    sealed class Server {
        class Set(val server: GameServer) : Server()
        object NotSet : Server()

        fun asGameServer() = when (this) {
            NotSet -> null
            is Set -> server
        }
    }

    val server = maker.serialized(
        "battle_config_server",
        serializer = object : Serializer<Server> {
            override fun deserialize(serialized: String) = try {
                GameServers.deserialize(serialized)?.let { Server.Set(it) } ?: Server.NotSet
            } catch (e: Exception) {
                Server.NotSet
            }

            override fun serialize(value: Server) = when (value) {
                Server.NotSet -> ""
                is Server.Set -> value.server.serialize()
            }
        },
        default = Server.NotSet,
    )

    val support = SupportPrefsCore(maker)

    val autoChooseTarget = maker.bool("auto_choose_target")

    val addRaidTurnDelay = maker.bool("add_raid_delay")

    val raidTurnDelaySeconds = maker.stringAsInt("raid_delay_seconds", 3)

    val autoDetectRaidMode = maker.bool("auto_detect_raid_mode", default = true)

    val raidModeMaxSpeed = maker.bool("raid_mode_max_speed", default = true)

    val useAiCardPicker = maker.bool("use_ai_card_picker")

    val servantNameA = maker.string("servant_name_a")
    val servantNameB = maker.string("servant_name_b")
    val servantNameC = maker.string("servant_name_c")

    val maxWaves = maker.int("max_waves", 3)

    val skipBattleIntro = maker.bool("skip_battle_intro", true)

    val dpsNpLast = maker.bool("dps_np_last", false)

    val startWave = maker.int("start_wave", 0)
    val startTurn = maker.int("start_turn", 0)
}
