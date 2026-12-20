package io.github.fate_grand_automata.scripts.enums

enum class BraveChainEnum {
    None,
    WithNP,
    Always,
    Avoid,
    BraveChainPriority, // Brave chain if any servant has 3 cards, else fall through to None
    MightyChainPriority, // Q+A+B if all three types available, else fall through to None
    QuickFirst, // Quick card first if any Quick exists, else fall through to None
}
