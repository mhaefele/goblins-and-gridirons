package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchProgress
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.shared.TeamSide

/**
 * Submit-time curriculum grades for training episodes.
 *
 * Owns: [finalDrillStatus] (isPass / TD policy / lesson-path PASS) and opening-turn score
 * stamp → score-threshold grade ([DISTRACTED] for claims, [PASS] for BlindSpot).
 *
 * Play-end clocks and [com.mhaefele.gridiron.api.ai.dto.AiTrainingOutcome] stay in
 * [TrainingEpisodeEnd].
 */
internal object TrainingScenarioGrading {
    /**
     * Final sticky grade for one opening-turn submit, or null when this submit does not finalize.
     * [pathPassing] is [TrainingScenarios.isPassingScenarioMove] for [before] + [action].
     */
    fun finalDrillStatus(
        script: AbstractTrainingScenario,
        before: MatchState,
        after: MatchState,
        action: LegalAction,
        pathPassing: Boolean,
    ): TrainingDrillStatus? {
        if (script.isPass(before, after, action)) return TrainingDrillStatus.PASS
        else if (script.isLessonPathDistracted(before, after, action, pathPassing)) return TrainingDrillStatus.DISTRACTED
        else {
            val trainerSide = requireNotNull(before.trainingEpisode) { "finalDrillStatus requires trainingEpisode" }.trainerSide
            if (MatchProgress.touchdownScored(before.progress, after.progress, trainerSide)) {
                return when (script.touchdownPassPolicy) {
                    TouchdownPassPolicy.ANY      -> TrainingDrillStatus.PASS
                    TouchdownPassPolicy.RUN_ONLY -> if (action is LegalAction.Run) TrainingDrillStatus.PASS else TrainingDrillStatus.DISTRACTED
                    TouchdownPassPolicy.NEVER    -> null
                }
            } else if (script.passOnLessonPathSubmit && pathPassing) {
                return TrainingDrillStatus.PASS
            } else {
                return null
            }
        }
    }

    fun afterDrillStatusUpdate(script: AbstractTrainingScenario, after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        val withEndScore = recordOpeningTurnEndScore(after, episode)
        return maybeGradeOpeningTurnScore(script, after, withEndScore)
    }

    private fun recordOpeningTurnEndScore(after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.openingTurnEndScoreUs != null) return episode
        else if (after.progress.turnNumber <= episode.openingTurnNumber) return episode
        else return episode.copy(openingTurnEndScoreUs = trainerScore(after, episode))
    }

    /**
     * Opening-turn score threshold while still live (incl. PATH_DRIED / OFF_PATH / EXPOSURE):
     * claim wrong-lesson → [DISTRACTED]; BlindSpot → [PASS] when [AbstractTrainingScenario.openingTurnScoreGainGradesPass].
     */
    private fun maybeGradeOpeningTurnScore(script: AbstractTrainingScenario, state: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (!episode.drillStatus.isInProgress) return episode
        else if (!openingTurnScoreGainMeetsExpected(script, episode, state)) return episode
        else {
            val grade = if (script.openingTurnScoreGainGradesPass) {
                TrainingDrillStatus.PASS
            } else {
                TrainingDrillStatus.DISTRACTED
            }
            return episode.copy(drillStatus = grade)
        }
    }

    private fun openingTurnScoreGainMeetsExpected(script: AbstractTrainingScenario, episode: TrainingEpisodeConfig, state: MatchState): Boolean {
        val end = episode.openingTurnEndScoreUs ?: return false
        val expected = script.expectedOpeningTurnPoints(state) ?: return false
        return end - episode.openingTurnStartScoreUs >= expected
    }

    private fun trainerScore(state: MatchState, episode: TrainingEpisodeConfig): Int =
        when (episode.trainerSide) {
            TeamSide.HOME -> state.progress.homeScore.points
            TeamSide.AWAY -> state.progress.awayScore.points
        }
}
