package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.ai.dto.AiTrainingOutcome
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig

/** Pure training-episode end helpers — no side session store. */
object TrainingEpisodeEnd {
    fun isCoachWindowExceeded(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        return state.progress.turnNumber >= episode.openingTurnNumber + scenarioCoachTurnWindow(episode.difficulty)
    }

    /** Synthetic coach-window end while the match is still live (play cutoff — not grade cutoff). */
    fun trainingEpisodeEnded(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (state.isGameEnded()) return false
        else return isCoachWindowExceeded(state)
    }

    /**
     * Curriculum grade on the harness (grade clock).
     *
     * - [AiTrainingOutcome.US] / [AiTrainingOutcome.DISTRACTED] as soon as those finals stick.
     * - [AiTrainingOutcome.THEM] when [TrainingDrillStatus.FAIL] sticks.
     * - Null while [TrainingDrillStatus.isInProgress] and play has not ended.
     * - At play end, unfinished live states finalize: [TrainingDrillStatus.PATH_DRIED] → DISTRACTED;
     *   [ON_PATH] / [OFF_PATH] / [EXPOSURE] → THEM.
     */
    fun trainingOutcome(state: MatchState): AiTrainingOutcome? {
        val episode = state.trainingEpisode ?: return null
        outcomeForStatus(episode.drillStatus)?.let { return it }
        if (!state.isGameEnded() && !trainingEpisodeEnded(state)) return null
        return when (episode.drillStatus) {
            TrainingDrillStatus.PATH_DRIED -> AiTrainingOutcome.DISTRACTED
            TrainingDrillStatus.ON_PATH,
            TrainingDrillStatus.OFF_PATH,
            TrainingDrillStatus.EXPOSURE,
                                           -> AiTrainingOutcome.THEM
            TrainingDrillStatus.PASS       -> AiTrainingOutcome.US
            TrainingDrillStatus.DISTRACTED -> AiTrainingOutcome.DISTRACTED
            TrainingDrillStatus.FAIL       -> AiTrainingOutcome.THEM
        }
    }

    /**
     * Persist play-end finalize into [TrainingEpisodeConfig.drillStatus] when the coach window /
     * match end hits while still live (so status matches [trainingOutcome]).
     */
    fun finalizeDrillStatusAtPlayEnd(episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.drillStatus.isFinal) return episode
        else {
            val final = when (episode.drillStatus) {
                TrainingDrillStatus.PATH_DRIED -> TrainingDrillStatus.DISTRACTED
                TrainingDrillStatus.ON_PATH,
                TrainingDrillStatus.OFF_PATH,
                TrainingDrillStatus.EXPOSURE,
                     -> TrainingDrillStatus.FAIL
                else -> return episode
            }
            return episode.copy(drillStatus = final)
        }
    }

    private fun outcomeForStatus(status: TrainingDrillStatus): AiTrainingOutcome? = when (status) {
        TrainingDrillStatus.PASS       -> AiTrainingOutcome.US
        TrainingDrillStatus.DISTRACTED -> AiTrainingOutcome.DISTRACTED
        TrainingDrillStatus.FAIL       -> AiTrainingOutcome.THEM
        else                           -> null
    }
}
