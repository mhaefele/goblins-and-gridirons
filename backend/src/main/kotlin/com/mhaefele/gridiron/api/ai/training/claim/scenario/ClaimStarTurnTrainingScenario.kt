package com.mhaefele.gridiron.api.ai.training.claim.scenario

import com.mhaefele.gridiron.api.ai.training.TrainingBoardBuilder
import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.ClaimBoardPhrases
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.STAR_TURN
import com.mhaefele.gridiron.shared.ActionType
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * One Player finishes three distinct budgeted Actions — claim on the third.
 *
 * Perfect-dice lesson path (no Block — MISS ends activation): **Sidestep → Run → Mark**.
 * Every ``passingLegal`` must keep a perfect-dice finish available; dead-end Runs/Marks are
 * not path. Dice can still DISTRACTED elsewhere; layout/path must not offer unwinnable rows.
 *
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
        ClaimBoardPhrases.placeStarTurnCast(setup, trainerSide, ClaimBoardPhrases.StarTurnVariant.ADJACENT, starHoldsBall = false)
    }

    override fun validateClaimBoard(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>) {
        super.validateClaimBoard(state, trainerSide, legals)
        val starId = requireStarTurnStarId(state)
        // Do not ban every opening Run into the scoring End Zone: PASS is star-only; star is
        // beyondMoveOf so Play to the Stands is not a competing easy win.
        val chainOpens = legals.filterIsInstance<LegalAction.Sidestep>()
            .filter { it.playerId == starId && sidestepStartsPerfectDiceChain(state, it) }
        require(chainOpens.isNotEmpty()) { "${scenario.name}: star $starId has no Sidestep that still leaves Run→Mark with perfect dice" }
    }

    override fun isPassingClaimLessonMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean {
        val starId = requireStarTurnStarId(state)
        val typesDone = state.currentTurnState.actionsThisTurn
            .filter { it.playerId == starId && !it.isFree }
            .map { it.actionType }
            .toSet()
        if (isOpeningMove || typesDone.isEmpty()) {
            return action is LegalAction.Sidestep && action.playerId == starId && sidestepStartsPerfectDiceChain(state, action)
        } else if (typesDone.size == 1 && ActionType.SIDESTEP in typesDone) {
            // Second click: Run that still leaves a Mark from the landing.
            return action is LegalAction.Run &&
                action.playerId == starId &&
                !action.path.squares.last().let { state.board.squareAt(it).isTrapdoor() } &&
                runLeavesMark(state, action)
        } else if (typesDone.size == 2 && ActionType.SIDESTEP in typesDone && ActionType.RUN in typesDone) {
            // Third click: Mark completes the perfect-dice chain.
            return action is LegalAction.Mark && action.playerId == starId
        } else {
            return false
        }
    }

    /** Only the star's Sidestep/Run/Mark chain counts — other players / Reserves do not. */
    override fun lessonBudgetedActionsCompleted(state: MatchState): Int {
        val starId = starPlayer(state)?.id ?: return 0
        val chain = setOf(ActionType.SIDESTEP, ActionType.RUN, ActionType.MARK)
        return state.currentTurnState.actionsThisTurn.count { logged ->
            !logged.isFree && logged.playerId == starId && logged.actionType in chain
        }
    }

    /** Sidestep landing from which some Run still reaches an Open Mark-capable square. */
    private fun sidestepStartsPerfectDiceChain(state: MatchState, sidestep: LegalAction.Sidestep): Boolean {
        val star = starPlayer(state) ?: return false
        val land = state.board.squareAt(sidestep.path.squares.last())
        if (land.isTrapdoor()) return false
        val setup = TrainingBoardBuilder(state.board)
        return setup.runPathsAfterRelocating(star, land).any { run ->
            val runLand = state.board.squareAt(run.squares.last())
            !runLand.isTrapdoor() && setup.markPathsAfterRelocating(star, runLand).isNotEmpty()
        }
    }

    /** Run landing that stays Open and still has a Mark (Marked landings are not Mark-legal). */
    private fun runLeavesMark(state: MatchState, run: LegalAction.Run): Boolean {
        val star = starPlayer(state) ?: return false
        val land = state.board.squareAt(run.path.squares.last())
        if (land.isTrapdoor()) return false
        return TrainingBoardBuilder(state.board).markPathsAfterRelocating(star, land).isNotEmpty()
    }

    private fun starPlayer(state: MatchState): Player? {
        val starId = state.trainingEpisode?.starTurnStarId ?: return null
        val player = state.board.players[starId] ?: return null
        return if (player.status == PlayerStatus.STANDING || player.status == PlayerStatus.PRONE) player else null
    }

    private fun requireStarTurnStarId(state: MatchState): PlayerId {
        val starId = requireTrainingEpisode(state).starTurnStarId
        require(starId != null) { "${scenario.name}: starTurnStarId required" }
        return starId
    }
}
