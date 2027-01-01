package io.github.fate_grand_automata.prefs.core

import android.content.Context
import com.fredporciuncula.flow.preferences.Serializer
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.enums.ScriptModeEnum
import io.github.lib_automata.Location
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PrefsCore @Inject constructor(maker: PrefMaker, @param:ApplicationContext val context: Context) {
    companion object {
        const val GAME_SERVER_AUTO_DETECT = "auto_detect"

        // increase for each changed Onboarding screen
        const val CURRENT_ONBOARDING_VERSION = 2
    }

    val onboardingCompletedVersion = maker.int("onboarding_completed_version")

    val scriptMode = maker.enum("script_mode", ScriptModeEnum.Battle)

    val gameServerRaw = maker.string(
        "game_server",
        GAME_SERVER_AUTO_DETECT,
    )

    val battleConfigList = maker.stringSet("autoskill_list")

    /**
     * Incremented whenever a one-time migration step completes. Steps check against this value
     * to avoid re-running. Current value 1 = JSON file migration done.
     */
    val migrationVersion = maker.int("migration_version", 0)

    val storySkip = maker.bool("story_skip")
    val withdrawEnabled = maker.bool("withdraw_enabled")

    val stopOnCEGet = maker.bool("stop_on_ce_get")
    val stopOnFirstClearRewards = maker.bool("stop_on_first_clear_rewards")
    val stopOnBondLevelUp = maker.bool("stop_on_bond_level_up")
    val autoSendFriendRequest = maker.bool("auto_send_friend_request")

    val useRootForScreenshots = maker.bool("use_root_screenshot")
    val useShizuku = maker.bool("use_shizuku")
    val recordScreen = maker.bool("record_screen")
    val screenshotDrops = maker.bool("screenshot_drops")
    val screenshotDropsUnmodified = maker.bool("screenshot_drops_unmodified")
    val screenshotBond = maker.bool("screenshot_bond")
    val debugCapture = maker.bool("debug_capture", false)
    val hidePlayButton = maker.bool("hide_play_button")
    val debugMode = maker.bool("debug_mode")
    val autoStartService = maker.bool("auto_start_service")
    val checkForUpdates = maker.bool("check_for_updates", true)

    val hideSQInAPResources = maker.bool("hide_sq_in_ap_resources", true)

    val shouldLimitFP = maker.bool("should_fp_limit")
    val limitFP = maker.int("fp_limit", 1)
    val receiveEmbersWhenGiftBoxFull = maker.bool("receive_embers_when_gift_box_full")

    /** Gift box item type filter — which ember grades to collect (all true by default). */
    val giftBoxCollectGoldXP = maker.bool("gift_box_collect_gold_xp", true)
    val giftBoxCollectSilverXP = maker.bool("gift_box_collect_silver_xp", true)
    val giftBoxCollectGold5StarXP = maker.bool("gift_box_collect_gold_5star_xp", true)

    /** Lottery long-press spin option. When true, hold the spin button instead of 20 taps. */
    val lotteryUseLongPress = maker.bool("lottery_use_long_press", false)
    val lotteryLongPressDurationMs = maker.int("lottery_long_press_duration_ms", 2000)

    /** Lottery → Gift Box automatic loop — when present box fills, collect and resume lottery. */
    val lotteryLoopToGiftBox = maker.bool("lottery_loop_to_gift_box", false)

    /** Server clock on Home screen. */
    val showServerClock = maker.bool("show_server_clock", true)

    /** Auto backup — scheduled local zip of all configs to a user-chosen folder. */
    val autoBackupEnabled = maker.bool("auto_backup_enabled", false)
    val autoBackupIntervalDays = maker.int("auto_backup_interval_days", 1)
    val autoBackupLastRun = maker.stringAsLong("auto_backup_last_run", 0L)
    val autoBackupFolderUri = maker.string("auto_backup_folder_uri", "")

    val supportSwipesPerUpdate = maker.int("support_swipes_per_update_x", 10)
    val supportMaxUpdates = maker.int("support_max_updates_x", 20)

    val minSimilarity = maker.int("min_similarity", 80)
    val mlbSimilarity = maker.int("mlb_similarity", 70)
    val stageCounterSimilarity = maker.int("stage_counter_similarity", 85)
    val npCardTypeSimilarity = maker.int("card_type_similarity", 50)
    val npCardDetectionSimilarity = maker.int("np_card_detection_similarity", 80)
    val stageCounterNew = maker.bool("stage_counter_new")

    val skillDelay = maker.int("skill_delay", 500)
    val masterSkillDelay = maker.int("master_skill_delay", 1500)
    val waitMultiplier = maker.int("wait_multiplier", 100)
    val waitBeforeTurn = maker.int("wait_before_turn", 500)
    val waitBeforeCards = maker.int("wait_before_cards", 2000)
    val waitAfterOrderChange = maker.int("wait_after_order_change", 1000)
    val servantDetailsWait = maker.int("servant_details_wait", 250)

    val clickWaitTime = maker.int("click_wait_time", 300)
    val clickDuration = maker.int("click_duration", 50)
    val clickDelay = maker.int("click_delay", 10)

    val swipeWaitTime = maker.int("swipe_wait_time", 700)
    val swipeDuration = maker.int("swipe_duration", 300)
    val swipeMultiplier = maker.int("swipe_multiplier", 100)

    val maxGoldEmberSetSize = maker.int("max_gold_ember_set_size", 1)
    val maxGoldEmberTotalCount = maker.int("max_gold_ember_total_count", 100)

    val ceBombTargetRarity = maker.int("ce_bomb_target_rarity", 1)
    val ceBombFodderRarities = maker.stringSet("ce_bomb_fodder_rarities")
    val ceBombSkipAutoLock = maker.bool("ce_bomb_skip_auto_lock", default = false)
    val ceBombSkipSortSetup = maker.bool("ce_bomb_skip_sort_setup", default = false)
    val ceBombSkipFilterSetup = maker.bool("ce_bomb_skip_filter_setup", default = false)

    // Template overrides: JSON string encoding Map<filename, GameServer.simple>
    val templateOverrides = maker.string("template_overrides", default = "{}")

    // GitHub repo backup
    val githubBackupAccount = maker.string("github_backup_account", default = "")
    val githubBackupRepo = maker.string("github_backup_repo", default = "")

    // Token stored as a plain string pref; warn in UI that it is stored locally
    // Do NOT log or print the token anywhere
    val githubBackupToken = maker.string("github_backup_token", default = "")
    val githubBackupLastSync = maker.stringAsLong("github_backup_last_sync", 0L)

    val stopAfterThisRun = maker.bool("stop_after_this_run")
    val skipServantFaceCardCheck = maker.bool("skip_servant_face_card_check")
    val treatSupportLikeOwnServant = maker.bool("treat_support_like_own_servant")
    val tapDuringNpAnimation = maker.bool("tap_during_np_animation", true)

    val manualRecoveryOnScriptFailure = maker.bool("manual_recovery_on_script_failure")

    // Stuck-screen watchdog: recover from screens the main loop has no handler for.
    val enableStuckDetection = maker.bool("enable_stuck_detection", true)
    val stuckDetectionThreshold = maker.int("stuck_detection_threshold", 10)

    val useExFeatures = maker.bool("use_ex_features", false)

    val useAiSkillFallback = maker.bool("use_ai_skill_fallback")

    val useAiAutoMode = maker.bool("use_ai_auto_mode", false)

    // Default false — AI assist must be explicitly enabled by the user.
    // When false and EX is on, the preset runs but no AI gap-fill runs after it.
    val useAiAssistMode = maker.bool("use_ai_assist_mode", false)

    val useSpamV2 = maker.bool("use_spam_v2", false)

    // Default false — the EX-off fallback (skill spam on unconfigured turns) must be
    // explicitly enabled. When false, turns with no preset moves are skill-less (upstream
    // behaviour). When true, available skills are spammed to the DPS on unconfigured turns.
    val useExOffFallback = maker.bool("use_ex_off_fallback", false)

    /** HP fill threshold (0–100) for Danger mode — fires when any enemy HP fill exceeds this value. Default 60. */
    val dangerHpThreshold = maker.int("danger_hp_threshold", 60)

    // Mid-battle AP-restore dialog handlers — true = auto-use, false = auto-dismiss.
    val autoUseTeapot = maker.bool("auto_use_teapot", default = true)
    val autoUseStormPod = maker.bool("auto_use_storm_pod", default = true)

    // Multi-provider LLM keys — priority: OpenRouter first, Gemini second, Groq fallback.
    // OpenRouter free tier: https://openrouter.ai (no daily limit on :free models)
    // Gemini: https://aistudio.google.com (free tier, AQ. key format since May 2026)
    // Groq free tier: https://console.groq.com (1,000 req/day on most models)
    // Keys default to empty — user must supply their own keys in Settings → AI / LLM.
    // Never commit real credentials here; they will be scraped and revoked on a public repo.
    val llmOpenRouterKey = maker.string("llm_openrouter_key", default = "")
    val llmGeminiKey = maker.string("llm_gemini_key", default = "")
    val llmGroqKey = maker.string("llm_groq_key", default = "")

    // Custom local LLM (Ollama / LM Studio / Jan)
    val llmCustomUrl = maker.string("llm_custom_url", default = "")
    val llmCustomModel = maker.string("llm_custom_model", default = "")
    val llmCustomKey = maker.string("llm_custom_key", default = "")

    // Laplace (Chaldea) integration — base URL for the quest/team-comp API.
    // Full implementation requires Laplace API documentation; LaplaceService is a stub for now.
    val laplaceBaseUrl = maker.string("laplace_base_url", default = "https://laplace.chaldea.center/api/")

    val playBtnLocation = maker.serialized(
        "play_btn_location",
        serializer = object : Serializer<Location> {
            override fun deserialize(serialized: String) = try {
                val split = serialized.split(',')

                Location(split[0].toInt(), split[1].toInt())
            } catch (e: Exception) {
                Location()
            }

            override fun serialize(value: Location) = "${value.x},${value.y}"
        },
        default = Location(),
    )

    val gameAreaMode = maker.enum("game_area_mode", GameAreaMode.Default)
    val gameOffsetLeft = maker.int("game_offset_left", 0)
    val gameOffsetTop = maker.int("game_offset_top", 0)
    val gameOffsetRight = maker.int("game_offset_right", 0)
    val gameOffsetBottom = maker.int("game_offset_bottom", 0)

    val dirRoot = maker.string("dir_root")
    val supportImagesExtractedVersion = maker.int("support_images_extracted_version")
    val supportImageDownloadUrl = maker.string("support_image_download_url", default = "")

    // GitHub Gist backup of the battle configs: the PAT authorizes gist create/read/write,
    // the gist id switches the backup from POST (create) to PATCH (update) after the first run.
    val githubPatToken = maker.string("github_pat_token", default = "")
    val githubGistId = maker.string("github_gist_id", default = "")
    val lastBackupTimestamp = maker.stringAsLong("last_backup_timestamp")

    var showGameServer = maker.serialized(
        key = "show_game_server",
        default = listOf(GameServers.default),
        serializer = object : Serializer<List<GameServer>> {
            private val separator = ","
            override fun deserialize(serialized: String): List<GameServer> {
                val values = serialized.split(separator)
                return values.mapNotNull { GameServers.deserialize(it) }
            }

            override fun serialize(value: List<GameServer>): String = value.joinToString(separator)
        },
    )

    private val battleConfigMap = mutableMapOf<String, BattleConfigCore>()

    fun forBattleConfig(id: String): BattleConfigCore = battleConfigMap.getOrPut(id) {
        BattleConfigCore(
            id,
            context,
        )
    }

    fun removeBattleConfig(id: String) = battleConfigMap.remove(id)

    fun clearBattleConfigCaches() = battleConfigMap.clear()

    private val perServerConfigPrefsMap = mutableMapOf<String, PerServerConfigPrefsCore>()

    fun forPerServerConfigPrefs(gameServer: GameServer): PerServerConfigPrefsCore =
        perServerConfigPrefsMap.getOrPut(gameServer.simple) {
            PerServerConfigPrefsCore(
                gameServer,
                context,
            )
        }

    val servantEnhancement = ServantEnhancementPrefsCore(maker)
    val appendUpgrade = AppendUpgradePrefsCore(maker)
    val grail = GrailPrefsCore(maker)
}
