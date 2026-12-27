package io.github.fate_grand_automata.ui.battle_config_item

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.learning.ConfigLearningService
import io.github.fate_grand_automata.llm.AutoSkillPromptBuilder
import io.github.fate_grand_automata.llm.LlmClient
import io.github.fate_grand_automata.prefs.BattleConfigFile
import io.github.fate_grand_automata.prefs.core.CompletedRunsHolder
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.ui.skill_maker.SkillMakerModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.OutputStream
import java.util.UUID

@HiltViewModel(assistedFactory = BattleConfigScreenViewModel.Factory::class)
class BattleConfigScreenViewModel @AssistedInject constructor(
    private val prefs: IPreferences,
    private val prefsCore: PrefsCore,
    private val configLearningService: ConfigLearningService,
    private val completedRunsHolder: CompletedRunsHolder,
    @Assisted id: String,
) : ViewModel() {
    val battleConfig = prefs.forBattleConfig(id)
    val battleConfigCore = prefsCore.forBattleConfig(id)

    @AssistedFactory
    interface Factory {
        fun create(id: String): BattleConfigScreenViewModel
    }

    val cardPriority =
        battleConfigCore.cardPriority
            .asFlow()

    val skillCommand =
        battleConfigCore.skillCommand
            .asFlow()
            .map {
                try {
                    SkillMakerModel(it)
                } catch (e: Exception) {
                    SkillMakerModel("")
                }
                    .skillCommand
                    .drop(1)
            }

    val maxSkillText =
        combine(
            battleConfigCore.support.skill1Max.asFlow(),
            battleConfigCore.support.skill2Max.asFlow(),
            battleConfigCore.support.skill3Max.asFlow(),
        ) { s1, s2, s3 -> listOf(s1, s2, s3) }
            .map { skills ->
                skills.joinToString("/") {
                    if (it) "10" else "x"
                }
            }

    private fun export(stream: OutputStream) {
        val json = BattleConfigFile.encode(battleConfig.export())

        stream.writer().use { it.write(json) }
    }

    fun export(context: Context, uri: Uri?) {
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { outStream ->
                    export(outStream)
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to export")

                val msg = context.getString(R.string.battle_config_item_export_failed)
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun createCopyAndReturnId(context: Context): String {
        val guid = UUID.randomUUID().toString()
        prefs.addBattleConfig(guid)
        val newConfig = prefs.forBattleConfig(guid)

        val map = battleConfig.export()
        newConfig.import(map)
        newConfig.name = context.getString(R.string.battle_config_item_copy_name, newConfig.name)

        return guid
    }

    fun delete() {
        prefs.removeBattleConfig(battleConfig.id)
    }

    val llmConfigured: Boolean
        get() = prefs.llm.llmOpenRouterKey.isNotBlank() ||
            prefs.llm.llmGeminiKey.isNotBlank() ||
            prefs.llm.llmGroqKey.isNotBlank() ||
            prefs.llm.llmCustomUrl.isNotBlank()

    /** EX-only settings (AI card picker) are hidden while EX Features is off, so expose it reactively. */
    val useExFeatures: StateFlow<Boolean> = prefsCore.useExFeatures.asFlow()
        .stateIn(viewModelScope, SharingStarted.Eagerly, prefsCore.useExFeatures.get())

    /**
     * Number of runs recorded for this config; exposed as a StateFlow so Compose re-reads it
     * whenever the count changes (e.g. after a run completes). Loaded on Dispatchers.IO to
     * avoid blocking the UI thread with SAF file I/O.
     */
    private val _aiRunsLearned = MutableStateFlow(0)
    val aiRunsLearned: StateFlow<Int> = _aiRunsLearned.asStateFlow()

    init {
        // Reload the run count whenever a run completes (completedRunsHolder updates after each run).
        // The initial emit (value = 0 at startup) also triggers the first load.
        viewModelScope.launch(Dispatchers.IO) {
            completedRunsHolder.completedRuns.collect {
                _aiRunsLearned.value = configLearningService.getRunCount(battleConfig.id)
            }
        }
    }

    suspend fun generateSkillCommand(nlDescription: String): String = withContext(Dispatchers.IO) {
        val llmPrefs = prefs.llm
        val client = LlmClient(
            openRouterKey = llmPrefs.llmOpenRouterKey,
            geminiKey = llmPrefs.llmGeminiKey,
            groqKey = llmPrefs.llmGroqKey,
            customUrl = llmPrefs.llmCustomUrl,
            customModel = llmPrefs.llmCustomModel,
            customKey = llmPrefs.llmCustomKey,
        )
        client.complete(
            systemPrompt = AutoSkillPromptBuilder.systemPrompt,
            userPrompt = nlDescription,
        )
    }

    // Runs once the editor leaves the back stack, and drops a new config that was left unnamed
    override fun onCleared() {
        if (battleConfigCore.isEmpty()) {
            delete()
        }
    }
}
