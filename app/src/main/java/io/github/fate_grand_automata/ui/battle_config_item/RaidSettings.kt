package io.github.fate_grand_automata.ui.battle_config_item

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.BattleConfigCore
import io.github.fate_grand_automata.ui.FGACardColors
import io.github.fate_grand_automata.ui.prefs.SwitchPreference
import io.github.fate_grand_automata.ui.prefs.remember

@Composable
fun RaidSettings(config: BattleConfigCore, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = FGACardColors()) {
        Column {
            config.autoDetectRaidMode.SwitchPreference(
                title = stringResource(R.string.p_auto_detect_raid_mode),
                summary = stringResource(R.string.p_auto_detect_raid_mode_summary),
            )

            val autoDetect by config.autoDetectRaidMode.remember()
            if (autoDetect) {
                HorizontalDivider()
                config.raidModeMaxSpeed.SwitchPreference(
                    title = stringResource(R.string.p_raid_mode_max_speed),
                    summary = stringResource(R.string.p_raid_mode_max_speed_summary),
                )
            }
        }
    }
}
