package com.mhaefele.gridiron.api.ai.dto

/**
 * Curriculum outcome on the harness — independent of the coach-window play cutoff.
 *
 * [US] / [DISTRACTED] / [UNGRADED] appear as soon as those [com.mhaefele.gridiron.model.TrainingDrillStatus]
 * finals stick (mid-window OK). [THEM] when [com.mhaefele.gridiron.model.TrainingDrillStatus.CLOSED]
 * meets play cutoff / match end (CLOSED itself may stick earlier; outcome waits). Null while
 * drill [com.mhaefele.gridiron.model.TrainingDrillStatus.isInProgress] or CLOSED mid-window.
 */
enum class AiTrainingOutcome {
    /** Lesson solved ([com.mhaefele.gridiron.model.TrainingDrillStatus.PASS]). */
    US,

    /** Missed the lesson ([com.mhaefele.gridiron.model.TrainingDrillStatus.CLOSED] at play cutoff). */
    THEM,

    /** Draw — wrong-lesson score or path dry ([com.mhaefele.gridiron.model.TrainingDrillStatus.DISTRACTED]). */
    DISTRACTED,

    /**
     * Draw — exposure episode with no grade oracle
     * ([com.mhaefele.gridiron.model.TrainingDrillStatus.UNGRADED]). Not a fail; not DISTRACTED.
     */
    UNGRADED,
}
