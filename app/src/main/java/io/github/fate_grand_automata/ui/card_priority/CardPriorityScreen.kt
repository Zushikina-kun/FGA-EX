package io.github.fate_grand_automata.ui.card_priority

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.fate_grand_automata.ui.prefs.remember

@Composable
fun CardPriorityScreen(vm: CardPriorityViewModel = viewModel()) {
    // Use remember() so the AI card picker warning re-renders reactively when the pref changes.
    val useAiCardPicker by vm.battleConfig.useAiCardPicker.remember()
    val useExFeatures by vm.useExFeatures.collectAsState(false)

    CardPriorityView(
        items = vm.cardPriorityItems,
        useAiCardPicker = useAiCardPicker,
        useExFeatures = useExFeatures,
    )

    DisposableEffect(vm) {
        onDispose {
            vm.save()
        }
    }
}
