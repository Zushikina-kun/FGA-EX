package io.github.fate_grand_automata.scripts.models

import kotlinx.serialization.Serializable

/**
 * A single (servant pattern → AutoSkill command string) entry used by the multi-mapping
 * support override feature. When exactly one preferred servant is configured and the
 * configured servant image file name contains [servantPattern] (case-insensitive substring),
 * the script thread uses [script] as the AutoSkill command string for the entire run instead
 * of the battle config's preset script.
 *
 * Pattern matching is only applied when a single preferred servant is configured. When
 * multiple preferred servants are configured the lookup falls back to [ISupportPreferences.supportOverrideScript]
 * because it is not currently possible to determine which servant was actually matched
 * on-screen without refactoring [ServantSelection.check].
 *
 * Both fields default to empty string, which makes the entry a no-op.
 */
@Serializable
data class SupportScriptMapping(val servantPattern: String = "", val script: String = "")
