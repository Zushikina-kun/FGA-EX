package io.github.fate_grand_automata.ui.template_overrides

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.Images
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

@HiltViewModel
class TemplateOverridesViewModel @Inject constructor(private val prefsCore: PrefsCore) : ViewModel() {

    private val _overrides = MutableStateFlow<Map<String, String>>(emptyMap())
    val overrides: StateFlow<Map<String, String>> = _overrides

    /** Distinct asset folder names — only the unique "simple" names that have actual folders. */
    val allServerNames: List<String> = listOf("En", "Jp", "Cn", "Tw", "Kr")

    init {
        loadOverrides()
    }

    private fun loadOverrides() {
        val raw = prefsCore.templateOverrides.get()
        _overrides.value = try {
            val json = JSONObject(raw)
            buildMap {
                for (key in json.keys()) {
                    put(key, json.getString(key))
                }
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun setOverride(filename: String, server: String?) {
        viewModelScope.launch {
            val current = _overrides.value.toMutableMap()
            if (server == null) {
                current.remove(filename)
            } else {
                current[filename] = server
            }
            _overrides.value = current
            saveOverrides(current)
        }
    }

    private fun saveOverrides(map: Map<String, String>) {
        val json = JSONObject()
        for ((k, v) in map) {
            json.put(k, v)
        }
        prefsCore.templateOverrides.set(json.toString())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateOverridesScreen(vm: TemplateOverridesViewModel = hiltViewModel(), onNavigateBack: () -> Unit) {
    val overrides by vm.overrides.collectAsState()
    val imageEntries = remember { Images.entries.toList() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Template Overrides") },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .padding(innerPadding)
                .padding(horizontal = 8.dp),
        ) {
            items(imageEntries, key = { it.name }) { image ->
                TemplateOverrideRow(
                    filename = image.path,
                    currentServer = overrides[image.path],
                    allServerNames = vm.allServerNames,
                    onSelect = { server -> vm.setOverride(image.path, server) },
                )
            }
        }
    }
}

@Composable
private fun TemplateOverrideRow(
    filename: String,
    currentServer: String?,
    allServerNames: List<String>,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = filename,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )

        Spacer(modifier = Modifier.width(8.dp))

        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(currentServer ?: "Default")
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Default (use server's own)") },
                    onClick = {
                        expanded = false
                        onSelect(null)
                    },
                )
                Column {
                    for (server in allServerNames) {
                        DropdownMenuItem(
                            text = { Text(server) },
                            onClick = {
                                expanded = false
                                onSelect(server)
                            },
                        )
                    }
                }
            }
        }
    }
}
