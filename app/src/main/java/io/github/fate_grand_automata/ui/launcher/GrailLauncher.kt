package io.github.fate_grand_automata.ui.launcher

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.GrailPrefsCore
import io.github.fate_grand_automata.scripts.GrailLevelTable
import io.github.fate_grand_automata.ui.Stepper

@Composable
fun grailLauncher(prefsCore: GrailPrefsCore, modifier: Modifier = Modifier): ScriptLauncherResponseBuilder {
    var rarity by remember { mutableIntStateOf(prefsCore.servantRarity.get().coerceIn(1, 5)) }
    val effectiveNaturalMax = GrailLevelTable.naturalMax[rarity] ?: 90
    val effectiveMinTarget = effectiveNaturalMax + GrailLevelTable.LEVELS_PER_GRAIL

    var targetLevel by remember {
        mutableIntStateOf(
            prefsCore.grailTargetLevel.get()
                .coerceIn(effectiveMinTarget, GrailLevelTable.MAX_GRAIL_LEVEL),
        )
    }

    // Recompute targetLevel when rarity changes (naturalMax changes)
    if (targetLevel < effectiveMinTarget) {
        targetLevel = effectiveMinTarget
    }

    val grailsNeeded = GrailLevelTable.grailsNeeded(effectiveNaturalMax, targetLevel)
    val coinsNeeded = GrailLevelTable.coinsNeeded(effectiveNaturalMax, targetLevel)

    // Mandatory confirmation — intentionally NOT persisted: requires explicit tap each session
    var confirmed by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 5.dp),
    ) {
        Text(
            stringResource(R.string.grail_launcher_title),
            style = MaterialTheme.typography.titleLarge,
        )

        HorizontalDivider(
            modifier = Modifier
                .padding(5.dp)
                .padding(bottom = 16.dp),
        )

        // Rarity selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.grail_launcher_rarity),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Stepper(
                value = rarity,
                onValueChange = {
                    rarity = it
                    confirmed = false // reset confirmation when settings change
                },
                valueRange = 1..5,
                valueRepresentation = { "★$it" },
            )
        }

        // Target level selector (steps of 2 above naturalMax)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.grail_launcher_target_level),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Stepper(
                value = targetLevel,
                onValueChange = {
                    targetLevel = it
                    confirmed = false // reset confirmation when settings change
                },
                valueRange = effectiveMinTarget..GrailLevelTable.MAX_GRAIL_LEVEL,
                delta = GrailLevelTable.LEVELS_PER_GRAIL,
                valueRepresentation = { "Lv. $it" },
            )
        }

        // Cost preview
        Text(
            stringResource(R.string.grail_launcher_cost_preview, grailsNeeded),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.secondary,
        )
        if (coinsNeeded > 0) {
            Text(
                stringResource(R.string.grail_launcher_cost_coins, coinsNeeded),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // MANDATORY confirmation card — canBuild stays false until confirmed
        if (!confirmed) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            stringResource(R.string.grail_launcher_irreversible_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }

                    Text(
                        stringResource(
                            R.string.grail_launcher_irreversible_body,
                            grailsNeeded,
                            coinsNeeded,
                            targetLevel,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(top = 8.dp),
                    )

                    Button(
                        onClick = { confirmed = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    ) {
                        Text(stringResource(R.string.grail_launcher_confirm))
                    }
                }
            }
        } else {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    stringResource(R.string.grail_launcher_confirmed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }

    return ScriptLauncherResponseBuilder(
        canBuild = {
            confirmed &&
                targetLevel > effectiveNaturalMax &&
                targetLevel <= GrailLevelTable.MAX_GRAIL_LEVEL
        },
        build = {
            prefsCore.servantRarity.set(rarity)
            prefsCore.grailTargetLevel.set(targetLevel)
            ScriptLauncherResponse.Grail(targetLevel, rarity)
        },
    )
}
