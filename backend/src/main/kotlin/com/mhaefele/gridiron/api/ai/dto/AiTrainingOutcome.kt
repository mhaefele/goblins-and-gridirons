package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.model.TrainingDrillResult

/**
 * Harness-relative win/loss/draw for a training episode.
 *
 * Conversion from domain [TrainingDrillResult] lives here (AI wire) — not in the
 * training curriculum package. Specific terminal **reason** is
 * [AiHarnessStepDto.trainingTerminal] (PASS / CLOSED / LEFT_PATH / …).
 *
 * All three appear as soon as the sticky final sticks. Null while the drill is live.
 */
enum class AiTrainingOutcome {
    /** Win — [com.mhaefele.gridiron.model.TrainingDrillStatus.PASS]. */
    US,

    /** Loss — [com.mhaefele.gridiron.model.TrainingDrillStatus.CLOSED]. */
    THEM,

    /**
     * Draw — any draw terminal (LEFT_PATH, PATH_EMPTY, BUDGET_DOOMED, WRONG_LESSON,
     * BAD_TD, UNGRADED, …). Dumps use [AiHarnessStepDto.trainingTerminal] for which one.
     */
    DRAW,
    ;

    companion object {
        fun from(result: TrainingDrillResult): AiTrainingOutcome = when (result) {
            TrainingDrillResult.WIN  -> US
            TrainingDrillResult.LOSS -> THEM
            TrainingDrillResult.DRAW -> DRAW
        }
    }
}
