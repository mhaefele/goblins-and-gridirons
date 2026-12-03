package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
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
    fun `afterSubmit does not PASS on expected opening move after the episode opening turn`() {
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.STRIP_AND_SCORE,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
        )
        val before = matchState(trainingEpisode = episode).withTurnNumber(2)
        val action = LegalAction.Block(PlayerId("home-1"), Coordinate(3, 3), blockDiceCount = 1)

        assertThat(before.progress.turnNumber).isGreaterThan(before.trainingEpisode!!.openingTurnNumber)
        // Coach turn already over — incomplete close, not a late strip PASS.
        assertThat(TrainingDrillGrader.afterSubmit(scenario, before, before, action, wasPassing = false, lessonGradeOpen = false).drillStatus)
            .isEqualTo(TrainingDrillStatus.CLOSED)
    }
}
