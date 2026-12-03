package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.Score
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.addTouchdown
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.Path
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.support.matchState
import com.mhaefele.gridiron.support.withScores
import com.mhaefele.gridiron.support.withTurnNumber
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class OpeningTurnDrillStatusTest {
    private val markedRun = MarkedRunTrainingScenario()
    private val tdRun = TdRunTrainingScenario()
    private val looseBallRun = LooseBallRunTrainingScenario()
    private val stripAndScore = StripAndScoreTrainingScenario()

    @Test
    fun `submit grading does not PASS on a touchdown after the opening coach turn`() {
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.MARKED_RUN,
            difficulty = 4,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
        )
        val pastOpening = matchState(trainingEpisode = episode).withTurnNumber(2)
        // Writer sticks the final from turn advance — readers then see !inProgress.
        val closedEp = TrainingDrillGrader.afterLegalMenu(markedRun, pastOpening, hasPassingLegalOnMenu = true)
        assertThat(closedEp.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        val before = pastOpening.copy(trainingEpisode = closedEp)
        val after = before.copy(progress = before.progress.addTouchdown(TeamSide.HOME))
        val action = LegalAction.Run(PlayerId("home-1"), Path(listOf(Coordinate(9, 14), Coordinate(9, 15))))

        assertThat(before.isTrainingLessonInProgress()).isFalse()
        assertThat(gradeAfterPlay(markedRun, before, after, action)).isEqualTo(TrainingDrillStatus.CLOSED)
        assertThat(gradeAfterPlay(tdRun, before, after, action)).isEqualTo(TrainingDrillStatus.CLOSED)
    }

    @Test
    fun `afterSubmit PASSes on opening-turn Run touchdown`() {
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.TD_RUN,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
        )
        val before = matchState(trainingEpisode = episode)
        val after = before.copy(progress = before.progress.addTouchdown(TeamSide.HOME))
        val action = LegalAction.Run(PlayerId("home-1"), Path(listOf(Coordinate(9, 14), Coordinate(9, 15))))

        assertThat(gradeAfterPlay(tdRun, before, after, action)).isEqualTo(TrainingDrillStatus.PASS)
        assertThat(gradeAfterPlay(markedRun, before, after, action)).isEqualTo(TrainingDrillStatus.PASS)
        val looseBefore = before.copy(trainingEpisode = episode.copy(scenario = TrainingScenarioEnum.LOOSE_BALL_RUN))
        val looseAfter = after.copy(trainingEpisode = looseBefore.trainingEpisode)
        assertThat(gradeAfterPlay(looseBallRun, looseBefore, looseAfter, action)).isEqualTo(TrainingDrillStatus.PASS)
    }

    @Test
    fun `afterSubmit BAD_TD on opening-turn non-Run touchdown`() {
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.TD_RUN,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
        )
        val before = matchState(trainingEpisode = episode)
        val after = before.copy(progress = before.progress.addTouchdown(TeamSide.HOME))
        val action = LegalAction.Block(PlayerId("home-1"), Coordinate(9, 15), blockDiceCount = 1)

        assertThat(gradeAfterPlay(tdRun, before, after, action)).isEqualTo(TrainingDrillStatus.BAD_TD)
        assertThat(gradeAfterPlay(markedRun, before, after, action)).isEqualTo(TrainingDrillStatus.BAD_TD)
        val looseBefore = before.copy(trainingEpisode = episode.copy(scenario = TrainingScenarioEnum.LOOSE_BALL_RUN))
        val looseAfter = after.copy(trainingEpisode = looseBefore.trainingEpisode)
        assertThat(gradeAfterPlay(looseBallRun, looseBefore, looseAfter, action)).isEqualTo(TrainingDrillStatus.BAD_TD)
    }

    @Test
    fun `submit grading does not PASS on expected opening move after the opening coach turn`() {
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.STRIP_AND_SCORE,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
        )
        val pastOpening = matchState(trainingEpisode = episode).withTurnNumber(2)
        val closedEp = TrainingDrillGrader.afterLegalMenu(stripAndScore, pastOpening, hasPassingLegalOnMenu = true)
        assertThat(closedEp.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        val before = pastOpening.copy(trainingEpisode = closedEp)
        val action = LegalAction.Block(PlayerId("home-1"), Coordinate(3, 3), blockDiceCount = 1)

        assertThat(before.isTrainingLessonInProgress()).isFalse()
        assertThat(gradeAfterPlay(stripAndScore, before, before, action)).isEqualTo(TrainingDrillStatus.CLOSED)
    }

    @Test
    fun `BlindSpot SCORE touchdown does not PASS — points oracle only`() {
        val blindSpotScore = BlindSpotScoreTrainingScenario()
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.BLINDSPOT_SCORE,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
            drillStatus = TrainingDrillStatus.EXPOSURE,
            openingTurnScoreGainTarget = 6,
            openingTurnStartScoreUs = 0,
        )
        val before = matchState(trainingEpisode = episode)
        val after = before.copy(progress = before.progress.addTouchdown(TeamSide.HOME))
        val action = LegalAction.Run(PlayerId("home-1"), Path(listOf(Coordinate(9, 14), Coordinate(9, 15))))

        val mid = TrainingDrillGrader.afterSubmit(blindSpotScore, before, after, action, wasPassing = false, lessonGradeOpen = before.isTrainingLessonInProgress())
        assertThat(mid.drillStatus).isEqualTo(TrainingDrillStatus.EXPOSURE)
        // Short of target when coach turn ends with only 1 point.
        val turnOver = after.copy(
            progress = after.progress.copy(turnNumber = 2, homeScore = Score(1)),
            trainingEpisode = mid.copy(openingTurnEndScoreUs = null),
        )
        val closed = TrainingDrillGrader.afterLegalMenu(blindSpotScore, turnOver, hasPassingLegalOnMenu = true)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        assertThat(closed.drillTerminalWhy).isEqualTo("Expected 6 points but only got 1")
    }

    @Test
    fun `BlindSpot SCORE meets points target PASSes — claimed card is not a lying THEM`() {
        val blindSpotScore = BlindSpotScoreTrainingScenario()
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.BLINDSPOT_SCORE,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = 1,
            drillStatus = TrainingDrillStatus.EXPOSURE,
            openingTurnStartScoreUs = 0,
            openingTurnScoreGainTarget = 2,
        )
        val scored = matchState(trainingEpisode = episode).withTurnNumber(2).withScores(2, 0)
        val turnOver = scored.copy(progress = scored.progress.copy(homeChallengeCards = 1))
        val graded = TrainingDrillGrader.afterLegalMenu(blindSpotScore, turnOver, hasPassingLegalOnMenu = true)
        assertThat(graded.drillStatus).isEqualTo(TrainingDrillStatus.PASS)
        assertThat(graded.drillTerminalWhy).isEqualTo("Expected 2 points and got 2")
    }

    /** One [TrainingDrillGrader.afterSubmit] — same entry TrainingScenarios.afterPlay uses. */
    private fun gradeAfterPlay(
        script: AbstractTrainingScenario,
        before: MatchState,
        after: MatchState,
        action: LegalAction,
    ): TrainingDrillStatus =
        TrainingDrillGrader.afterSubmit(script, before, after, action, wasPassing = false, lessonGradeOpen = before.isTrainingLessonInProgress()).drillStatus
}
