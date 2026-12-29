package io.github.fate_grand_automata.scripts.models

import kotlinx.serialization.Serializable

/**
 * A single (servant pattern → AutoSkill command string) entry used by the multi-mapping
 * support override feature. When the support list matches a preferred servant and the
 * servant's display-name matches [servantPattern] (case-insensitive substring), the
 * script thread uses [script] as the AutoSkill command string for the entire run instead
 * of the battle config's preset script.
 *
 * Both fields default to empty string, which makes the entry a no-op.
 */
@Serializable
data class SupportScriptMapping(val servantPattern: String = "", val script: String = "")
