package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * BlindSpotArena JSONL exposures — hydrate + soft-mask advisor chain; PASS on opening-turn
 * score gain ≥ advisor own-turn scoreboard (no lesson-path `passingLegal`).
 *
 * Opens via [TrainingScenarios] bank path (not [buildBoard] / placement). Soft-mask is the
 * head of [com.mhaefele.gridiron.model.TrainingEpisodeConfig.softMaskActionIds]; playing it
 * drops the head in [TrainingScenarios.updatedTrainingEpisode].
 */
@Component
class BlindSpotExposureTrainingScenario : AbstractTrainingScenario() {
    override val scenario = TrainingScenarioEnum.BLINDSPOT_EXPOSURE
    override val gatesProgress = false
    override val lookaheadSolveEval = false
    override val hasPassingLessonPath = false
    override val openingTurnScoreGainGradesPass = true

    override fun buildBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide, difficulty: Int) {
        error("${scenario.name}: hydrates from BlindSpotEpisodeBank — buildBoard is unused")
    }

    override fun expectedOpeningTurnPoints(state: MatchState): Int? =
        requireTrainingEpisode(state).openingTurnScoreGainTarget

    override fun isAdditionalSoftMaskMove(
        action: LegalAction,
        state: MatchState,
        trainerSide: TeamSide,
        isOpeningMove: Boolean,
    ): Boolean {
        val current = requireTrainingEpisode(state).currentSoftMaskActionId() ?: return false
        return action.id == current
    }
}
