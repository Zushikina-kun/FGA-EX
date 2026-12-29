package io.github.fate_grand_automata.scripts.enums

/**
 * Enemy servant classes visible as icons above each enemy slot on the battle screen.
 *
 * Values map 1-to-1 to the template images in [io.github.fate_grand_automata.scripts.Images]
 * (e.g. [Saber] -> [Images.EnemyClassSaber]).
 *
 * [Unknown] is returned when no class icon template matched — either the enemy has no class
 * icon, or none of the templates matched above the similarity threshold.
 */
enum class EnemyClass {
    Saber,
    Archer,
    Lancer,
    Rider,
    Caster,
    Assassin,
    Berserker,
    Ruler,
    Avenger,
    MoonCancer,
    AlterEgo,
    Foreigner,
    Pretender,
    Beast,
    Unknown,
}
