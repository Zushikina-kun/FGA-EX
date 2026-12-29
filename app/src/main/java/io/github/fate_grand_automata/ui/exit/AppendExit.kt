package io.github.fate_grand_automata.ui.exit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.entrypoints.AutoLevelAppend
import io.github.fate_grand_automata.ui.FGATheme
import io.github.fate_grand_automata.util.KnownException
import io.github.fate_grand_automata.util.displayMessage

@Composable
fun AppendExit(exception: AutoLevelAppend.ExitException, onClose: () -> Unit, onCopy: () -> Unit) {
    FGATheme {
        Column {
            Text(
                exception.reason.text(),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp),
            )

            Row(
                modifier = Modifier.padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                exception.summaries.forEach { summary ->
                    AppendSummaryItem(
                        summary = summary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                    )
                }
            }

            HorizontalDivider()

            Row(modifier = Modifier.fillMaxWidth()) {
                val reason = exception.reason
                if (reason is AutoLevelAppend.ExitReason.Unexpected && reason.cause !is KnownException) {
                    TextButton(onClick = onCopy) {
                        Text(stringResource(R.string.unexpected_error_copy))
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                TextButton(onClick = onClose) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        }
    }
}

@Composable
private fun AppendSummaryItem(summary: AutoLevelAppend.Summary, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(R.string.append_upgrade_append_number, summary.appendNumber),
            style = MaterialTheme.typography.bodyLarge,
        )

        val startLevel = summary.startLevel
        val endLevel = summary.endLevel
        if (startLevel != null && endLevel != null && endLevel > startLevel) {
            Text(
                stringResource(R.string.skill_upgrade_level_change, startLevel, endLevel),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        summary.resultText()?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AutoLevelAppend.Summary.resultText(): String? = when (result) {
    AutoLevelAppend.AppendResult.Locked -> stringResource(R.string.append_upgrade_locked)

    AutoLevelAppend.AppendResult.AlreadyAtTarget -> stringResource(R.string.append_upgrade_already_at_target)

    AutoLevelAppend.AppendResult.NotSelected -> stringResource(R.string.append_upgrade_not_selected)

    AutoLevelAppend.AppendResult.TargetReached -> null

    AutoLevelAppend.AppendResult.Unlocked -> stringResource(R.string.append_upgrade_unlocked)

    AutoLevelAppend.AppendResult.InsufficientCoins -> stringResource(R.string.append_upgrade_insufficient_coins_result)

    AutoLevelAppend.AppendResult.InsufficientQP -> stringResource(R.string.append_upgrade_insufficient_qp_result)

    AutoLevelAppend.AppendResult.InsufficientMaterials -> stringResource(
        R.string.append_upgrade_insufficient_materials_result,
    )

    AutoLevelAppend.AppendResult.ServantDeselected -> stringResource(R.string.skill_upgrade_servant_deselected)

    AutoLevelAppend.AppendResult.NoProgress -> stringResource(R.string.skill_upgrade_no_progress)

    AutoLevelAppend.AppendResult.NotFinished -> stringResource(R.string.append_upgrade_not_finished, targetLevel)
}

@Composable
private fun AutoLevelAppend.ExitReason.text(): String = when (this) {
    AutoLevelAppend.ExitReason.Done -> stringResource(R.string.append_upgrade_done)
    AutoLevelAppend.ExitReason.RanOutOfQP -> stringResource(R.string.append_upgrade_ran_out_of_qp)
    AutoLevelAppend.ExitReason.InsufficientCoins -> stringResource(R.string.append_upgrade_insufficient_coins)
    AutoLevelAppend.ExitReason.NoServantSelected -> stringResource(R.string.servant_enhancement_none_selected)
    AutoLevelAppend.ExitReason.ServantDeselected -> stringResource(R.string.append_upgrade_servant_deselected)
    AutoLevelAppend.ExitReason.NoProgress -> stringResource(R.string.append_upgrade_no_progress)
    AutoLevelAppend.ExitReason.Abort -> stringResource(R.string.stopped_by_user)
    is AutoLevelAppend.ExitReason.Unexpected -> cause.displayMessage(LocalContext.current)
}
