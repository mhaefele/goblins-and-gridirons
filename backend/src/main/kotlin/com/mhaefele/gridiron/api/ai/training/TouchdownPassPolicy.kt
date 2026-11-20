package com.mhaefele.gridiron.api.ai.training

/**
 * How a trainer touchdown on the opening turn finalizes [com.mhaefele.gridiron.model.TrainingDrillStatus].
 * Owned by [TrainingScenarios] / [TrainingScenarioGrading] — scenarios only pick a policy.
 */
enum class TouchdownPassPolicy {
    /** Any trainer TD → PASS. */
    ANY,

    /** Run TD → PASS; other TD shapes (Block push, Throw, …) → DISTRACTED. */
    RUN_ONLY,

    /** TD does not finalize (claim drills bank cards via [AbstractTrainingScenario.isPass]). */
    NEVER,
}
