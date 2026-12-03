package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.board.Board
import com.mhaefele.gridiron.model.board.BoardSquare
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.TeamSide

/**
 * Board placement / path predicates shared by curriculum drills — not scenario policy.
 *
 * Lives here (not on [AbstractTrainingScenario]) so the scenario abstract stays the
 * catalog/policy API: family, setup kind, soft-mask/PASS hooks, validateBoard, …
 */
internal object TrainingScenarioBoardSupport {
    /**
     * Placement probe: each [openingActions] landing must still pathfind a scoring Run
     * ([TrainingBoardBuilder.runPathsAfterRelocating] — no dice / no live submit).
     */
    fun requireGoalRunFromEachLanding(
        scenarioName: String,
        state: MatchState,
        trainerSide: TeamSide,
        openingActions: List<LegalAction>,
        playerAndLanding: (LegalAction) -> Pair<Player, BoardSquare>,
    ) {
        require(openingActions.isNotEmpty()) {
            "$scenarioName: no opening path rows to probe for a follow-up goal run"
        }
        val setup = TrainingBoardBuilder(state.board)
        val scoringEndZone = trainerSide.opposite()
        for (action in openingActions) {
            val (player, land) = playerAndLanding(action)
            val paths = setup.runPathsAfterRelocating(player, land, setup.runPathEndsInEndZone(scoringEndZone))
            require(paths.isNotEmpty()) {
                "$scenarioName: after ${action::class.simpleName} (${action.id.value}) " +
                    "no Run into the $scoringEndZone end zone from ${land.coordinate}"
            }
        }
    }

    /**
     * Board-family difficulty scatter (opponent first, then trainer).
     * Claim drills use a different order in [claim.AbstractChallengeClaimTrainingScenario.buildBoard]
     * (trainer first + throw-range / isolate guards) — keep those policies separate on purpose.
     */
    fun scatterDifficultyExtras(
        setup: TrainingBoardBuilder,
        trainerSide: TeamSide,
        difficulty: Int,
        opponentAvoid: Collection<BoardSquare> = emptyList(),
        trainerAvoid: Collection<BoardSquare> = emptyList(),
    ) {
        setup.scatterRemainingReserves(trainerSide.opposite(), maxPlayers = difficulty, avoid = opponentAvoid)
        setup.scatterRemainingReserves(trainerSide, maxPlayers = difficulty, avoid = trainerAvoid)
    }

    /**
     * Opponent carrier within 0..2 rows of [carrierNearEndZone] + trainer adjacent; clear around
     * for difficulty scatter. Used by [StripAndScoreTrainingScenario] and deny-carrier drills.
     */
    fun buildAdjacentCarrierBlockBoard(
        setup: TrainingBoardBuilder,
        trainerSide: TeamSide,
        carrierNearEndZone: TeamSide,
        difficulty: Int,
    ) {
        val ballHolder = setup.placeRandomPlayerWithBall(
            trainerSide.opposite(),
            setup.withinRowsOf(carrierNearEndZone, 0..2, excludeEndZone = true),
        )
        setup.placeRandomReserve(trainerSide, setup.emptyAdjacentSquares(ballHolder.square))
        val clearAround = ballHolder.adjacentSquares()
        scatterDifficultyExtras(setup, trainerSide, difficulty, opponentAvoid = clearAround, trainerAvoid = clearAround)
    }

    /** Lesson-path / soft-mask: Block the adjacent opponent ball carrier. */
    fun isAdjacentCarrierBlock(
        action: LegalAction,
        state: MatchState,
        trainerSide: TeamSide,
    ): Boolean {
        val carrier = opponentBallCarrierOrNull(state, trainerSide) ?: return false
        val carrierCoord = state.board.findSquare(carrier.id).coordinate
        return action is LegalAction.Block && action.destination == carrierCoord
    }

    fun runsIntoEndZone(legals: List<LegalAction>, board: Board, endZone: TeamSide): Boolean =
        legals.filterIsInstance<LegalAction.Run>().any { run ->
            board.squareAt(run.path.squares.last()).isEndZone(endZone)
        }

    /** Trainer's on-pitch ball carrier, or null when the ball has already left (follow-up menus). */
    fun trainerBallCarrierOrNull(state: MatchState, trainerSide: TeamSide): Player? =
        state.board.players.values.singleOrNull { it.team == trainerSide && it.heldBallId != null }

    /**
     * Trainer's on-pitch ball carrier. Throws when absent — missing carrier is a broken drill
     * setup. Soft-mask / PASS predicates use [trainerBallCarrierOrNull] instead.
     */
    fun trainerBallCarrier(scenarioName: String, state: MatchState, trainerSide: TeamSide): Player =
        trainerBallCarrierOrNull(state, trainerSide) ?: error("$scenarioName: no trainer ball carrier on board")

    fun opponentBallCarrierOrNull(state: MatchState, trainerSide: TeamSide): Player? =
        state.board.players.values.singleOrNull { it.team == trainerSide.opposite() && it.heldBallId != null }

    fun opponentBallCarrier(scenarioName: String, state: MatchState, trainerSide: TeamSide): Player =
        opponentBallCarrierOrNull(state, trainerSide) ?: error("$scenarioName: no opponent ball carrier on board")

    /** Any [LegalAction.Throw] by the trainer's on-pitch ball carrier. */
    fun isTrainerBallCarrierThrow(action: LegalAction, state: MatchState, trainerSide: TeamSide): Boolean {
        if (action !is LegalAction.Throw) return false
        else {
            val carrier = trainerBallCarrierOrNull(state, trainerSide) ?: return false
            return action.playerId == carrier.id
        }
    }

    fun isThrowToScoringEndZone(action: LegalAction, board: Board, trainerSide: TeamSide): Boolean {
        val dest = when (action) {
            is LegalAction.Throw -> action.targetCoordinate
            else                 -> return false
        }
        return isOpponentEndZone(board, dest, trainerSide)
    }

    /** Scoring end zone for [trainerSide] (the opposition's end zone). */
    fun isOpponentEndZone(board: Board, coordinate: Coordinate, trainerSide: TeamSide): Boolean =
        board.squareAt(coordinate).isEndZone(trainerSide.opposite())
}
