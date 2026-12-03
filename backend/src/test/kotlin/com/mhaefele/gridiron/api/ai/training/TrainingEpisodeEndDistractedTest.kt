package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.ai.dto.AiTrainingOutcome
import com.mhaefele.gridiron.api.ai.training.claim.ChallengeClaimTableau
import com.mhaefele.gridiron.model.MatchResult
import com.mhaefele.gridiron.model.Score
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.support.matchState
import com.mhaefele.gridiron.support.withTurnNumber
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class TrainingEpisodeEndDistractedTest {
    private val pushForward = com.mhaefele.gridiron.api.ai.training.claim.scenario.ClaimPushForwardTrainingScenario()

    @Test
    fun `DISTRACTED maps to AiTrainingOutcome DISTRACTED`() {
        val state = scenarioState(
            drillStatus = TrainingDrillStatus.DISTRACTED,
            difficulty = 4,
        )
        // d4 window = 6 coach turns from OPENING_TURN (3) → ended at turn >= 9.
        val closed = state.copy(progress = state.progress.copy(turnNumber = 9))
        assertThat(TrainingEpisodeEnd.trainingOutcome(closed)).isEqualTo(AiTrainingOutcome.DISTRACTED)
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(closed)).isTrue()
    }

    @Test
    fun `DISTRACTED on match end mid-window still grades without coach-window flag`() {
        val state = scenarioState(
            drillStatus = TrainingDrillStatus.DISTRACTED,
            difficulty = 5,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        val matchEnded = state.copy(progress = state.progress.copy(result = MatchResult.PointsVictory(TeamSide.HOME)))
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(matchEnded)).isFalse()
        assertThat(TrainingEpisodeEnd.trainingOutcome(matchEnded)).isEqualTo(AiTrainingOutcome.DISTRACTED)
    }

    @Test
    fun `PASS maps to US while coach window is still open`() {
        val state = scenarioState(drillStatus = TrainingDrillStatus.PASS)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(state)).isFalse()
        assertThat(TrainingEpisodeEnd.trainingOutcome(state)).isEqualTo(AiTrainingOutcome.US)
    }

    @Test
    fun `ON_PATH stays null while lesson open`() {
        val open = scenarioState(drillStatus = TrainingDrillStatus.ON_PATH)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        assertThat(TrainingEpisodeEnd.trainingOutcome(open)).isNull()
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(open)).isFalse()
        assertThat(TrainingEpisodeEnd.isLessonGradeOpen(open)).isTrue()
    }

    @Test
    fun `opening turn over sticks CLOSED without THEM until window end`() {
        val afterOpening = scenarioState(drillStatus = TrainingDrillStatus.ON_PATH, difficulty = 4)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        assertThat(TrainingEpisodeEnd.isLessonGradeOpen(afterOpening)).isFalse()
        val closed = TrainingEpisodeEnd.finalizeIfLessonClosed(afterOpening)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        val midWindow = afterOpening.copy(trainingEpisode = closed)
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(midWindow)).isFalse()
        assertThat(TrainingEpisodeEnd.trainingOutcome(midWindow)).isNull()
        val windowEnd = midWindow.withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 6)
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(windowEnd)).isTrue()
        assertThat(TrainingEpisodeEnd.trainingOutcome(windowEnd)).isEqualTo(AiTrainingOutcome.THEM)
    }

    @Test
    fun `PATH_DRIED at lesson close maps to DISTRACTED not CLOSED`() {
        val dried = scenarioState(drillStatus = TrainingDrillStatus.PATH_DRIED, difficulty = 0)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        assertThat(TrainingEpisodeEnd.finalizeIfLessonClosed(dried).drillStatus)
            .isEqualTo(TrainingDrillStatus.DISTRACTED)
        assertThat(TrainingEpisodeEnd.trainingOutcome(dried.copy(trainingEpisode = dried.trainingEpisode!!.copy(drillStatus = TrainingDrillStatus.DISTRACTED))))
            .isEqualTo(AiTrainingOutcome.DISTRACTED)
    }

    @Test
    fun `ungradeable EXPOSURE close is UNGRADED draw not CLOSED THEM or DISTRACTED`() {
        val afterOpening = scenarioState(
            drillStatus = TrainingDrillStatus.EXPOSURE,
            difficulty = 0,
            openingTurnScoreGainTarget = null,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        val closed = TrainingEpisodeEnd.finalizeIfLessonClosed(afterOpening)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.UNGRADED)
        assertThat(
            TrainingEpisodeEnd.trainingOutcome(afterOpening.copy(trainingEpisode = closed)),
        ).isEqualTo(AiTrainingOutcome.UNGRADED)
    }

    @Test
    fun `gradeable EXPOSURE miss closes CLOSED then THEM`() {
        val afterOpening = scenarioState(
            drillStatus = TrainingDrillStatus.EXPOSURE,
            difficulty = 0,
            openingTurnScoreGainTarget = 4,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        val closed = TrainingEpisodeEnd.finalizeIfLessonClosed(afterOpening)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        val windowEnd = afterOpening.copy(trainingEpisode = closed)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(windowEnd)).isTrue()
        assertThat(TrainingEpisodeEnd.trainingOutcome(windowEnd)).isEqualTo(AiTrainingOutcome.THEM)
    }

    @Test
    fun `DISTRACTED maps to AiTrainingOutcome immediately mid-window`() {
        val open = scenarioState(drillStatus = TrainingDrillStatus.DISTRACTED)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        assertThat(TrainingEpisodeEnd.trainingEpisodeEnded(open)).isFalse()
        assertThat(TrainingEpisodeEnd.trainingOutcome(open)).isEqualTo(AiTrainingOutcome.DISTRACTED)
    }

    @Test
    fun `opening turn score gain at least focus points grades DISTRACTED`() {
        val focusPoints = ChallengeClaimCondition.PUSH_FORWARD.points
        val before = scenarioState(
            drillStatus = TrainingDrillStatus.ON_PATH,
            openingTurnStartScoreUs = 0,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        val after = before.copy(
            progress = before.progress.copy(
                turnNumber = ChallengeClaimTableau.OPENING_TURN + 1,
                homeScore = Score(points = focusPoints),
            ),
            trainingEpisode = before.trainingEpisode!!.copy(openingTurnEndScoreUs = focusPoints),
        )
        val episode = before.trainingEpisode!!
        val graded = TrainingScenarioGrading.afterDrillStatusUpdate(pushForward, after, episode)
        assertThat(graded.drillStatus).isEqualTo(TrainingDrillStatus.DISTRACTED)
        assertThat(TrainingEpisodeEnd.trainingOutcome(after.copy(trainingEpisode = graded))).isEqualTo(AiTrainingOutcome.DISTRACTED)
    }

    @Test
    fun `opening turn score gain below focus points stays in progress until window loss`() {
        val before = scenarioState(
            drillStatus = TrainingDrillStatus.ON_PATH,
            openingTurnStartScoreUs = 0,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        val after = before.copy(
            progress = before.progress.copy(
                turnNumber = ChallengeClaimTableau.OPENING_TURN + 1,
                homeScore = Score(points = 0),
            ),
            trainingEpisode = before.trainingEpisode!!.copy(openingTurnEndScoreUs = 0),
        )
        val episode = before.trainingEpisode!!
        val graded = TrainingScenarioGrading.afterDrillStatusUpdate(pushForward, after, episode)
        assertThat(graded.drillStatus).isEqualTo(TrainingDrillStatus.ON_PATH)
        val closedEp = TrainingEpisodeEnd.finalizeIfLessonClosed(after.copy(trainingEpisode = graded))
        assertThat(closedEp.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        val windowEnd = after.copy(trainingEpisode = closedEp).withTurnNumber(7)
        assertThat(TrainingEpisodeEnd.trainingOutcome(windowEnd)).isEqualTo(AiTrainingOutcome.THEM)
    }

    @Test
    fun `move the ball focus card points is one`() {
        val state = scenarioState(drillStatus = TrainingDrillStatus.ON_PATH)
        assertThat(pushForward.expectedOpeningTurnPoints(state)).isEqualTo(ChallengeClaimCondition.PUSH_FORWARD.points)
    }

    private fun scenarioState(
        drillStatus: TrainingDrillStatus,
        difficulty: Int = 0,
        openingTurnStartScoreUs: Int = 0,
        openingTurnScoreGainTarget: Int? = null,
    ) = matchState(
        trainingEpisode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.CLAIM_PUSH_FORWARD,
            difficulty = difficulty,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = ChallengeClaimTableau.OPENING_TURN,
            drillStatus = drillStatus,
            openingTurnStartScoreUs = openingTurnStartScoreUs,
            openingTurnScoreGainTarget = openingTurnScoreGainTarget,
        ),
        activeCoach = TeamSide.HOME,
    )
}
