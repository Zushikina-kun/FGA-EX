package io.github.fate_grand_automata.ui.pref_support

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardDefaults.cardElevation
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.prefs.core.Pref
import io.github.fate_grand_automata.prefs.core.SupportPrefsCore
import io.github.fate_grand_automata.scripts.enums.BondCEEffectEnum
import io.github.fate_grand_automata.scripts.models.AutoSkillCommand
import io.github.fate_grand_automata.scripts.models.SupportScriptMapping
import io.github.fate_grand_automata.ui.Heading
import io.github.fate_grand_automata.ui.OnResume
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.EditTextPreference
import io.github.fate_grand_automata.ui.prefs.ListPreference
import io.github.fate_grand_automata.ui.prefs.Preference
import io.github.fate_grand_automata.ui.prefs.PreferenceGroupHeader
import io.github.fate_grand_automata.ui.prefs.PreferenceTextEditor
import io.github.fate_grand_automata.ui.prefs.SwitchPreference
import io.github.fate_grand_automata.ui.prefs.remember
import io.github.fate_grand_automata.util.SupportNameResources.getLocalizedCEName
import io.github.fate_grand_automata.util.SupportNameResources.getLocalizedServantName
import io.github.fate_grand_automata.util.stringRes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun PreferredSupportScreen(vm: PreferredSupportViewModel = viewModel(), supportVm: SupportViewModel = viewModel()) {
    PreferredSupport(
        config = vm.supportPrefs,
        vm = supportVm,
    )

    val context = LocalContext.current

    val scope = rememberCoroutineScope()

    OnResume {
        scope.launch(Dispatchers.IO) {
            if (supportVm.shouldExtractSupportImages) {
                supportVm.performSupportImageExtraction(context)
            } else {
                supportVm.refresh(context)
            }
        }
    }
}

