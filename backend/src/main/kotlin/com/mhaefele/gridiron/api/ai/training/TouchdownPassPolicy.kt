package com.mhaefele.gridiron.api.ai.training

/**
 * How a trainer touchdown on the opening turn finalizes [com.mhaefele.gridiron.model.TrainingDrillStatus].
 * Owned by [TrainingScenarios] / [TrainingDrillGrader] — scenarios only pick a policy.
 */
internal enum class TouchdownPassPolicy {
    /** Any trainer TD → PASS. */
    ANY,

    /** Run TD → PASS; other TD shapes (Block push, Throw, …) → BAD_TD. */
    RUN_ONLY,

    /** TD does not finalize (claim drills bank cards via [AbstractTrainingScenario.isPass]). */
    NEVER,
}
