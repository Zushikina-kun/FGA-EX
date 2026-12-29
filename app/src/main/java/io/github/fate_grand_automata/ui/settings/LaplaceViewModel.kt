package io.github.fate_grand_automata.ui.settings

import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.llm.LaplaceService
import io.github.fate_grand_automata.prefs.core.PrefsCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * Exposes Laplace / Chaldea test-connection and team-fetch actions to the LLM settings UI.
 *
 * All network calls run on [Dispatchers.IO] through [viewModelScope]; the UI thread is never
 * blocked. The [testState] flow drives the "Test connection" preference summary.
 *
 * The well-known JP free quest used for the connection test is 94061801 (Lostbelt No.1 node),
 * a commonly available quest that persists across events.
 */
@HiltViewModel
class LaplaceViewModel @Inject constructor(private val prefsCore: PrefsCore) : ViewModel() {

    sealed class TestState {
        data object Idle : TestState()
        data object Working : TestState()
        data class Success(val questName: String) : TestState()
        data class Failure(val detail: String) : TestState()
    }

    private val _testState = MutableStateFlow<TestState>(TestState.Idle)
    val testState: StateFlow<TestState> = _testState

    /** Application context via PrefsCore — used for Toast only. */
    private val ctx get() = prefsCore.context.applicationContext

    /**
     * Fires a [LaplaceService.fetchQuestInfo] call with a known JP quest ID and shows a Toast.
     * On success: "Connected: <quest name>". On failure: "Failed: <detail>".
     */
    fun testConnection() {
        if (_testState.value is TestState.Working) return

        viewModelScope.launch {
            _testState.value = TestState.Working
            val baseUrl = prefsCore.laplaceBaseUrl.get().trim().let {
                if (it.isBlank()) "https://laplace.chaldea.center/api/" else it
            }
            val service = LaplaceService(baseUrl)
            val result = withContext(Dispatchers.IO) {
                try {
                    service.fetchQuestInfo(questId = TEST_QUEST_ID, phase = TEST_QUEST_PHASE)
                } catch (e: Exception) {
                    Timber.e(e, "LaplaceViewModel: unexpected exception from fetchQuestInfo")
                    null
                }
            }
            if (result != null) {
                val name = result.name.ifBlank { "Quest $TEST_QUEST_ID" }
                _testState.value = TestState.Success(name)
                Toast.makeText(
                    ctx,
                    ctx.getString(R.string.p_laplace_test_success, name),
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                val detail = service.lastErrorDetail
                _testState.value = TestState.Failure(detail)
                Toast.makeText(
                    ctx,
                    ctx.getString(R.string.p_laplace_test_failed, detail),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    private companion object {
        /** 94061801 — a Lostbelt free quest that is permanently available on JP. */
        const val TEST_QUEST_ID = 94061801
        const val TEST_QUEST_PHASE = 3
    }
}
