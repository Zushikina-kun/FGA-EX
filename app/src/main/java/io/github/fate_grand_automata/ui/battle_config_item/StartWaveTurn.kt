package io.github.fate_grand_automata.ui.battle_config_item

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.BattleConfigCore
import io.github.fate_grand_automata.ui.prefs.PreferenceGroupHeader
import io.github.fate_grand_automata.ui.prefs.StepperPreference

@Composable
fun StartWaveTurnGroup(config: BattleConfigCore, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier.padding(bottom = 16.dp),
        ) {
            PreferenceGroupHeader(
                title = stringResource(R.string.p_start_wave_turn_group),
            )

            Text(
                text = stringResource(R.string.p_start_wave_turn_summary),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                // Stored 0-based, displayed 1-based (wave 1–3)
                config.startWave.StepperPreference(
                    title = stringResource(R.string.p_start_wave),
                    valueRange = 0..2,
                    valueRepresentation = { "W${it + 1}" },
                    modifier = Modifier.weight(1f),
                )

                // Stored 0-based, displayed 1-based (turn 1–9)
                config.startTurn.StepperPreference(
                    title = stringResource(R.string.p_start_turn),
                    valueRange = 0..8,
                    valueRepresentation = { "T${it + 1}" },
                    modifier = Modifier.weight(1f),
                )
            }

            // Total wave count of the quest — AI Auto Mode marks the last one as the final wave
            config.maxWaves.StepperPreference(
                title = stringResource(R.string.p_max_waves),
                valueRange = 1..5,
                valueRepresentation = { it.toString() },
            )

            Text(
                text = stringResource(R.string.p_max_waves_summary),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }
    }
}
