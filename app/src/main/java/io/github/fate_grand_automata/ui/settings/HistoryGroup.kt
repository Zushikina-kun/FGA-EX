package io.github.fate_grand_automata.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import kotlin.time.Duration.Companion.seconds

fun SettingsEntries.historyGroup(vm: SettingsViewModel) {
    item {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.p_battle_history),
                    style = MaterialTheme.typography.titleMedium,
                )
                val storageLabel by vm.historyStorageLabel
                Text(
                    stringResource(
                        R.string.p_battle_history_storing_in,
                        storageLabel ?: stringResource(R.string.p_battle_history_internal_storage),
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.clearHistory() }) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = stringResource(R.string.p_battle_history_clear),
                )
            }
            IconButton(onClick = { vm.loadHistory() }) {
                Icon(
                    Icons.Default.Refresh,
                    contentDescription = stringResource(R.string.p_battle_history_refresh),
                )
            }
        }
    }

    item {
        val count by vm.historyCount
        AssistChip(
            onClick = {},
            label = {
                Text(stringResource(R.string.p_battle_history_run_count, count))
            },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }

    item {
        val entries by vm.historyEntries

        if (entries.isEmpty()) {
            Text(
                stringResource(R.string.p_battle_history_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                entries.forEach { entry ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                entry.configName.ifBlank { "—" },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                entry.timestamp,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Row {
                                val duration = entry.durationSeconds.seconds
                                Text(
                                    duration.toComponents { hours, minutes, seconds, _ ->
                                        if (hours > 0) {
                                            "%d:%02d:%02d".format(hours, minutes, seconds)
                                        } else {
                                            "%02d:%02d".format(minutes, seconds)
                                        }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                Text(
                                    entry.exitReason,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${entry.runsCompleted}x",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
