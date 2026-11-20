package com.mhaefele.gridiron.api.ai.training

/**
 * Coach-turn window for scenario episodes (harness + expert export) — how long PPO may play
 * before the episode ends / distracts. Separate from lesson-path length
 * ([AbstractTrainingScenario.expectedBudgetedActions]).
 * Difficulties 0–3: trainer's turn only (more first-move repetition).
 * Difficulties 4–5: six coach turns (opponent replies / board context).
 * Drill PASS is only evaluated on the opening coach turn ([TrainingScenarioGrading.finalDrillStatus]).
 */
fun scenarioCoachTurnWindow(difficulty: Int): Int =
    if (difficulty <= 3) 1 else 6
