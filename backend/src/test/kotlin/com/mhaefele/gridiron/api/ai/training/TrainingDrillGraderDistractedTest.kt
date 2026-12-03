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
import com.mhaefele.gridiron.model.pending.OfferExtraEffort
import com.mhaefele.gridiron.support.matchState
import com.mhaefele.gridiron.support.withScores
import com.mhaefele.gridiron.support.withTurnNumber
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class TrainingDrillGraderDistractedTest {
    private val pushForward = com.mhaefele.gridiron.api.ai.training.claim.scenario.ClaimPushForwardTrainingScenario()

    @Test
    fun `LEFT_PATH maps to AiTrainingOutcome DRAW`() {
        val state = scenarioState(
            drillStatus = TrainingDrillStatus.LEFT_PATH,
            difficulty = 4,
        )
        // d4 window = 6 coach turns from OPENING_TURN (3) → ended at turn >= 9.
        val closed = state.copy(progress = state.progress.copy(turnNumber = 9))
        assertThat(TrainingDrillGrader.trainingOutcome(closed)).isEqualTo(AiTrainingOutcome.DRAW)
        assertThat(TrainingDrillGrader.trainingTerminal(closed)).isEqualTo(TrainingDrillStatus.LEFT_PATH)
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(closed)).isTrue()
    }

    @Test
    fun `LEFT_PATH on match end mid-window still grades without coach-window flag`() {
        val state = scenarioState(
            drillStatus = TrainingDrillStatus.LEFT_PATH,
            difficulty = 5,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        val matchEnded = state.copy(progress = state.progress.copy(result = MatchResult.PointsVictory(TeamSide.HOME)))
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(matchEnded)).isFalse()
        assertThat(TrainingDrillGrader.trainingOutcome(matchEnded)).isEqualTo(AiTrainingOutcome.DRAW)
        assertThat(TrainingDrillGrader.trainingTerminal(matchEnded)).isEqualTo(TrainingDrillStatus.LEFT_PATH)
    }

    @Test
    fun `PASS maps to US while coach window is still open`() {
        val state = scenarioState(drillStatus = TrainingDrillStatus.PASS)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(state)).isFalse()
        assertThat(TrainingDrillGrader.trainingOutcome(state)).isEqualTo(AiTrainingOutcome.US)
    }

    @Test
    fun `ON_PATH stays null while lesson open`() {
        val open = scenarioState(drillStatus = TrainingDrillStatus.ON_PATH)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        assertThat(TrainingDrillGrader.trainingOutcome(open)).isNull()
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(open)).isFalse()
        assertThat(TrainingDrillGrader.isLessonGradeOpen(open)).isTrue()
    }

    @Test
    fun `opening turn over sticks CLOSED without THEM until window end`() {
        val afterOpening = scenarioState(drillStatus = TrainingDrillStatus.ON_PATH, difficulty = 4)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        assertThat(TrainingDrillGrader.isLessonGradeOpen(afterOpening)).isFalse()
        val closed = TrainingDrillGrader.afterLegalMenu(pushForward, afterOpening, hasPassingLegalOnMenu = true)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        assertThat(closed.drillTerminalWhy).isEqualTo("did not claim Push Forward!")
        val midWindow = afterOpening.copy(trainingEpisode = closed)
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(midWindow)).isFalse()
        assertThat(TrainingDrillGrader.trainingOutcome(midWindow)).isNull()
        assertThat(TrainingDrillGrader.trainingOutcomeWhy(midWindow)).isNull()
        val windowEnd = midWindow.withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 6)
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(windowEnd)).isTrue()
        assertThat(TrainingDrillGrader.trainingOutcome(windowEnd)).isEqualTo(AiTrainingOutcome.THEM)
        assertThat(TrainingDrillGrader.trainingOutcomeWhy(windowEnd)).isEqualTo("did not claim Push Forward!")
    }

    @Test
    fun `PATH_DRIED at lesson close maps to PATH_EMPTY not CLOSED`() {
        val dried = scenarioState(drillStatus = TrainingDrillStatus.PATH_DRIED, difficulty = 0)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        val closed = TrainingDrillGrader.afterLegalMenu(pushForward, dried, hasPassingLegalOnMenu = true)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.PATH_EMPTY)
        assertThat(TrainingDrillGrader.trainingOutcome(dried.copy(trainingEpisode = closed)))
            .isEqualTo(AiTrainingOutcome.DRAW)
        assertThat(TrainingDrillGrader.trainingTerminal(dried.copy(trainingEpisode = closed)))
            .isEqualTo(TrainingDrillStatus.PATH_EMPTY)
    }

    @Test
    fun `ungradeable EXPOSURE close is UNGRADED draw not CLOSED THEM`() {
        val afterOpening = scenarioState(
            drillStatus = TrainingDrillStatus.EXPOSURE,
            difficulty = 0,
            openingTurnScoreGainTarget = null,
            scenario = TrainingScenarioEnum.BLINDSPOT_EXPOSURE,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        val exposure = BlindSpotExposureTrainingScenario()
        val closed = TrainingDrillGrader.afterLegalMenu(exposure, afterOpening, hasPassingLegalOnMenu = true)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.UNGRADED)
        assertThat(closed.drillTerminalWhy).isEqualTo("BlindSpot exposure — no score oracle")
        val graded = afterOpening.copy(trainingEpisode = closed)
        assertThat(TrainingDrillGrader.trainingOutcome(graded)).isEqualTo(AiTrainingOutcome.DRAW)
        assertThat(TrainingDrillGrader.trainingTerminal(graded)).isEqualTo(TrainingDrillStatus.UNGRADED)
        assertThat(TrainingDrillGrader.trainingOutcomeWhy(graded)).isEqualTo("BlindSpot exposure — no score oracle")
    }

    @Test
    fun `gradeable EXPOSURE miss closes CLOSED then THEM`() {
        val afterOpening = scenarioState(
            drillStatus = TrainingDrillStatus.EXPOSURE,
            difficulty = 0,
            openingTurnScoreGainTarget = 4,
            scenario = TrainingScenarioEnum.BLINDSPOT_SCORE,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        val blindSpotScore = BlindSpotScoreTrainingScenario()
        val closed = TrainingDrillGrader.afterLegalMenu(blindSpotScore, afterOpening, hasPassingLegalOnMenu = true)
        assertThat(closed.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        assertThat(closed.drillTerminalWhy).isEqualTo("Expected 4 points but only got 0")
        val windowEnd = afterOpening.copy(trainingEpisode = closed)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN + 1)
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(windowEnd)).isTrue()
        assertThat(TrainingDrillGrader.trainingOutcome(windowEnd)).isEqualTo(AiTrainingOutcome.THEM)
        assertThat(TrainingDrillGrader.trainingOutcomeWhy(windowEnd)).isEqualTo("Expected 4 points but only got 0")
    }

    @Test
    fun `opponent nest mid-opening-turn does not score-miss close after claimed points`() {
        // Dump lie: claimed=DROP_THEM(…) with outcome=THEM(Expected 2 points but only got 0).
        // Soft-mask window closes when AWAY responds, but opening coach turn is not over yet —
        // end score is unstamped; premature finalize fell back to start→0.
        val opening = ChallengeClaimTableau.OPENING_TURN
        val episode = TrainingEpisodeConfig(
            scenario = TrainingScenarioEnum.BLINDSPOT_SCORE,
            difficulty = 0,
            trainerSide = TeamSide.HOME,
            openingTurnNumber = opening,
            drillStatus = TrainingDrillStatus.EXPOSURE,
            openingTurnStartScoreUs = 0,
            openingTurnScoreGainTarget = 2,
        )
        val base = matchState(trainingEpisode = episode).withTurnNumber(opening).withScores(2, 0)
        val nest = base.copy(
            progress = base.progress.copy(homeChallengeCards = 1),
            currentTurnState = base.currentTurnState.copy(
                activeCoach = TeamSide.HOME,
                pendingDecision = OfferExtraEffort(TeamSide.AWAY),
            ),
        )
        val blindSpotScore = BlindSpotScoreTrainingScenario()
        assertThat(nest.actingSeat()).isEqualTo(TeamSide.AWAY)
        assertThat(TrainingDrillGrader.isLessonGradeOpen(nest)).isFalse()
        assertThat(TrainingDrillGrader.afterLegalMenu(blindSpotScore, nest, hasPassingLegalOnMenu = true).drillStatus)
            .isEqualTo(TrainingDrillStatus.EXPOSURE)

        val turnOver = nest.copy(progress = nest.progress.copy(turnNumber = opening + 1))
        val stamped = TrainingDrillGrader.afterLegalMenu(blindSpotScore, turnOver, hasPassingLegalOnMenu = true)
        assertThat(stamped.drillStatus).isEqualTo(TrainingDrillStatus.PASS)
        assertThat(stamped.drillTerminalWhy).isEqualTo("Expected 2 points and got 2")
    }

    @Test
    fun `draw terminal maps to AiTrainingOutcome DRAW immediately mid-window`() {
        val open = scenarioState(drillStatus = TrainingDrillStatus.LEFT_PATH)
            .withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        assertThat(TrainingDrillGrader.trainingEpisodeEnded(open)).isFalse()
        assertThat(TrainingDrillGrader.trainingOutcome(open)).isEqualTo(AiTrainingOutcome.DRAW)
    }

    @Test
    fun `opening turn score gain at least focus points grades WRONG_LESSON`() {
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
        val graded = TrainingDrillGrader.afterLegalMenu(pushForward, after, hasPassingLegalOnMenu = true)
        assertThat(graded.drillStatus).isEqualTo(TrainingDrillStatus.WRONG_LESSON)
        assertThat(graded.drillTerminalWhy).isEqualTo("wrong-lesson score (got $focusPoints, needed $focusPoints)")
        assertThat(TrainingDrillGrader.trainingOutcome(after.copy(trainingEpisode = graded))).isEqualTo(AiTrainingOutcome.DRAW)
        assertThat(TrainingDrillGrader.trainingTerminal(after.copy(trainingEpisode = graded)))
            .isEqualTo(TrainingDrillStatus.WRONG_LESSON)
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
        val closedEp = TrainingDrillGrader.afterLegalMenu(pushForward, after, hasPassingLegalOnMenu = true)
        assertThat(closedEp.drillStatus).isEqualTo(TrainingDrillStatus.CLOSED)
        val windowEnd = after.copy(trainingEpisode = closedEp).withTurnNumber(7)
        assertThat(TrainingDrillGrader.trainingOutcome(windowEnd)).isEqualTo(AiTrainingOutcome.THEM)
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
        scenario: TrainingScenarioEnum = TrainingScenarioEnum.CLAIM_PUSH_FORWARD,
    ) = matchState(
        trainingEpisode = TrainingEpisodeConfig(
            scenario = scenario,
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
