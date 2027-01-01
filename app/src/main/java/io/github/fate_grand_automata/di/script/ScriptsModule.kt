package io.github.fate_grand_automata.di.script

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.fate_grand_automata.accessibility.AccessibilityGestures
import io.github.fate_grand_automata.calibration.CalibrationData
import io.github.fate_grand_automata.calibration.NpGaugeCalibrationImpl
import io.github.fate_grand_automata.imaging.TesseractOcrService
import io.github.fate_grand_automata.learning.ConfigLearningService
import io.github.fate_grand_automata.llm.AiCardPicker
import io.github.fate_grand_automata.llm.AiTurnPlanner
import io.github.fate_grand_automata.llm.FgoKnowledgeBase
import io.github.fate_grand_automata.llm.LlmClient
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.AiTurnPlannerHolder
import io.github.fate_grand_automata.scripts.FgoAutomataApi
import io.github.fate_grand_automata.scripts.FgoGameAreaManager
import io.github.fate_grand_automata.scripts.IAiTurnPlanner
import io.github.fate_grand_automata.scripts.ICardPicker
import io.github.fate_grand_automata.scripts.IFgoAutomataApi
import io.github.fate_grand_automata.scripts.INpGaugeCalibration
import io.github.fate_grand_automata.scripts.ISessionContext
import io.github.fate_grand_automata.scripts.ISessionHints
import io.github.fate_grand_automata.scripts.enums.BraveChainEnum
import io.github.fate_grand_automata.scripts.locations.IScriptAreaTransforms
import io.github.fate_grand_automata.scripts.locations.ScriptAreaTransforms
import io.github.fate_grand_automata.scripts.models.FieldSlot
import io.github.fate_grand_automata.scripts.models.ParsedCard
import io.github.fate_grand_automata.scripts.modules.RealSupportScreen
import io.github.fate_grand_automata.scripts.modules.SupportScreen
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.shizuku.ShizukuGestures
import io.github.fate_grand_automata.util.SessionContextImpl
import io.github.fate_grand_automata.util.SessionHintsManager
import io.github.lib_automata.GameAreaManager
import io.github.lib_automata.GestureService
import io.github.lib_automata.OcrService
import io.github.lib_automata.PlatformImpl
import io.github.lib_automata.Scale
import io.github.lib_automata.dagger.ScriptScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import javax.inject.Provider

