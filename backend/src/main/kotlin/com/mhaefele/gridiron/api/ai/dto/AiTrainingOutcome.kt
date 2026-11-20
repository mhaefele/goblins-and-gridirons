package com.mhaefele.gridiron.api.ai.dto

/**
 * Curriculum outcome on the harness — independent of the coach-window play cutoff.
 *
 * [US] / [DISTRACTED] appear as soon as [com.mhaefele.gridiron.model.TrainingDrillStatus] finals
 * stick (mid-window OK). [THEM] when [TrainingDrillStatus.FAIL] sticks (typically play-end
 * finalize of off-path / incomplete). Null while drill [TrainingDrillStatus.isInProgress].
 */
enum class AiTrainingOutcome {
    /** Lesson solved ([com.mhaefele.gridiron.model.TrainingDrillStatus.PASS]). */
    US,

    /** Missed the lesson / failed ([com.mhaefele.gridiron.model.TrainingDrillStatus.FAIL]). */
    THEM,

    /** Draw — wrong-lesson score or path-dried play-end ([com.mhaefele.gridiron.model.TrainingDrillStatus.DISTRACTED]). */
    DISTRACTED,
}
