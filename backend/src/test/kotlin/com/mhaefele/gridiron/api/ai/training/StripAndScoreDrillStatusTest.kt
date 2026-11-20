package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.support.matchState
import com.mhaefele.gridiron.support.withTurnNumber
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class StripAndScoreDrillStatusTest {
    private val scenario = StripAndScoreTrainingScenario()

    @Test
    fun `submit grading skips expected-opening check after the episode opening turn`() {
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.STRIP_AND_SCORE,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
        )
        val before = matchState(trainingEpisode = episode).withTurnNumber(2)
        val action = LegalAction.Block(PlayerId("home-1"), Coordinate(3, 3), blockDiceCount = 1)

        assertThat(isTrainerOpeningTurn(before)).isFalse()
        assertThat(gradeDrillStatus(scenario, before, before, action, episode))
            .isEqualTo(TrainingDrillStatus.ON_PATH)
    }

    private fun gradeDrillStatus(
        script: AbstractTrainingScenario,
        before: MatchState,
        after: MatchState,
        action: LegalAction,
        episode: TrainingEpisodeConfig,
    ): TrainingDrillStatus {
        if (!episode.drillStatus.isInProgress || !isTrainerOpeningTurn(before)) return episode.drillStatus
        else return TrainingScenarioGrading.finalDrillStatus(script, before, after, action, pathPassing = false)
            ?: episode.drillStatus
    }

    private fun isTrainerOpeningTurn(state: MatchState): Boolean {
        val ep = state.trainingEpisode
        if (ep == null) return false
        else return state.progress.turnNumber == ep.openingTurnNumber && state.currentTurnState.activeCoach == ep.trainerSide
    }
}
