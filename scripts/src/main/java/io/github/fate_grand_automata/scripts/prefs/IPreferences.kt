package io.github.fate_grand_automata.scripts.prefs

import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.ScriptModeEnum
import io.github.lib_automata.PlatformPrefs
import kotlin.time.Duration

interface IPreferences {
    var scriptMode: ScriptModeEnum
    var gameServer: GameServer
    val battleConfigs: List<IBattleConfig>
    var showGameServers: List<GameServer>
    var selectedServerConfigPref: IPerServerConfigPrefs
    var selectedBattleConfig: IBattleConfig
    val storySkip: Boolean
    val withdrawEnabled: Boolean

    /** App version string (e.g. "v3094-ex.9.5.5") — provided by PreferencesImpl from BuildConfig. */
    val appVersion: String get() = ""
    val stopOnCEGet: Boolean
    val stopOnFirstClearRewards: Boolean
    val stopOnBondLevelUp: Boolean

    val autoSendFriendRequest: Boolean

    val useRootForScreenshots: Boolean
    val useShizuku: Boolean
    val recordScreen: Boolean
    val skillDelay: Duration
    val masterSkillDelay: Duration
    val screenshotDrops: Boolean
    val screenshotDropsUnmodified: Boolean
    val screenshotBond: Boolean

    /** Debug Capture Mode: saves a per-turn screenshot + JSON sidecar to the debug/ folder. */
    val debugCapture: Boolean
    var hidePlayButton: Boolean
    val hideSQInAPResources: Boolean

    var maxGoldEmberStackSize: Int
    var maxGoldEmberTotalCount: Int
    var stopAfterThisRun: Boolean
    val skipServantFaceCardCheck: Boolean
    val treatSupportLikeOwnServant: Boolean

    var shouldLimitFP: Boolean
    var limitFP: Int
    var receiveEmbersWhenGiftBoxFull: Boolean

    /** Gift box item type filter — which ember grades to collect (all true by default). */
    val giftBoxCollectGoldXP: Boolean
    val giftBoxCollectSilverXP: Boolean
    val giftBoxCollectGold5StarXP: Boolean

    /** Lottery long-press spin. When true, hold the spin button instead of 20 taps. */
    val lotteryUseLongPress: Boolean
    val lotteryLongPressDurationMs: Int

    /** Lottery → Gift Box automatic loop. */
    var lotteryLoopToGiftBox: Boolean

    /** Server clock widget visibility on Home screen. */
    val showServerClock: Boolean

    /** Auto backup settings. */
    val autoBackupEnabled: Boolean
    val autoBackupIntervalDays: Int
    var autoBackupLastRun: Long
    var autoBackupFolderUri: String

    val stageCounterSimilarity: Double
    val stageCounterNew: Boolean
    val waitBeforeTurn: Duration
    val waitBeforeCards: Duration
    val waitAfterOrderChange: Duration
    val servantDetailsWait: Duration

    val npCardDetectionSimilarity: Double
    val npCardTypeSimilarity: Double

    val support: ISupportPreferencesCommon
    var supportImageDownloadUrl: String
    var githubPatToken: String
    var githubGistId: String
    var lastBackupTimestamp: Long
    val platformPrefs: PlatformPrefs
    val gestures: IGesturesPreferences

    var ceBombTargetRarity: Int
    val ceBomb: ICEBombPreferences

    /** Template overrides: map of image filename → server simple name (e.g. "En", "Jp"). */
    val templateOverrides: Map<String, String>

    val tapDuringNpAnimation: Boolean

    val manualRecoveryOnScriptFailure: Boolean

    /** Stuck-screen watchdog: whether self-recovery is attempted when no screen matches. */
    val enableStuckDetection: Boolean

    /** Stuck-screen watchdog: unmatched main-loop iterations before recovery is attempted. */
    val stuckDetectionThreshold: Int

    /**
     * Master toggle for all EX/AI features. When false (the default), Battle and Card run
     * the exact upstream FGA code paths — no AI, no cooldown tracking, no NP gauge reads,
     * no chain priority overrides, no dpsNpLast reordering. When true, all EX features are
     * active as configured by their individual settings.
     */
    val useExFeatures: Boolean

    val useAiSkillFallback: Boolean

    val useAiAutoMode: Boolean

    val useAiAssistMode: Boolean

    val useSpamV2: Boolean

    /** When true, turns with no preset moves spam available skills to the DPS and fire charged NPs.
     *  Default false — unconfigured turns are skill-less (upstream behaviour). */
    val useExOffFallback: Boolean get() = false

    /**
     * HP fill threshold (0–100) above which the Danger spam mode fires even without a Danger icon.
     * Default 60: fires on enemies that are clearly still dangerous (> 60% HP remaining).
     * EX features only — ignored when [useExFeatures] is false.
     */
    val dangerHpThreshold: Int

    /** Auto-use the Teapot (Mana Prism Tea) AP-restore dialog when it appears mid-battle. */
    val autoUseTeapot: Boolean

    /** Auto-use the Storm Pod (Storm Order) AP-restore dialog when it appears mid-battle. */
    val autoUseStormPod: Boolean

    val llm: ILlmPreferences

    val servant: IServantEnhancementPreferences

    val appendUpgrade: IAppendUpgradePreferences

    fun getPerServerConfigPref(server: GameServer): IPerServerConfigPrefs

    fun addPerServerConfigPref(server: GameServer): IPerServerConfigPrefs

    fun forBattleConfig(id: String): IBattleConfig
    fun addBattleConfig(id: String): IBattleConfig
    fun removeBattleConfig(id: String)

    /**
     * Drops the in-memory battle-config caches, so the next [forBattleConfig] call rebuilds
     * them from the backing SharedPreferences. Call after writing configs through the raw
     * pref maps, as a Gist restore does.
     */
    fun clearBattleConfigCaches()
    fun isOnboardingRequired(): Boolean
    fun completedOnboarding()

    fun updateCompletedRuns(runs: Int)
    fun resetCompletedRuns()

    /**
     * Set by [PreferredSupportSelection] when a preferred support servant is found and the
     * servant's [ISupportPreferences.supportOverrideScript] is non-empty. The override replaces
     * the battle config's AutoSkill command string for the entire run. Cleared at run start.
     * Not persisted — lives only for the duration of the current script session.
     */
    var pendingScriptOverride: String?
}

val IPreferences.wantsMediaProjectionToken get() = !useRootForScreenshots && !useShizuku
