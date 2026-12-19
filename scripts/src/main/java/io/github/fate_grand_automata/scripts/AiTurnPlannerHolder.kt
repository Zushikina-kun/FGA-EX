package io.github.fate_grand_automata.scripts

/** Wrapper so Hilt can inject a nullable [IAiTurnPlanner] without requiring `@Nullable` annotations. */
data class AiTurnPlannerHolder(val planner: IAiTurnPlanner?)
