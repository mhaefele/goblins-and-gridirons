package com.mhaefele.gridiron.api.ai.training.claim.scenario

import com.mhaefele.gridiron.api.ai.training.TrainingBoardBuilder
import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.ClaimBoardPhrases
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.board.BoardSquare
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.STAR_TURN
import com.mhaefele.gridiron.shared.ActionType
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * One player finishes three distinct budgeted Actions — claim on the third (card rule).
 *
 * Lesson path is **finishable chains**, not one ritual order. Placement picks a cast at random:
 * - **ADJACENT** → **Sidestep → Run → Mark** (perfect-dice; MA-1 stars stay Marked after a 1-square Run)
 * - **IN_RUN_RANGE** → **Run → Mark → Block** (Block only third so a MISS still spends the type)
 *
 * Opening soft-mask lights the chain(s) that geometry actually opens. Follow-ups stay on the
 * chain the learner started.
 *
 * Suffix curriculum: [scriptedPrefixLength] + PASS play-out in [com.mhaefele.gridiron.api.ai.training.TrainingScenarios].
 */
@Component
internal class ClaimStarTurnTrainingScenario : AbstractChallengeClaimTrainingScenario(null) {
    override val scenario = TrainingScenarioEnum.CLAIM_STAR_TURN
    override val expectedBudgetedActions = 3
    override val gatesProgress = false
    override val lookaheadSolveEval = false
    override val isolateTrainerScatter = true
    override val focusCondition = STAR_TURN
    override val requireFocusClaimOnOpening = false

    override fun buildClaimBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide) {
        // ADJACENT favors Sidestep→Run→Mark; IN_RUN_RANGE (Open, dist≥2) favors Run→Mark→Block.
        val cast = listOf(
            ClaimBoardPhrases.StarTurnVariant.ADJACENT,
            ClaimBoardPhrases.StarTurnVariant.IN_RUN_RANGE,
        ).random()
        ClaimBoardPhrases.placeStarTurnCast(setup, trainerSide, cast, starHoldsBall = false)
    }

    override fun validateClaimBoard(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>) {
        super.validateClaimBoard(state, trainerSide, legals)
        val starId = requireStarTurnStarId(state)
        val sidestepRunMarkOpeners = legals.filterIsInstance<LegalAction.Sidestep>()
            .filter { it.playerId == starId && sidestepOpensRunMark(state, it) }
        val runMarkBlockOpeners = legals.filterIsInstance<LegalAction.Run>()
            .filter { it.playerId == starId && runOpensMarkBlock(state, it) }
        require(sidestepRunMarkOpeners.isNotEmpty() || runMarkBlockOpeners.isNotEmpty()) { "${scenario.name}: star $starId has no Sidestep→Run→Mark or Run→Mark→Block opener" }
    }

    override fun isPassingClaimLessonMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean {
        val starId = requireStarTurnStarId(state)
        if (action !is LegalAction.PlayerLegalAction || action.playerId != starId) return false
        val typesDone = starTypesDone(state, starId)
        if (isOpeningMove || typesDone.isEmpty()) {
            return when (action) {
                is LegalAction.Sidestep -> sidestepOpensRunMark(state, action)
                is LegalAction.Run      -> runOpensMarkBlock(state, action)
                else                    -> false
            }
        }
        // Stay on the chain the learner opened — do not switch rituals mid-turn.
        return when {
            typesDone == setOf(ActionType.SIDESTEP)                 -> action is LegalAction.Run && runLeavesMark(state, action)
            typesDone == setOf(ActionType.SIDESTEP, ActionType.RUN) -> action is LegalAction.Mark
            typesDone == setOf(ActionType.RUN)                      -> action is LegalAction.Mark && markLeavesBlock(state, action)
            typesDone == setOf(ActionType.RUN, ActionType.MARK)     -> action is LegalAction.Block
            else                                                    -> false
        }
    }

    /** Distinct budgeted types by the star — same grain as the card (any kinds). */
    override fun lessonBudgetedActionsCompleted(state: MatchState): Int {
        val starId = starPlayer(state)?.id ?: return 0
        val types = linkedSetOf<ActionType>()
        var completed = 0
        for (logged in state.currentTurnState.actionsThisTurn) {
            if (logged.isFree || logged.playerId != starId) continue
            if (logged.actionType in types) continue
            types += logged.actionType
            completed++
        }
        return completed
    }

    private fun starTypesDone(state: MatchState, starId: PlayerId): Set<ActionType> =
        state.currentTurnState.actionsThisTurn
            .filter { it.playerId == starId && !it.isFree }
            .map { it.actionType }
            .toSet()

    /** Sidestep landing from which some Run still reaches an Open Mark-capable square. */
    private fun sidestepOpensRunMark(state: MatchState, sidestep: LegalAction.Sidestep): Boolean {
        val star = starPlayer(state) ?: return false
        val land = state.board.squareAt(sidestep.path.squares.last())
        val setup = TrainingBoardBuilder(state.board)
        return setup.runPathsAfterRelocating(star, land).any { run ->
            val runLand = state.board.squareAt(run.squares.last())
            setup.markPathsAfterRelocating(star, runLand).isNotEmpty()
        }
    }

    /** Run landing that still admits Mark → Block against a standing opponent. */
    private fun runOpensMarkBlock(state: MatchState, run: LegalAction.Run): Boolean {
        val star = starPlayer(state) ?: return false
        val land = state.board.squareAt(run.path.squares.last())
        val setup = TrainingBoardBuilder(state.board)
        return setup.markPathsAfterRelocating(star, land).any { mark ->
            val markLand = state.board.squareAt(mark.squares.last())
            squareOffersBlock(setup, star, markLand)
        }
    }

    /** Run landing that stays Open and still has a Mark (Marked landings are not Mark-legal). */
    private fun runLeavesMark(state: MatchState, run: LegalAction.Run): Boolean {
        val star = starPlayer(state) ?: return false
        val land = state.board.squareAt(run.path.squares.last())
        return TrainingBoardBuilder(state.board).markPathsAfterRelocating(star, land).isNotEmpty()
    }

    /** Mark landing from which a Block on a standing opponent is available. */
    private fun markLeavesBlock(state: MatchState, mark: LegalAction.Mark): Boolean {
        val star = starPlayer(state) ?: return false
        val land = state.board.squareAt(mark.path.squares.last())
        return squareOffersBlock(TrainingBoardBuilder(state.board), star, land)
    }

    private fun squareOffersBlock(setup: TrainingBoardBuilder, star: Player, land: BoardSquare): Boolean {
        val probe = setup.boardAfterRelocating(star, land)
        return setup.adjacentSquares(land).any { adj ->
            val otherId = adj.playerId ?: return@any false
            val other = probe.players[otherId] ?: return@any false
            other.team != star.team && other.status == PlayerStatus.STANDING
        }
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