@Module
@InstallIn(ScriptComponent::class)
abstract class ScriptsModule {
    companion object {
        /**
         * Pure gating logic, extracted for testability (no Android/Hilt deps).
         * Tests can call these directly without constructing a Hilt component.
         */
        @ScriptScope
        @Provides
        fun provideNpGaugeCalibration(
            @ApplicationContext context: Context,
            scale: Scale,
            gameAreaManager: GameAreaManager,
        ): INpGaugeCalibration = NpGaugeCalibrationImpl(
            data = CalibrationData.load(context),
            scale = scale,
            gameAreaManager = gameAreaManager,
        )

        @ScriptScope
        @Provides
        fun provideGameAreaManager(platformImpl: PlatformImpl): GameAreaManager = FgoGameAreaManager(
            gameSizeWithBorders = platformImpl.windowRegion.size,
            offset = { platformImpl.windowRegion.location },
        )

        @ScriptScope
        @Provides
        fun provideGestures(
            prefsCore: PrefsCore,
            accessibilityGestures: Provider<AccessibilityGestures>,
            shizukuGestures: Provider<ShizukuGestures>,
        ): GestureService = if (prefsCore.useShizuku.get()) shizukuGestures.get() else accessibilityGestures.get()

        @ScriptScope
        @Provides
        fun provideCardPicker(
            prefs: IPreferences,
            knowledgeBase: FgoKnowledgeBase,
            configLearningService: ConfigLearningService,
        ): ICardPicker {
            val llmPrefs = prefs.llm
            val hasKey = ScriptsModuleGating.hasLlmKey(
                openRouterKey = llmPrefs.llmOpenRouterKey,
                geminiKey = llmPrefs.llmGeminiKey,
                groqKey = llmPrefs.llmGroqKey,
                customUrl = llmPrefs.llmCustomUrl,
            )
            return if (ScriptsModuleGating.shouldUseAiCardPicker(hasKey, prefs.selectedBattleConfig.useAiCardPicker)) {
                val learningContext = runBlocking(Dispatchers.IO) {
                    configLearningService.getSummary(prefs.selectedBattleConfig.id)
                }
                AiCardPicker(
                    LlmClient(
                        openRouterKey = llmPrefs.llmOpenRouterKey,
                        geminiKey = llmPrefs.llmGeminiKey,
                        groqKey = llmPrefs.llmGroqKey,
                        customUrl = llmPrefs.llmCustomUrl,
                        customModel = llmPrefs.llmCustomModel,
                        customKey = llmPrefs.llmCustomKey,
                    ),
                    knowledgeBase,
                    learningContext = learningContext,
                )
            } else {
                object : ICardPicker {
                    override fun pick(
                        cards: List<ParsedCard>,
                        npCards: Set<Int>,
                        stage: Int,
                        turn: Int,
                        servantNpTypes: Map<String, String>,
                        isFinalWave: Boolean,
                        waveCount: Int,
                        braveChainEnum: BraveChainEnum,
                        enemyHpFills: Map<FieldSlot, Int?>,
                    ): List<Int>? = null
                }
            }
        }

        @ScriptScope
        @Provides
        fun provideAiTurnPlannerHolder(
            prefs: IPreferences,
            knowledgeBase: FgoKnowledgeBase,
            configLearningService: ConfigLearningService,
        ): AiTurnPlannerHolder {
            val llmPrefs = prefs.llm
            val hasKey = ScriptsModuleGating.hasLlmKey(
                openRouterKey = llmPrefs.llmOpenRouterKey,
                geminiKey = llmPrefs.llmGeminiKey,
                groqKey = llmPrefs.llmGroqKey,
                customUrl = llmPrefs.llmCustomUrl,
            )
            val planner: IAiTurnPlanner? = if (ScriptsModuleGating.shouldUseAiTurnPlanner(
                    hasKey,
                    prefs.useAiAutoMode,
                    prefs.useSpamV2,
                    prefs.useAiAssistMode,
                )
            ) {
                val learningContext = runBlocking(Dispatchers.IO) {
                    configLearningService.getSummary(prefs.selectedBattleConfig.id)
                }
                AiTurnPlanner(
                    LlmClient(
                        openRouterKey = llmPrefs.llmOpenRouterKey,
                        geminiKey = llmPrefs.llmGeminiKey,
                        groqKey = llmPrefs.llmGroqKey,
                        customUrl = llmPrefs.llmCustomUrl,
                        customModel = llmPrefs.llmCustomModel,
                        customKey = llmPrefs.llmCustomKey,
                    ),
                    knowledgeBase,
                    learningContext = learningContext,
                    configId = prefs.selectedBattleConfig.id,
                )
            } else {
                null
            }
            return AiTurnPlannerHolder(planner)
        }
    }

    @ScriptScope
    @Binds
    abstract fun api(api: FgoAutomataApi): IFgoAutomataApi

    @ScriptScope
    @Binds
    abstract fun scriptAreaTransforms(scriptAreaTransforms: ScriptAreaTransforms): IScriptAreaTransforms

    @ScriptScope
    @Binds
    abstract fun supportScreen(screen: RealSupportScreen): SupportScreen

    @ScriptScope
    @Binds
    abstract fun bindOcrService(ocrService: TesseractOcrService): OcrService

    @ScriptScope
    @Binds
    abstract fun bindSessionContext(impl: SessionContextImpl): ISessionContext

    @Binds
    abstract fun bindSessionHints(impl: SessionHintsManager): ISessionHints
}
