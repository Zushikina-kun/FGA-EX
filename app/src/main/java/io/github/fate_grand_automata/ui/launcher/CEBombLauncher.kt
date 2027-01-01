package io.github.fate_grand_automata.ui.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.prefs.IPreferences
import io.github.fate_grand_automata.ui.dialog.ChoiceListItem

@Composable
fun ceBombLauncher(
    prefs: IPreferences,
    prefsCore: PrefsCore,
    modifier: Modifier = Modifier,
): ScriptLauncherResponseBuilder {
    var target by remember { mutableStateOf(prefs.ceBombTargetRarity) }

    val initialFodderRarities = remember {
        prefsCore.ceBombFodderRarities.get()
            .mapNotNull { it.toIntOrNull() }
            .toSet()
    }
    var fodderRarity1 by remember { mutableStateOf(1 in initialFodderRarities) }
    var fodderRarity2 by remember { mutableStateOf(2 in initialFodderRarities) }
    var skipAutoLock by remember { mutableStateOf(prefsCore.ceBombSkipAutoLock.get()) }
    var skipSortSetup by remember { mutableStateOf(prefsCore.ceBombSkipSortSetup.get()) }
    var skipFilterSetup by remember { mutableStateOf(prefsCore.ceBombSkipFilterSetup.get()) }

    Column(
        modifier = modifier
            .padding(horizontal = 16.dp)
            .padding(top = 5.dp),
    ) {
        Text(
            "CE Bomb",
            style = MaterialTheme.typography.titleLarge,
        )

        HorizontalDivider(
            modifier = Modifier
                .padding(5.dp)
                .padding(bottom = 8.dp),
        )

        Text(
            "Target rarity",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 4.dp),
        )

        LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
            items(2) { index ->
                val rarity = index + 1
                ChoiceListItem(
                    isSelected = target == rarity,
                    onClick = { target = rarity },
                ) {
                    Text("$rarity\u2605 CEs")
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Text(
            "Fodder rarities",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(bottom = 4.dp),
        )

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = fodderRarity1, onCheckedChange = { fodderRarity1 = it })
            Text("1\u2605")
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = fodderRarity2, onCheckedChange = { fodderRarity2 = it })
            Text("2\u2605")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = skipAutoLock, onCheckedChange = { skipAutoLock = it })
            Text("Skip Auto-Lock")
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = skipSortSetup, onCheckedChange = { skipSortSetup = it })
            Text("Skip Sort Setup")
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Checkbox(checked = skipFilterSetup, onCheckedChange = { skipFilterSetup = it })
            Text("Skip Filter Setup")
        }
    }

    return ScriptLauncherResponseBuilder(
        canBuild = { true },
        build = {
            // Persist selections back to prefs
            prefsCore.ceBombFodderRarities.set(
                buildSet {
                    if (fodderRarity1) add("1")
                    if (fodderRarity2) add("2")
                },
            )
            prefsCore.ceBombSkipAutoLock.set(skipAutoLock)
            prefsCore.ceBombSkipSortSetup.set(skipSortSetup)
            prefsCore.ceBombSkipFilterSetup.set(skipFilterSetup)
            ScriptLauncherResponse.CEBomb(targetRarity = target)
        },
    )
}
