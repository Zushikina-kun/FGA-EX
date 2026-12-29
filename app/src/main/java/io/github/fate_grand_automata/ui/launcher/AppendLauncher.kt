package io.github.fate_grand_automata.ui.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.AppendUpgradePrefsCore
import io.github.fate_grand_automata.scripts.enums.GameServer
import io.github.fate_grand_automata.scripts.models.AppendUpgradeState
import io.github.fate_grand_automata.ui.Stepper

@Composable
fun appendLauncher(
    state: AppendUpgradeState,
    prefsCore: AppendUpgradePrefsCore,
    gameServer: GameServer,
    modifier: Modifier = Modifier,
): ScriptLauncherResponseBuilder {
    val appendCount = if (gameServer is GameServer.Jp) 5 else 3

    val shouldUnlockList = remember {
        mutableStateListOf(
            prefsCore.shouldUnlock1.get(),
            prefsCore.shouldUnlock2.get(),
            prefsCore.shouldUnlock3.get(),
            prefsCore.shouldUnlock4.get(),
            prefsCore.shouldUnlock5.get(),
        )
    }

    val targetLevelList = remember {
        mutableStateListOf(
            prefsCore.upgradeTarget1.get(),
            prefsCore.upgradeTarget2.get(),
            prefsCore.upgradeTarget3.get(),
            prefsCore.upgradeTarget4.get(),
            prefsCore.upgradeTarget5.get(),
        )
    }

    val hasAnythingToDo = (0 until appendCount).any { i ->
        shouldUnlockList[i] || targetLevelList[i] > 0
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 5.dp),
    ) {
        Text(
            stringResource(R.string.append_upgrade),
            style = MaterialTheme.typography.titleLarge,
        )

        HorizontalDivider(
            modifier = Modifier
                .padding(5.dp)
                .padding(bottom = 16.dp),
        )

        if (state.isNothingSelected) {
            Text(
                stringResource(R.string.servant_enhancement_none_selected),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
        } else {
            (0 until appendCount).forEach { i ->
                AppendRow(
                    appendNumber = i + 1,
                    shouldUnlock = shouldUnlockList[i],
                    onShouldUnlockChange = { shouldUnlockList[i] = it },
                    targetLevel = targetLevelList[i],
                    onTargetLevelChange = { targetLevelList[i] = it },
                )
            }

            if (!hasAnythingToDo) {
                Text(
                    stringResource(R.string.append_upgrade_nothing_selected),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }

    return ScriptLauncherResponseBuilder(
        canBuild = { !state.isNothingSelected && hasAnythingToDo },
        build = {
            ScriptLauncherResponse.AppendUpgrade(
                shouldUnlock = shouldUnlockList.toList(),
                upgradeTargets = targetLevelList.toList(),
            )
        },
    )
}

@Composable
private fun AppendRow(
    appendNumber: Int,
    shouldUnlock: Boolean,
    onShouldUnlockChange: (Boolean) -> Unit,
    targetLevel: Int,
    onTargetLevelChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.append_upgrade_append_number, appendNumber),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )

        Text(
            stringResource(R.string.append_upgrade_unlock),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary,
        )

        Checkbox(
            checked = shouldUnlock,
            onCheckedChange = onShouldUnlockChange,
        )

        Stepper(
            value = targetLevel,
            onValueChange = onTargetLevelChange,
            valueRange = 0..10,
            valueRepresentation = { level ->
                if (level == 0) "No upgrade" else "Lv. $level"
            },
        )
    }
}