@Composable
private fun PreferredSupport(config: SupportPrefsCore, vm: SupportViewModel) {
    val prefServants by config.preferredServants.remember()
    val prefCEs by config.preferredCEs.remember()
    val grandServant by config.grandServant.remember()

    val context = LocalContext.current
    val configuration = LocalConfiguration.current

    // Localizing the entries builds a new map, and `Map` is unstable to the Compose compiler,
    // so doing it inline re-ran on every recomposition of this screen — including on every
    // toggle in the multi-select dialogs. Keyed on the configuration so that a locale change
    // still re-resolves the names.
    val servantEntries = remember(vm.servants, configuration) {
        vm.servants.mapValues { (name, _) -> getLocalizedServantName(context, name) }
    }
    val ceEntries = remember(vm.ces, configuration) {
        vm.ces.mapValues { (_, displayName) -> getLocalizedCEName(context, displayName) }
    }

    LazyColumn {
        item {
            Heading(stringResource(R.string.p_support_mode_preferred))
        }

        item {
            Card(
                modifier = Modifier
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .padding(bottom = 16.dp),
                ) {
                    PreferenceGroupHeader(
                        title = stringResource(R.string.p_battle_config_support_pref_servants),
                    )

                    config.preferredServants.SupportSelectPreference(
                        title = stringResource(R.string.p_battle_config_support_pref_servants),
                        entries = servantEntries,
                    )

                    config.grandServant.SwitchPreference(
                        title = stringResource(R.string.p_battle_config_support_grand_servant),
                    )

                    if (prefServants.isNotEmpty()) {
                        config.maxAscended.SwitchPreference(
                            title = stringResource(R.string.p_battle_config_support_max_ascended),
                        )

                        config.preferMinNpLevel.ListPreference(
                            title = stringResource(R.string.p_battle_config_support_prefer_min_np_level),
                            entries = (0..5).associateWith { it.toString() },
                            summary = stringResource(R.string.p_prefer_min_np_level_summary),
                        )

                        val overrideScriptHint = stringResource(R.string.support_override_script_summary)

                        config.supportOverrideScript.EditTextPreference(
                            title = stringResource(R.string.support_override_script),
                            summary = { value -> value.ifEmpty { overrideScriptHint } },
                            validate = { value ->
                                value.isEmpty() || runCatching { AutoSkillCommand.parse(value) }.isSuccess
                            },
                        )

                        SupportScriptMappingsList(config = config)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(16.dp),
                        ) {
                            Text(
                                stringResource(R.string.p_max_skills),
                                modifier = Modifier.weight(1f),
                            )

                            MaxSkills(
                                skills = listOf(
                                    config.skill1Max,
                                    config.skill2Max,
                                    config.skill3Max,
                                ),
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .padding(bottom = 16.dp),
                ) {
                    PreferenceGroupHeader(
                        title = stringResource(R.string.p_battle_config_support_pref_ces),
                    )

                    config.preferredCEs.SupportSelectPreference(
                        title = stringResource(R.string.p_battle_config_support_pref_ces),
                        entries = ceEntries,
                    )

                    if (prefCEs.isNotEmpty()) {
                        config.mlb.SwitchPreference(
                            title = stringResource(R.string.p_battle_config_support_mlb),
                        )

                        val mlb by config.mlb.remember()

                        AnimatedVisibility(mlb) {
                            config.mlbFallback.SwitchPreference(
                                title = stringResource(R.string.p_battle_config_support_mlb_fallback),
                                summary = stringResource(R.string.p_battle_config_support_mlb_fallback_summary),
                            )
                        }

                        AnimatedVisibility(grandServant) {
                            Column {
                                config.bondCEEffect.ListPreference(
                                    title = stringResource(R.string.p_battle_config_support_bond_ce_effect_preference),
                                    entries = BondCEEffectEnum.entries
                                        .associateWith { stringResource(it.stringRes) },
                                )

                                config.requireBothNormalAndRewardMatch.SwitchPreference(
                                    title = stringResource(
                                        R.string.p_battle_config_support_require_both_normal_and_reward_match,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Column {
                    PreferenceGroupHeader(
                        title = stringResource(R.string.p_support_mode_friend),
                    )

                    config.friendsOnly.SwitchPreference(
                        title = stringResource(R.string.p_battle_config_support_friends_only),
                    )

                    val friendsOnly by config.friendsOnly.remember()

                    AnimatedVisibility(friendsOnly) {
                        if (vm.friends.isNotEmpty()) {
                            config.friendNames.SupportSelectPreference(
                                title = stringResource(R.string.p_battle_config_support_friend_names),
                                entries = vm.friends,
                            )
                        } else {
                            Preference(
                                icon = icon(R.drawable.ic_info),
                                title = stringResource(R.string.p_battle_config_support_friend_names),
                                summary = stringResource(R.string.p_battle_config_support_friend_name_hint),
                            )
                        }
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                PreferredSupportHelp()
            }
        }
    }
}

@Composable
private fun PreferredSupportHelp() {
    Column(
        modifier = Modifier
            .padding(16.dp),
    ) {
        Text(
            """
                1. You can add more images using 'Support Image Maker' script by clicking the PLAY button on support or friend list screens.

                2. For event CEs, it is better to use the in-game filters in FGO for CEs and MLB setting.
            """.trimIndent(),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Light,
        )
    }
}

@Composable
private fun SupportScriptMappingsList(config: SupportPrefsCore) {
    var mappings by config.supportScriptMappings.remember()

    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp),
    ) {
        PreferenceGroupHeader(
            title = stringResource(R.string.support_script_mappings_header),
        )

        Text(
            stringResource(R.string.support_script_mappings_summary),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        mappings.forEachIndexed { index, mapping ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        var editingPattern by remember(mapping) { mutableStateOf(false) }
                        var editingScript by remember(mapping) { mutableStateOf(false) }

                        if (editingPattern) {
                            PreferenceTextEditor(
                                label = stringResource(R.string.support_script_mapping_servant_pattern),
                                prefill = mapping.servantPattern,
                                onSubmit = { value ->
                                    mappings = mappings.toMutableList().also {
                                        it[index] = mapping.copy(servantPattern = value)
                                    }
                                    editingPattern = false
                                },
                                onCancel = { editingPattern = false },
                                singleLine = true,
                            )
                        } else {
                            Preference(
                                title = {
                                    Text(stringResource(R.string.support_script_mapping_servant_pattern))
                                },
                                summary = {
                                    Text(
                                        mapping.servantPattern.ifEmpty { "—" },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                },
                                onClick = { editingPattern = true },
                            )
                        }

                        if (editingScript) {
                            PreferenceTextEditor(
                                label = stringResource(R.string.support_script_mapping_script),
                                prefill = mapping.script,
                                validate = { value ->
                                    value.isEmpty() || runCatching { AutoSkillCommand.parse(value) }.isSuccess
                                },
                                onSubmit = { value ->
                                    mappings = mappings.toMutableList().also {
                                        it[index] = mapping.copy(script = value)
                                    }
                                    editingScript = false
                                },
                                onCancel = { editingScript = false },
                                singleLine = true,
                            )
                        } else {
                            Preference(
                                title = {
                                    Text(stringResource(R.string.support_script_mapping_script))
                                },
                                summary = {
                                    Text(
                                        mapping.script.ifEmpty { "—" },
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                },
                                onClick = { editingScript = true },
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            mappings = mappings.toMutableList().also { it.removeAt(index) }
                        },
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.support_script_mapping_remove),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        TextButton(
            onClick = {
                mappings = mappings + SupportScriptMapping()
            },
            modifier = Modifier.align(Alignment.End),
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Text(stringResource(R.string.support_script_mapping_add))
        }
    }
}

@Composable
private fun MaxSkills(skills: List<Pref<Boolean>>) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
    ) {
        fun skillText(max: Boolean) = if (max) "10" else "x"

        skills.forEachIndexed { index, pref ->
            if (index != 0) {
                Text(
                    "/",
                    modifier = Modifier
                        .padding(horizontal = 8.dp),
                )
            }

            var max by pref.remember()

            val backgroundColor =
                if (max) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }

            val foregroundColor =
                if (max) {
                    MaterialTheme.colorScheme.onSecondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }

            Card(
                elevation = cardElevation(5.dp),
                colors = CardDefaults.cardColors(
                    containerColor = backgroundColor,
                    contentColor = foregroundColor,
                ),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .clickable { max = !max }
                        .size(40.dp),
                ) {
                    Text(skillText(max))
                }
            }
        }
    }
}
