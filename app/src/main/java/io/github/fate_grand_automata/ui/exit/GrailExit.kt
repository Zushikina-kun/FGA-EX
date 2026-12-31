package io.github.fate_grand_automata.ui.exit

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.entrypoints.AutoGrail
import io.github.fate_grand_automata.ui.FGATheme
import io.github.fate_grand_automata.util.displayMessage

@Composable
fun GrailExit(exception: AutoGrail.ExitException, onClose: () -> Unit) {
    FGATheme {
        Column {
            Text(
                exception.reason.text(),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp),
            )

            Text(
                stringResource(R.string.grail_exit_grails_used, exception.grailsUsed),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            val finalCap = exception.finalLevelCap
            Text(
                if (finalCap != null) {
                    stringResource(R.string.grail_exit_final_cap, finalCap)
                } else {
                    stringResource(R.string.grail_exit_final_cap_unknown)
                },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            HorizontalDivider(modifier = Modifier.padding(top = 8.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.weight(1f))

                TextButton(onClick = onClose) {
                    Text(stringResource(android.R.string.ok))
                }
            }
        }
    }
}

@Composable
private fun AutoGrail.ExitReason.text(): String = when (this) {
    AutoGrail.ExitReason.Done -> stringResource(R.string.grail_exit_title_done)
    AutoGrail.ExitReason.TargetReached -> stringResource(R.string.grail_exit_title_target_reached)
    AutoGrail.ExitReason.InsufficientGrails -> stringResource(R.string.grail_exit_title_insufficient_grails)
    AutoGrail.ExitReason.InsufficientCoins -> stringResource(R.string.grail_exit_title_insufficient_coins)
    AutoGrail.ExitReason.NoServantSelected -> stringResource(R.string.grail_exit_title_no_servant)
    AutoGrail.ExitReason.Abort -> stringResource(R.string.stopped_by_user)
    AutoGrail.ExitReason.NeedsLeveling -> stringResource(R.string.grail_exit_title_needs_leveling)
    is AutoGrail.ExitReason.Unexpected -> cause.displayMessage(LocalContext.current)
}
