package io.github.fate_grand_automata.calibration

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.util.DisplayHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

@HiltViewModel
class CalibrationViewModel
@Inject
constructor(
    private val calibrationService: CalibrationService,
    private val displayHelper: DisplayHelper,
) : ViewModel() {
    /** Reflects [CalibrationService.isCalibrated] plus the saved timestamp (or null). */
    val calibrationData: MutableState<CalibrationData?> = mutableStateOf(calibrationService.loadCalibration())

    val isRunning: MutableState<Boolean> = mutableStateOf(false)

    fun runCalibration() {
        viewModelScope.launch {
            isRunning.value = true
            try {
                val metrics = displayHelper.metrics
                val w = metrics.widthPixels
                val h = metrics.heightPixels
                val result = withContext(Dispatchers.Default) {
                    calibrationService.runCalibration(w, h)
                }
                calibrationData.value = result
            } catch (e: Exception) {
                Timber.e(e, "CalibrationViewModel: calibration failed")
            } finally {
                isRunning.value = false
            }
        }
    }

    fun resetCalibration() {
        calibrationService.resetCalibration()
        calibrationData.value = null
    }
}
