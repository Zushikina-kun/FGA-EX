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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.scripts.entrypoints.AutoCEBomb
import io.github.fate_grand_automata.ui.FGATheme

@Composable
fun CEBombExit(exception: AutoCEBomb.ExitException, onClose: () -> Unit) {
    FGATheme {
        Column {
            Text(
                text = exception.reason.text(),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(16.dp),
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
private fun AutoCEBomb.ExitReason.text(): String = when (this) {
    AutoCEBomb.ExitReason.NoSuitableTargetCEFound ->
        stringResource(R.string.error_no_suitable_target_ce_found)

    AutoCEBomb.ExitReason.NoFodderFound ->
        stringResource(R.string.ce_bomb_no_fodder_found)

    AutoCEBomb.ExitReason.NoTargetFound ->
        stringResource(R.string.ce_bomb_no_target_found)

    AutoCEBomb.ExitReason.Abort ->
        stringResource(R.string.ce_bomb_aborted)
}
