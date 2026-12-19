package io.github.fate_grand_automata.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.NoAccounts
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import io.github.fate_grand_automata.di.script.ScriptsModuleGating
import io.github.fate_grand_automata.prefs.core.PrefsCore
import io.github.fate_grand_automata.scripts.enums.GameServers
import io.github.fate_grand_automata.ui.icon
import io.github.fate_grand_automata.ui.prefs.ListPreference
import io.github.fate_grand_automata.ui.prefs.StepperPreference
import io.github.fate_grand_automata.ui.prefs.SwitchPreference
import io.github.fate_grand_automata.ui.prefs.remember
import io.github.fate_grand_automata.util.stringRes

fun SettingsEntries.battleGroup(vm: SettingsViewModel) {
    val prefs = vm.prefsCore
    item {
        prefs.gameServerRaw.ListPreference(
            title = stringResource(R.string.p_game_server),
            hint = stringResource(R.string.p_game_server_summary),
            icon = icon(Icons.Default.Public),
            entries =
            mapOf(PrefsCore.GAME_SERVER_AUTO_DETECT to stringResource(R.string.p_game_server_auto_detect))
                .plus(
                    GameServers.values.associate {
                        it.serialize() to stringResource(it.stringRes)
                    },
                ),
        )
    }

    item {
        prefs.storySkip.SwitchPreference(
            title = stringResource(R.string.p_story_skip),
            summary = stringResource(R.string.p_story_skip_summary),
            icon = icon(Icons.Default.FastForward),
        )
    }

    item {
        prefs.withdrawEnabled.SwitchPreference(
            title = stringResource(R.string.p_enable_withdraw),
            summary = stringResource(R.string.p_enable_withdraw_summary),
            icon = icon(R.drawable.ic_exit_run),
        )
    }

    item {
        prefs.stopOnCEGet.SwitchPreference(
            title = stringResource(R.string.p_stop_on_ce_get),
            summary = stringResource(R.string.p_stop_on_ce_get_summary),
            icon = icon(R.drawable.ic_card),
        )
    }

    item {
        prefs.stopOnFirstClearRewards.SwitchPreference(
            title = stringResource(R.string.p_stop_on_first_clear_rewards),
            summary = stringResource(R.string.p_stop_on_first_clear_rewards_summary),
            icon = icon(R.drawable.ic_gift),
        )
    }

    item(
        // Only changes the drop screenshots, so it's indented below them and hidden while they're off
        below = {
            val screenshotDrops by prefs.screenshotDrops.remember()

            AnimatedVisibility(screenshotDrops) {
                prefs.screenshotDropsUnmodified.SwitchPreference(
                    title = stringResource(R.string.p_screenshot_drops_unmodified),
                    summary = stringResource(R.string.p_screenshot_drops_unmodified_summary),
                    icon = icon(Icons.Default.CropFree),
                    modifier = Modifier
                        .padding(start = 40.dp),
                )
            }
        },
    ) {
        val rootDirName by vm.storageSummary
        val screenshotDropsSummary = if (rootDirName != null) {
            stringResource(R.string.p_screenshot_drops_summary_with_path, rootDirName!!)
        } else {
            stringResource(R.string.p_screenshot_drops_summary_no_storage)
        }

        prefs.screenshotDrops.SwitchPreference(
            title = stringResource(R.string.p_screenshot_drops),
            summary = screenshotDropsSummary,
            icon = icon(Icons.Default.Inventory2),
        )
    }

    item {
        prefs.screenshotBond.SwitchPreference(
            title = stringResource(R.string.p_screenshot_bond),
            summary = stringResource(R.string.p_screenshot_bond_summary),
            icon = icon(Icons.Default.FavoriteBorder),
        )
    }

    item {
        prefs.stopOnBondLevelUp.SwitchPreference(
            title = stringResource(R.string.p_stop_on_bond_level_up),
            summary = stringResource(R.string.p_stop_on_bond_level_up_summary),
            icon = icon(Icons.Default.FavoriteBorder),
        )
    }

    item {
        prefs.autoSendFriendRequest.SwitchPreference(
            title = stringResource(R.string.p_auto_send_friend_request),
            summary = stringResource(R.string.p_auto_send_friend_request_summary),
            icon = icon(Icons.Default.FavoriteBorder),
        )
    }

    item {
        prefs.hideSQInAPResources.SwitchPreference(
            title = stringResource(R.string.p_hide_sq_in_resource),
            summary = stringResource(R.string.p_hide_sq_in_resource_summary),
            icon = icon(R.drawable.ic_apple),
        )
    }

    item {
        prefs.skipServantFaceCardCheck.SwitchPreference(
            title = stringResource(R.string.p_skip_servant_face_checks),
            summary = stringResource(R.string.p_skip_servant_face_checks_summary),
            icon = icon(Icons.Default.NoAccounts),
        )
    }

    item {
        prefs.treatSupportLikeOwnServant.SwitchPreference(
            title = stringResource(R.string.p_treat_support_like_own_servant),
            summary = stringResource(R.string.p_treat_support_like_own_servant_summary),
            icon = icon(R.drawable.ic_biceps),
        )
    }

    item {
        val gameServerRaw by prefs.gameServerRaw.remember()
        val parsedServer = GameServers.values.find { it.serialize() == gameServerRaw }
        val isBetterFgo = gameServerRaw == PrefsCore.GAME_SERVER_AUTO_DETECT || (parsedServer?.betterFgo == true)

        AnimatedVisibility(isBetterFgo) {
            prefs.tapDuringNpAnimation.SwitchPreference(
                title = stringResource(R.string.p_tap_during_np_animation),
                summary = stringResource(R.string.p_tap_during_np_animation_summary),
                icon = icon(Icons.Default.TouchApp),
            )
        }
    }

    item {
        prefs.useExFeatures.SwitchPreference(
            title = stringResource(R.string.p_use_ex_features),
            summary = stringResource(R.string.p_use_ex_features_summary),
            icon = icon(Icons.Default.TouchApp),
        )
    }

    item {
        prefs.manualRecoveryOnScriptFailure.SwitchPreference(
            title = stringResource(R.string.p_manual_recovery_on_script_failure),
            summary = stringResource(R.string.p_manual_recovery_on_script_failure_summary),
            icon = icon(Icons.Default.TouchApp),
        )
    }

    item(
        // Threshold stepper is indented below the toggle and hidden while detection is off.
        below = {
            val enableStuckDetection by prefs.enableStuckDetection.remember()

            AnimatedVisibility(enableStuckDetection) {
                prefs.stuckDetectionThreshold.StepperPreference(
                    title = stringResource(R.string.p_stuck_detection_threshold),
                    valueRange = 1..60,
                    modifier = Modifier
                        .padding(start = 40.dp),
                )
            }
        },
    ) {
        prefs.enableStuckDetection.SwitchPreference(
            title = stringResource(R.string.p_enable_stuck_detection),
            summary = stringResource(R.string.p_enable_stuck_detection_summary),
            icon = icon(Icons.Default.TouchApp),
        )
    }

    item {
        prefs.useAiSkillFallback.SwitchPreference(
            title = stringResource(R.string.p_use_ai_skill_fallback),
            summary = stringResource(R.string.p_use_ai_skill_fallback_summary),
            icon = icon(Icons.Default.TouchApp),
        )
    }

    item {
        val openRouterKey by prefs.llmOpenRouterKey.remember()
        val geminiKey by prefs.llmGeminiKey.remember()
        val groqKey by prefs.llmGroqKey.remember()
        val customUrl by prefs.llmCustomUrl.remember()
        val llmConfigured = ScriptsModuleGating.hasLlmKey(openRouterKey, geminiKey, groqKey, customUrl)

        // Global toggle — the planner replaces the AutoSkill script for every battle config,
        // so it lives in the main settings next to the other AI battle options.
        AnimatedVisibility(llmConfigured) {
            prefs.useAiAutoMode.SwitchPreference(
                title = stringResource(R.string.p_use_ai_auto_mode),
                summary = stringResource(R.string.p_use_ai_auto_mode_summary),
                icon = icon(Icons.Default.TouchApp),
            )
        }
    }

    item {
        val useExFeatures by prefs.useExFeatures.remember()

        // AI Assist Mode: preset runs first; AI fills gaps. Only meaningful when EX is on.
        // Default OFF — must be explicitly enabled by the user.
        AnimatedVisibility(useExFeatures) {
            prefs.useAiAssistMode.SwitchPreference(
                title = stringResource(R.string.p_ai_assist_mode),
                summary = stringResource(R.string.p_ai_assist_mode_summary),
                icon = icon(Icons.Default.TouchApp),
            )
        }

        // EX-Off Fallback: spam available skills on unconfigured turns. Default OFF.
        // When OFF, turns with no preset moves are skill-less (upstream behaviour).
        AnimatedVisibility(!useExFeatures) {
            prefs.useExOffFallback.SwitchPreference(
                title = stringResource(R.string.p_ex_off_fallback),
                summary = stringResource(R.string.p_ex_off_fallback_summary),
                icon = icon(Icons.Default.TouchApp),
            )
        }
    }

    item {
        val openRouterKey by prefs.llmOpenRouterKey.remember()
        val geminiKey by prefs.llmGeminiKey.remember()
        val groqKey by prefs.llmGroqKey.remember()
        val customUrl by prefs.llmCustomUrl.remember()
        val llmConfigured = ScriptsModuleGating.hasLlmKey(openRouterKey, geminiKey, groqKey, customUrl)

        // Spam V2: AI fills in turns the AutoSkill command string does not cover.
        // Only meaningful when an LLM is configured.
        AnimatedVisibility(llmConfigured) {
            prefs.useSpamV2.SwitchPreference(
                title = stringResource(R.string.use_spam_v2),
                summary = stringResource(R.string.use_spam_v2_summary),
                icon = icon(Icons.Default.TouchApp),
            )
        }
    }

    item {
        prefs.autoUseTeapot.SwitchPreference(
            title = stringResource(R.string.p_auto_use_teapot),
            summary = stringResource(R.string.p_auto_use_teapot_summary),
            icon = icon(Icons.Default.TouchApp),
        )
    }

    item {
        prefs.autoUseStormPod.SwitchPreference(
            title = stringResource(R.string.p_auto_use_storm_pod),
            summary = stringResource(R.string.p_auto_use_storm_pod_summary),
            icon = icon(Icons.Default.TouchApp),
        )
    }
}
