package com.mhaefele.gridiron.api.ai.training.claim.scenario

import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.ClaimBoardPhrases
import com.mhaefele.gridiron.api.ai.training.TrainingBoardBuilder
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.ALL_HANDS
import com.mhaefele.gridiron.shared.ActionType
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * Three different Players make three different Actions — claim on the third (any action kinds,
 * same as the card). Soft-mask is progressive freshness (unused player + unused type), not
 * [claimsFocus]. Opening cast still guarantees a Run + Mark + Block triple so placement is
 * solvable; Foul / Sidestep / Throw / … remain legal path if they add a new player×type.
 *
 * Lookahead PASS not required — fat LA can burn the turn on a line that never banks the card.
 */
@Component
internal class ClaimAllHandsTrainingScenario : AbstractChallengeClaimTrainingScenario(null) {
    override val scenario = TrainingScenarioEnum.CLAIM_ALL_HANDS
    override val expectedBudgetedActions = 3
    override val lookaheadSolveEval = false
    override val isolateTrainerScatter = true
    override val focusCondition = ALL_HANDS

    override fun buildClaimBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide) {
        ClaimBoardPhrases.placeAllHandsCast(setup, trainerSide)
    }

    override val requireFocusClaimOnOpening = false

    override fun validateClaimBoard(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>) {
        super.validateClaimBoard(state, trainerSide, legals)
        val hasRun = legals.any { it is LegalAction.Run }
        val hasMark = legals.any { it is LegalAction.Mark }
        val hasBlock = legals.any { it is LegalAction.Block }
        require(hasRun && hasMark && hasBlock) { "${scenario.name}: opening cast must offer Run + Mark + Block(run=$hasRun mark=$hasMark block=$hasBlock)" }
        val actors = legals.filterIsInstance<LegalAction.PlayerLegalAction>()
            .filter { it is LegalAction.Run || it is LegalAction.Mark || it is LegalAction.Block }
            .map { it.playerId }
            .toSet()
        require(actors.size >= 3) { "${scenario.name}: Run/Mark/Block must come from three different players, had $actors" }
    }

    override fun isPassingClaimLessonMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean {
        if (isOpeningMove) return isFreshTeamAction(action, state, trainerSide, typesDone = emptySet(), playersDone = emptySet())
        else {
            val log = state.currentTurnState.actionsThisTurn
            return isFreshTeamAction(
                action,
                state,
                trainerSide,
                typesDone = log.map { it.actionType }.toSet(),
                playersDone = log.map { it.playerId }.toSet(),
            )
        }
    }

    /**
     * Distinct non-free trainer player×type pairs — same grain as [ClaimEligibility] All Hands
     * (any action kind), not a Run/Mark/Block-only subset.
     */
    override fun lessonBudgetedActionsCompleted(state: MatchState): Int {
        val trainer = trainerSide(state)
        val players = linkedSetOf<PlayerId>()
        val types = linkedSetOf<ActionType>()
        var completed = 0
        for (logged in state.currentTurnState.actionsThisTurn) {
            if (logged.isFree) continue
            if (state.board.players[logged.playerId]?.team != trainer) continue
            if (logged.playerId in players || logged.actionType in types) continue
            players += logged.playerId
            types += logged.actionType
            completed++
        }
        return completed
    }

    /** Unused basic action kind from a player who has not acted — order does not matter for the claim. */
    private fun isFreshTeamAction(
        action: LegalAction,
        state: MatchState,
        trainerSide: TeamSide,
        typesDone: Set<ActionType>,
        playersDone: Set<PlayerId>,
    ): Boolean {
        if (action !is LegalAction.BasicPlayerAction) return false
        else if (state.board.players[action.playerId]?.team != trainerSide) return false
        else if (action.playerId in playersDone) return false
        else return action.actionType !in typesDone
    }
}
