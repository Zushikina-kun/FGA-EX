package io.github.fate_grand_automata.prefs

import io.github.fate_grand_automata.prefs.core.CompletedRunsHolder
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.prefs.core.map
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.scripts.prefs.IAppendUpgradePreferences
import io.github.fate_grand_automata.scripts.prefs.IBattleConfig
import io.github.fate_grand_automata.scripts.prefs.ICEBombPreferences
import io.github.fate_grand_automata.scripts.prefs.IGesturesPreferences
import io.github.fate_grand_automata.scripts.prefs.ILlmPreferences
import io.github.fate_grand_automata.scripts.prefs.IPerServerConfigPrefs
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.scripts.prefs.IServantEnhancementPreferences
import io.github.fate_grand_automata.scripts.prefs.ISupportPreferencesCommon
import io.github.lib_automata.PlatformPrefs
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

class PreferencesImpl @Inject constructor(val prefs: PrefsCore, private val completedRunsHolder: CompletedRunsHolder) :
    IPreferences {

    // Set by the app module after construction via setAppVersion() so the prefs module
    // doesn't need a direct dependency on BuildConfig.
    private var _appVersion: String = ""
    override val appVersion: String get() = _appVersion
    fun setAppVersion(version: String) {
        _appVersion = version
    }

    /**
     * Optional file-level storage adapter. When set (by the app module after the storage root
     * is ready) [battleConfigs] derives its list from the configs directory, [addBattleConfig]
     * creates a JSON file, and [removeBattleConfig] deletes it. When null the legacy
     * SharedPreferences-only path is used throughout.
     */
    var configStorage: IBattleConfigStorage? = null

    override var scriptMode by prefs.scriptMode

    override var gameServer = GameServers.default

    private var battleConfigList by prefs.battleConfigList

    override val battleConfigs: List<IBattleConfig>
        get() {
            // An empty SAF listing must not mask the SharedPreferences config list: the
            // configs/ directory can exist but be empty (user-cleared or a sync tool emptied
            // it) while every config still lives intact in SharedPreferences. Use the SAF
            // listing only when it has at least one entry; otherwise fall back to prefs.
            val safIds = configStorage?.listConfigIds()?.takeIf { it.isNotEmpty() }
            return (safIds ?: battleConfigList)
                .map { forBattleConfig(it) }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }

    override var showGameServers: List<GameServer> by prefs.showGameServer

    private var lastPerServerConfigPref: IPerServerConfigPrefs? = null

    override var selectedServerConfigPref: IPerServerConfigPrefs
        get() {
            val serverPrefConfig = lastPerServerConfigPref
                ?.takeIf { it.server.simple == gameServer.simple }
                ?: getPerServerConfigPref(gameServer)
            lastPerServerConfigPref = serverPrefConfig
            return serverPrefConfig
        }
        set(value) {
            lastPerServerConfigPref = value
        }

    private var lastConfig: IBattleConfig? = null

    override var selectedBattleConfig: IBattleConfig
        get() {
            val config = lastConfig.let {
                val currentSelectedKey = selectedServerConfigPref.selectedAutoSkillKey

                if (it != null && it.id == currentSelectedKey) {
                    it
                } else {
                    forBattleConfig(currentSelectedKey)
                }
            }

            lastConfig = config
            return config
        }
        set(value) {
            lastConfig = value
            selectedServerConfigPref.selectedAutoSkillKey = value.id
        }

    override val storySkip by prefs.storySkip

    override val withdrawEnabled by prefs.withdrawEnabled

    override val stopOnCEGet by prefs.stopOnCEGet

    override val stopOnFirstClearRewards by prefs.stopOnFirstClearRewards

    override val stopOnBondLevelUp by prefs.stopOnBondLevelUp

    override val autoSendFriendRequest by prefs.autoSendFriendRequest

    override val useRootForScreenshots by prefs.useRootForScreenshots
    override val useShizuku by prefs.useShizuku

    override val recordScreen by prefs.recordScreen

    override val skillDelay by prefs.skillDelay.map { it.milliseconds }

    override val masterSkillDelay by prefs.masterSkillDelay.map { it.milliseconds }

    override val screenshotDrops by prefs.screenshotDrops

    override val screenshotDropsUnmodified by prefs.screenshotDropsUnmodified

    override val screenshotBond by prefs.screenshotBond

    override val debugCapture: Boolean get() = prefs.debugCapture.get()

    override var hidePlayButton by prefs.hidePlayButton

    override val hideSQInAPResources by prefs.hideSQInAPResources

    override val stageCounterSimilarity by prefs.stageCounterSimilarity.map { it / 100.0 }

    override val stageCounterNew by prefs.stageCounterNew

    override val waitBeforeTurn by prefs.waitBeforeTurn.map { it.milliseconds }

    override val waitBeforeCards by prefs.waitBeforeCards.map { it.milliseconds }

    override val waitAfterOrderChange by prefs.waitAfterOrderChange.map { it.milliseconds }

    override val servantDetailsWait by prefs.servantDetailsWait.map { it.milliseconds }

    override val npCardDetectionSimilarity by prefs.npCardDetectionSimilarity.map { it / 100.0 }

    override val npCardTypeSimilarity by prefs.npCardTypeSimilarity.map { it / 100.0 }

    override var maxGoldEmberStackSize by prefs.maxGoldEmberSetSize

    override var maxGoldEmberTotalCount by prefs.maxGoldEmberTotalCount

    override var ceBombTargetRarity by prefs.ceBombTargetRarity

    override val ceBomb: ICEBombPreferences = CEBombPrefs(prefs)

    // Cached at startup / cache-clear; refreshed by refreshTemplateOverrides()
    private var _templateOverrides: Map<String, String> = emptyMap()
    override val templateOverrides: Map<String, String> get() = _templateOverrides

    fun refreshTemplateOverrides() {
        _templateOverrides = try {
            val json = org.json.JSONObject(prefs.templateOverrides.get())
            buildMap {
                for (key in json.keys()) {
                    put(key, json.getString(key))
                }
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    init {
        refreshTemplateOverrides()
    }

    override val tapDuringNpAnimation by prefs.tapDuringNpAnimation

    override val manualRecoveryOnScriptFailure by prefs.manualRecoveryOnScriptFailure

    override val enableStuckDetection: Boolean get() = prefs.enableStuckDetection.get()

    override val stuckDetectionThreshold: Int get() = prefs.stuckDetectionThreshold.get()

    override val useExFeatures: Boolean get() = prefs.useExFeatures.get()

    override val useAiSkillFallback: Boolean get() = prefs.useAiSkillFallback.get()

    override val useAiAutoMode: Boolean get() = prefs.useAiAutoMode.get()

    override val useAiAssistMode: Boolean get() = prefs.useAiAssistMode.get()

    override val useSpamV2: Boolean get() = prefs.useSpamV2.get()

    override val useExOffFallback: Boolean get() = prefs.useExOffFallback.get()

    override val dangerHpThreshold: Int get() = prefs.dangerHpThreshold.get()

    override val autoUseTeapot: Boolean get() = prefs.autoUseTeapot.get()
    override val autoUseStormPod: Boolean get() = prefs.autoUseStormPod.get()

    override val llm = object : ILlmPreferences {
        override val llmOpenRouterKey by prefs.llmOpenRouterKey
        override val llmGeminiKey by prefs.llmGeminiKey
        override val llmGroqKey by prefs.llmGroqKey
        override val llmCustomUrl by prefs.llmCustomUrl
        override val llmCustomModel by prefs.llmCustomModel
        override val llmCustomKey by prefs.llmCustomKey
        override val laplaceBaseUrl by prefs.laplaceBaseUrl
    }

    override var stopAfterThisRun by prefs.stopAfterThisRun

    override var skipServantFaceCardCheck by prefs.skipServantFaceCardCheck

    override var treatSupportLikeOwnServant by prefs.treatSupportLikeOwnServant

    override var shouldLimitFP by prefs.shouldLimitFP
    override var limitFP by prefs.limitFP

    override var receiveEmbersWhenGiftBoxFull by prefs.receiveEmbersWhenGiftBoxFull

    override val giftBoxCollectGoldXP get() = prefs.giftBoxCollectGoldXP.get()
    override val giftBoxCollectSilverXP get() = prefs.giftBoxCollectSilverXP.get()
    override val giftBoxCollectGold5StarXP get() = prefs.giftBoxCollectGold5StarXP.get()

    override val lotteryUseLongPress get() = prefs.lotteryUseLongPress.get()
    override val lotteryLongPressDurationMs get() = prefs.lotteryLongPressDurationMs.get()

    override var lotteryLoopToGiftBox: Boolean
        get() = prefs.lotteryLoopToGiftBox.get()
        set(value) {
            prefs.lotteryLoopToGiftBox.set(value)
        }
    override val showServerClock get() = prefs.showServerClock.get()

    override val autoBackupEnabled get() = prefs.autoBackupEnabled.get()
    override val autoBackupIntervalDays get() = prefs.autoBackupIntervalDays.get()
    override var autoBackupLastRun: Long
        get() = prefs.autoBackupLastRun.get()
        set(value) {
            prefs.autoBackupLastRun.set(value)
        }
    override var autoBackupFolderUri: String
        get() = prefs.autoBackupFolderUri.get()
        set(value) {
            prefs.autoBackupFolderUri.set(value)
        }

    private val autoSkillMap = mutableMapOf<String, IBattleConfig>()

    override val servant: IServantEnhancementPreferences =
        ServantEnhancementPrefs(prefs.servantEnhancement, prefs)

    override val appendUpgrade: IAppendUpgradePreferences = object : IAppendUpgradePreferences {
        override val shouldUnlock: List<Boolean>
            get() = listOf(
                prefs.appendUpgrade.shouldUnlock1.get(),
                prefs.appendUpgrade.shouldUnlock2.get(),
                prefs.appendUpgrade.shouldUnlock3.get(),
                prefs.appendUpgrade.shouldUnlock4.get(),
                prefs.appendUpgrade.shouldUnlock5.get(),
            )
        override val upgradeTarget: List<Int>
            get() = listOf(
                prefs.appendUpgrade.upgradeTarget1.get(),
                prefs.appendUpgrade.upgradeTarget2.get(),
                prefs.appendUpgrade.upgradeTarget3.get(),
                prefs.appendUpgrade.upgradeTarget4.get(),
                prefs.appendUpgrade.upgradeTarget5.get(),
            )
    }

    /*
     * Synchronized like adding and removing configs, since imports run on a background thread
     * while the editor removes unnamed configs on the main thread.
     */
    @Synchronized
    override fun forBattleConfig(id: String): IBattleConfig = autoSkillMap.getOrPut(id) {
        BattleConfig(
            id,
            prefs,
        )
    }

    @Synchronized
    override fun addBattleConfig(id: String): IBattleConfig {
        battleConfigList = battleConfigList
            .toMutableSet()
            .apply { add(id) }

        configStorage?.createConfig(id)

        return forBattleConfig(id)
    }

    @Synchronized
    override fun removeBattleConfig(id: String) {
        configStorage?.deleteConfig(id)
        prefs.context.deleteSharedPreferences(id)
        autoSkillMap.remove(id)
        prefs.removeBattleConfig(id)

        battleConfigList = battleConfigList
            .toMutableSet()
            .apply { remove(id) }

        serverPrefsMap.values.forEach {
            if (it.selectedAutoSkillKey == id) {
                it.selectedAutoSkillKey = ""
            }
        }
    }

    override fun clearBattleConfigCaches() {
        autoSkillMap.clear()
        lastConfig = null
        prefs.clearBattleConfigCaches()
    }

    private val serverPrefsMap = mutableMapOf<String, IPerServerConfigPrefs>()

    override fun getPerServerConfigPref(server: GameServer): IPerServerConfigPrefs =
        serverPrefsMap.getOrPut(server.simple) {
            PerServerConfigPrefs(
                GameServers.deserialize(server.simple)!!,
                prefs,
            )
        }

    override fun addPerServerConfigPref(server: GameServer): IPerServerConfigPrefs = getPerServerConfigPref(server)

    override fun isOnboardingRequired(): Boolean =
        prefs.onboardingCompletedVersion.get() < PrefsCore.CURRENT_ONBOARDING_VERSION

    override fun completedOnboarding() = prefs.onboardingCompletedVersion.set(PrefsCore.CURRENT_ONBOARDING_VERSION)

    override fun updateCompletedRuns(runs: Int) {
        completedRunsHolder.update(runs)
    }

    override fun resetCompletedRuns() {
        completedRunsHolder.reset()
    }

    override var pendingScriptOverride: String? = null

    override val support = object :
        ISupportPreferencesCommon {
        override val mlbSimilarity by prefs.mlbSimilarity.map { it / 100.0 }

        override val swipesPerUpdate by prefs.supportSwipesPerUpdate

        override val maxUpdates by prefs.supportMaxUpdates
    }

    override var supportImageDownloadUrl by prefs.supportImageDownloadUrl

    override var githubPatToken by prefs.githubPatToken

    override var githubGistId by prefs.githubGistId

    override var lastBackupTimestamp by prefs.lastBackupTimestamp

    override val platformPrefs = object : PlatformPrefs {
        override val debugMode by prefs.debugMode

        override val minSimilarity by prefs.minSimilarity.map { it / 100.0 }

        override val waitMultiplier by prefs.waitMultiplier
            .map { it / 100.0 }

        override val swipeMultiplier by prefs.swipeMultiplier
            .map { it / 100.0 }
    }

    override val gestures = object :
        IGesturesPreferences {
        override val clickWaitTime by prefs.clickWaitTime
            .map { it.milliseconds }

        override val clickDuration by prefs.clickDuration
            .map { it.milliseconds }

        override val clickDelay by prefs.clickDelay.map { it.milliseconds }

        override val swipeWaitTime by prefs.swipeWaitTime
            .map { it.milliseconds }

        override val swipeDuration by prefs.swipeDuration
            .map { it.milliseconds }
    }
}
