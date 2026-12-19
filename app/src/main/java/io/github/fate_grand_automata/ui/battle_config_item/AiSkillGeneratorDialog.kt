package io.github.fate_grand_automata.ui.battle_config_item

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import kotlinx.coroutines.launch

@Composable
fun AiSkillGeneratorDialog(onDismiss: () -> Unit, onApply: (String) -> Unit, generate: suspend (String) -> String) {
    var description by remember { mutableStateOf("") }
    var generatedCommand by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val genericErrorMessage = stringResource(R.string.ai_skill_generator_error_generic)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_skill_generator_title)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = description,
                    onValueChange = {
                        description = it
                        generatedCommand = ""
                        errorMessage = ""
                    },
                    label = { Text(stringResource(R.string.ai_skill_generator_description_label)) },
                    placeholder = { Text(stringResource(R.string.ai_skill_generator_description_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    enabled = !isLoading,
                )

                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.padding(top = 4.dp))
                }

                if (errorMessage.isNotBlank()) {
                    Text(
                        errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (generatedCommand.isNotBlank()) {
                    Text(
                        stringResource(R.string.ai_skill_generator_result_label),
                        style = MaterialTheme.typography.labelMedium,
                    )
                    Text(
                        generatedCommand,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (generatedCommand.isNotBlank()) {
                    Button(onClick = { onApply(generatedCommand) }) {
                        Text(stringResource(R.string.ai_skill_generator_apply))
                    }
                }
                Button(
                    onClick = {
                        scope.launch {
                            isLoading = true
                            errorMessage = ""
                            generatedCommand = ""
                            try {
                                generatedCommand = generate(description)
                            } catch (e: Exception) {
                                errorMessage = e.message ?: genericErrorMessage
                            } finally {
                                isLoading = false
                            }
                        }
                    },
                    enabled = description.isNotBlank() && !isLoading,
                ) {
                    Text(stringResource(R.string.ai_skill_generator_generate))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.ai_skill_generator_cancel))
            }
        },
    )
}
