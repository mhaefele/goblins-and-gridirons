package com.mhaefele.gridiron.api.ai.dto

/**
 * Harness win/loss/draw for a training episode — derived from sticky
 * [com.mhaefele.gridiron.model.TrainingDrillStatus.result].
 *
 * The specific terminal **reason** is [AiHarnessStepDto.trainingTerminal] (PASS / CLOSED /
 * LEFT_PATH / PATH_EMPTY / …). This enum is only the result type (relative US/THEM/DRAW).
 *
 * [US] / [DRAW] appear as soon as those finals stick (mid-window OK). [THEM] when
 * [com.mhaefele.gridiron.model.TrainingDrillStatus.CLOSED] meets play cutoff / match end
 * (CLOSED itself may stick earlier; outcome waits). Null while the drill is live or CLOSED
 * mid-window.
 */
enum class AiTrainingOutcome {
    /** Win — [com.mhaefele.gridiron.model.TrainingDrillStatus.PASS]. */
    US,

    /** Loss — [com.mhaefele.gridiron.model.TrainingDrillStatus.CLOSED] at play cutoff. */
    THEM,

    /**
     * Draw — any draw terminal (LEFT_PATH, PATH_EMPTY, BUDGET_DOOMED, WRONG_LESSON,
     * BAD_TD, UNGRADED, …). Dumps use [AiHarnessStepDto.trainingTerminal] for which one.
     */
    DRAW,
}
