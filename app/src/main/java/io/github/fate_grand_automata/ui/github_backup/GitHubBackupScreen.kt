package io.github.fate_grand_automata.ui.github_backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubBackupScreen(vm: GitHubSyncViewModel = hiltViewModel(), onNavigateBack: () -> Unit) {
    val connectionStatus by vm.connectionStatus.collectAsState()
    val diffList by vm.diffList.collectAsState()
    val isBusy by vm.isBusy.collectAsState()

    var account by remember { mutableStateOf(vm.prefsCore.githubBackupAccount.get()) }
    var repo by remember { mutableStateOf(vm.prefsCore.githubBackupRepo.get()) }
    // Token is stored in a local var; never shown in logs
    var token by remember { mutableStateOf(vm.prefsCore.githubBackupToken.get()) }

    // Per-entry action selections; initialised from diffList
    val selections = remember(diffList) {
        diffList.associate { it.configId to it.action }.toMutableMap()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("GitHub Backup") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
        ) {
            // ── Configure section ─────────────────────────────────────────────
            item {
                Text(
                    "Configure",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                )
            }
            item {
                OutlinedTextField(
                    value = account,
                    onValueChange = { account = it },
                    label = { Text("GitHub Account") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
            item {
                OutlinedTextField(
                    value = repo,
                    onValueChange = { repo = it },
                    label = { Text("Repository") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
            item {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Token") },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Text(
                    "Token is stored locally on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            item { Spacer(Modifier.height(8.dp)) }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { vm.testConnection() },
                        enabled = !isBusy,
                    ) {
                        Text("Test Connection")
                    }
                    Button(
                        onClick = { vm.saveCredentials(account, repo, token) },
                        enabled = !isBusy,
                    ) {
                        Text("Save")
                    }
                }
            }
            item {
                connectionStatus?.let { status ->
                    Text(
                        status,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (status.contains("✓")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }

            // ── Sync section ──────────────────────────────────────────────────
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                Text(
                    "Sync",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { vm.checkForChanges() },
                        enabled = !isBusy,
                    ) {
                        Text("Check for Changes")
                    }
                    if (isBusy) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (diffList.isNotEmpty()) {
                items(diffList, key = { it.configId }) { entry ->
                    var expanded by remember { mutableStateOf(false) }
                    val currentAction = selections[entry.configId] ?: entry.action

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.configId, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                buildString {
                                    if (entry.localExists) append("local") else append("no local")
                                    append(" / ")
                                    if (entry.remoteExists) append("remote") else append("no remote")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedButton(onClick = { expanded = true }) {
                            Text(currentAction.label)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DiffAction.entries.forEach { action ->
                                DropdownMenuItem(
                                    text = { Text(action.label) },
                                    onClick = {
                                        expanded = false
                                        selections[entry.configId] = action
                                        vm.updateDiffAction(entry.configId, action)
                                    },
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { vm.applyChanges(selections.toMap()) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Apply")
                    }
                }
            }
        }
    }
}

private val DiffAction.label: String
    get() = when (this) {
        DiffAction.Upload -> "Upload"
        DiffAction.Download -> "Download"
        DiffAction.DeleteLocal -> "Delete local"
        DiffAction.DeleteRemote -> "Delete backup"
        DiffAction.Ignore -> "Ignore"
    }
