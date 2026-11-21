package com.mhaefele.gridiron.api.ai.training.claim.scenario

import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.ClaimBoardPhrases
import com.mhaefele.gridiron.api.ai.training.TrainingBoardBuilder
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.utils.neighbors
import com.mhaefele.gridiron.game.legalmoves.markPaths
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.STAR_TURN
import com.mhaefele.gridiron.shared.ActionType
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * One Player finishes three distinct budgeted Actions — claim on the third.
 *
 * Soft-mask and PASS both flag the tagged star's unused action types on every budgeted
 * step of the opening turn (any order among distinct types — not a fixed Run→Mark→Block script).
 *
 * Star is placed beyond scoring range so a Touchdown Run is not a competing "easy win."
 * Suffix curriculum: [scriptedPrefixLength] + PASS play-out in [com.mhaefele.gridiron.api.ai.training.TrainingScenarios].
 */
@Component
class ClaimStarTurnTrainingScenario : AbstractChallengeClaimTrainingScenario(null) {
    override val scenario = TrainingScenarioEnum.CLAIM_STAR_TURN
    override val expectedBudgetedActions = 3
    override val gatesProgress = false
    override val lookaheadSolveEval = false
    override val isolateTrainerScatter = true
    override val focusCondition = STAR_TURN
    override val requireFocusClaimOnOpening = false

    override fun buildClaimBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide) {
        // ADJACENT opens Marked → Sidestep then Open (Run/Mark). Block is off the lesson path:
        // a MISS ends that player's activation and kills the same-player three-action chain.
        ClaimBoardPhrases.placeStarTurnCast(setup, trainerSide, ClaimBoardPhrases.StarTurnVariant.ADJACENT)
    }

    override fun validateClaimBoard(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>) {
        super.validateClaimBoard(state, trainerSide, legals)
        val starId = requireStarTurnStarId(state)
        // Do not ban every opening Run into the scoring End Zone: PASS is star-only, and a non-star
        // scoring Run (if scatter ever creates one) does not grade PASS. The star itself is placed
        // with beyondMoveOf so the lesson player cannot Play to the Stands instead of chaining three actions.
        val starHasSidestep = legals.any { it is LegalAction.Sidestep && it.playerId == starId }
        require(starHasSidestep) { "${scenario.name}: star $starId must open Marked with a Sidestep (ADJACENT cast)" }
    }

    override fun isPassingClaimLessonMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean {
        if (isOpeningMove) {
            // Marked open: only Sidestep is on the path (Block MISS ends activation; Run is illegal while Marked).
            return action is LegalAction.Sidestep && isStarUnusedTypeAction(action, state, typesDone = emptySet())
        } else {
            val starId = requireStarTurnStarId(state)
            val typesDone = state.currentTurnState.actionsThisTurn
                .filter { it.playerId == starId && !it.isFree }
                .map { it.actionType }
                .toSet()
            if (typesDone.size !in 1..2) return false
            else if (!isStarUnusedTypeAction(action, state, typesDone)) return false
            // After Sidestep, prefer Mark while it exists — a free Run often leaves no third type.
            else if (action is LegalAction.Run && ActionType.MARK !in typesDone && starHasMarkPath(state, starId)) return false
            else return true
        }
    }

    private fun starHasMarkPath(state: MatchState, starId: PlayerId): Boolean {
        val star = state.board.players[starId] ?: return false
        if (star.status != PlayerStatus.STANDING) return false
        else return markPaths(star, state.board).isNotEmpty()
    }

    private fun isStarUnusedTypeAction(
        action: LegalAction,
        state: MatchState,
        typesDone: Set<ActionType>,
    ): Boolean {
        if (action !is LegalAction.PlayerLegalAction) return false
        else {
            val starId = requireStarTurnStarId(state)
            if (action.playerId != starId || action.actionType !in SHOW_THEM_PLAYER_ACTIONS) return false
            else if (action.actionType in typesDone) return false
            // Trapdoor Runs remove the star — cannot chain the three distinct actions the card needs.
            else if (action is LegalAction.PathMovement && state.board.squareAt(action.path.squares.last()).isTrapdoor()) return false
            else return true
        }
    }

    private fun starAdjacentToStandingOpposition(state: MatchState, starId: PlayerId): Boolean {
        val square = state.board.findSquare(starId)
        return neighbors(square, state.board).any { adj ->
            adj.playerId?.let { state.board.players[it] }?.let { opp ->
                opp.team != state.board.players.getValue(starId).team && opp.status == PlayerStatus.STANDING
            } == true
        }
    }

    private fun requireStarTurnStarId(state: MatchState): PlayerId {
        val starId = requireTrainingEpisode(state).starTurnStarId
        require(starId != null) { "${scenario.name}: starTurnStarId required" }
        return starId
    }

    internal companion object {
        val SHOW_THEM_PLAYER_ACTIONS = setOf(
            ActionType.RUN,
            ActionType.MARK,
            ActionType.BLOCK,
            ActionType.STAND_UP,
            ActionType.THROW,
            ActionType.THROW_TEAMMATE,
            ActionType.SIDESTEP,
            ActionType.FOUL,
        )
    }
}
