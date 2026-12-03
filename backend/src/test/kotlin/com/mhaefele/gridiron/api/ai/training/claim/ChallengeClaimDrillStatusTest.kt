package com.mhaefele.gridiron.api.ai.training.claim

import com.mhaefele.gridiron.api.ai.training.TrainingDrillGrader
import com.mhaefele.gridiron.api.ai.training.claim.scenario.ClaimConnectTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.scenario.ClaimGrabItTrainingScenario
import com.mhaefele.gridiron.api.dto.response.ClaimCertainty
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.api.dto.response.PotentialChallengeClaim
import com.mhaefele.gridiron.api.dto.response.ThrowTarget
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.TurnAction
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.model.pending.ClaimChallenge
import com.mhaefele.gridiron.shared.ActionType
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.ThrowRange
import com.mhaefele.gridiron.support.matchState
import com.mhaefele.gridiron.support.withTurnNumber
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

/**
 * TODO(review): Suspicious stopgap — replaced a fixed-dice integration test for
 * [AbstractChallengeClaimTrainingScenario.succeedsOnAttempt] when scenario tests
 * moved to live dice. Revisit: either restore an API-level assertion without
 * queuing dice, or delete this if isPass is trivial enough not to warrant a test.
 */
class ChallengeClaimDrillStatusTest {
    private val scenario = ClaimConnectTrainingScenario()

    @Test
    fun `succeedsOnAttempt grades PASS on expected opening move without banking focus card`() {
        val cards = ChallengeClaimTableau.withFocus(
            ChallengeClaimCondition.CONNECT,
            ChallengeClaimCondition.GRAB_IT,
            ChallengeClaimCondition.DROP_THEM,
        )
        val before = matchState(
            trainingEpisode = TrainingEpisodeConfig(
                scenario = TrainingScenarioEnum.CLAIM_CONNECT,
                difficulty = 0,
                trainerSide = TeamSide.HOME,
                openingTurnNumber = ChallengeClaimTableau.OPENING_TURN,
            ),
            activeCoach = TeamSide.HOME,
            cards = cards,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN)
        val focusClaim = PotentialChallengeClaim(
            claimCondition = ChallengeClaimCondition.CONNECT,
            challengeTitle = "Connect",
            points = 1,
            certainty = ClaimCertainty.POTENTIAL,
        )
        val expectedThrow = LegalAction.Throw(
            playerId = PlayerId("home-1"),
            target = ThrowTarget(Coordinate(3, 3), ThrowRange.SHORT, obstructed = false, throwCheckNeeded = 3),
            potentialChallengeClaims = listOf(focusClaim),
        )
        val otherThrow = expectedThrow.copy(
            target = expectedThrow.target.copy(range = ThrowRange.HAND_OFF),
            potentialChallengeClaims = emptyList(),
        )

        assertThat(TrainingDrillGrader.afterSubmit(scenario, before, before, expectedThrow, wasPassing = false, lessonGradeOpen = true).drillStatus)
            .isEqualTo(TrainingDrillStatus.PASS)
        // Non-focus throw is not a sticky final — path-track marks OFF_PATH.
        assertThat(TrainingDrillGrader.afterSubmit(scenario, before, before, otherThrow, wasPassing = false, lessonGradeOpen = true).drillStatus)
            .isEqualTo(TrainingDrillStatus.OFF_PATH)
    }

    @Test
    fun `succeedsOnAttempt grades PASS on mid-turn claimsFocus throw not frozen opening id`() {
        val cards = ChallengeClaimTableau.withFocus(
            ChallengeClaimCondition.CONNECT,
            ChallengeClaimCondition.GRAB_IT,
            ChallengeClaimCondition.DROP_THEM,
        )
        val before = matchState(
            trainingEpisode = TrainingEpisodeConfig(
                scenario = TrainingScenarioEnum.CLAIM_CONNECT,
                difficulty = 0,
                trainerSide = TeamSide.HOME,
                openingTurnNumber = ChallengeClaimTableau.OPENING_TURN,
                // Frozen opening id is a different throw — mid-turn Connect throw must still PASS.
                openingPassingActionIds = setOf("frozen-opening-throw"),
            ),
            activeCoach = TeamSide.HOME,
            cards = cards,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN).let { state ->
            state.copy(
                currentTurnState = state.currentTurnState.copy(
                    actionsThisTurn = listOf(TurnAction(PlayerId("home-2"), ActionType.RUN)),
                ),
            )
        }
        val focusClaim = PotentialChallengeClaim(
            claimCondition = ChallengeClaimCondition.CONNECT,
            challengeTitle = "Connect",
            points = 1,
            certainty = ClaimCertainty.POTENTIAL,
        )
        val midTurnThrow = LegalAction.Throw(
            playerId = PlayerId("home-1"),
            target = ThrowTarget(Coordinate(4, 4), ThrowRange.SHORT, obstructed = false, throwCheckNeeded = 3),
            potentialChallengeClaims = listOf(focusClaim),
        )
        assertThat(scenario.isPassingScenarioMove(midTurnThrow, before, TeamSide.HOME, isOpeningMove = false)).isTrue()
        assertThat(TrainingDrillGrader.afterSubmit(scenario, before, before, midTurnThrow, wasPassing = true, lessonGradeOpen = true).drillStatus)
            .isEqualTo(TrainingDrillStatus.PASS)
    }

    @Test
    fun `Grab It ClaimChallenge path only lights the focus title`() {
        // Live ClaimChallenge menus list every eligible active; lesson path must not treat bait
        // (e.g. Push Forward after pickup) as passingLegal — engine only parks the menu when ≥2
        // slots are eligible, so this is the unit contract for that branch.
        val grabIt = ClaimGrabItTrainingScenario()
        val cards = ChallengeClaimTableau.withFocus(
            ChallengeClaimCondition.GRAB_IT,
            ChallengeClaimCondition.PUSH_FORWARD,
            ChallengeClaimCondition.DROP_THEM,
        )
        val before = matchState(
            trainingEpisode = TrainingEpisodeConfig(
                scenario = TrainingScenarioEnum.CLAIM_GRAB_IT,
                difficulty = 0,
                trainerSide = TeamSide.HOME,
                openingTurnNumber = ChallengeClaimTableau.OPENING_TURN,
            ),
            activeCoach = TeamSide.HOME,
            cards = cards,
        ).withTurnNumber(ChallengeClaimTableau.OPENING_TURN).let { state ->
            state.copy(
                currentTurnState = state.currentTurnState.copy(
                    pendingDecision = ClaimChallenge(eligibleSlotIndexes = listOf(0, 1)),
                ),
            )
        }
        val focus = LegalAction.ClaimChallenge(0, ChallengeClaimCondition.GRAB_IT, "Grab It!", 1)
        val bait = LegalAction.ClaimChallenge(1, ChallengeClaimCondition.PUSH_FORWARD, "Push Forward!", 1)
        assertThat(grabIt.isPassingScenarioMove(focus, before, TeamSide.HOME, isOpeningMove = false)).isTrue()
        assertThat(grabIt.isPassingScenarioMove(bait, before, TeamSide.HOME, isOpeningMove = false)).isFalse()
    }
}
