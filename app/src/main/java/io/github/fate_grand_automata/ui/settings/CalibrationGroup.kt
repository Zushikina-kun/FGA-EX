package io.github.fate_grand_automata.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Adjust
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.calibration.CalibrationViewModel
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.Preference
import io.github.fate_grand_automata.ui.prefs.PreferenceGroupHeader
import java.text.DateFormat
import java.util.Date

fun SettingsEntries.calibrationGroup() {
    item {
        CalibrationSection()
    }
}

@Composable
private fun CalibrationSection(vm: CalibrationViewModel = viewModel()) {
    val data by vm.calibrationData
    val running by vm.isRunning

    var showConfirm by rememberSaveable { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        PreferenceGroupHeader(title = stringResource(R.string.ai_calibration_section_title))

        // Status row
        val statusText = if (data != null) {
            val dateStr = DateFormat.getDateTimeInstance().format(Date(data!!.calibratedAt))
            stringResource(R.string.ai_calibration_status_calibrated, dateStr)
        } else {
            stringResource(R.string.ai_calibration_status_not_calibrated)
        }

        Preference(
            title = statusText,
            summary = stringResource(R.string.ai_calibration_description),
            icon = icon(Icons.Default.Adjust),
        )

        // Action buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Button(
                onClick = { showConfirm = true },
                enabled = !running,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.ai_calibration_run_button))
            }

            OutlinedButton(
                onClick = { vm.resetCalibration() },
                enabled = data != null && !running,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.ai_calibration_reset_button))
            }
        }
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(stringResource(R.string.ai_calibration_confirm_title)) },
            text = { Text(stringResource(R.string.ai_calibration_confirm_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showConfirm = false
                    vm.runCalibration()
                }) {
                    Text(stringResource(android.R.string.ok).uppercase())
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) {
                    Text(stringResource(android.R.string.cancel).uppercase())
                }
            },
        )
    }
}
