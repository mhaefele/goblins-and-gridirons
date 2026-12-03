package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.model.board.BoardSquare
import com.mhaefele.gridiron.model.board.EndZoneSquare
import com.mhaefele.gridiron.shared.TeamSide

/**
 * Loose-ball-on-TD-path setup — same corridor discipline as [TdRunTrainingScenario]:
 * find a scoring run, protect those squares, scatter, **then** drop the ball on the path.
 * [contested] adds an adjacent guard after the ball is down (and keeps the runner off the ball square).
 */
internal abstract class AbstractLooseBallTrainingScenario(
    private val contested: Boolean,
) : AbstractTrainingScenario() {

    override fun buildBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide, difficulty: Int) {
        val scoringEndZone = trainerSide.opposite()
        val runner = placeLooseBallRunner(setup, trainerSide, scoringEndZone)
        val tdPaths = setup.runPaths(runner.player, setup.runPathEndsInEndZone(scoringEndZone))
        check(tdPaths.isNotEmpty()) { "LOOSE_BALL: no TD run path for runner" }
        val tdSquares = setup.squaresAlongRunPaths(tdPaths)
        setup.markOppositionScatterAvoid(*tdSquares.toTypedArray())
        val avoid = runner.adjacentSquares() + tdSquares
        // Opposition only — extra trainer scatter invents pickup rows that are not the cast runner.
        setup.scatterRemainingReserves(trainerSide.opposite(), maxPlayers = difficulty, avoid = avoid)
        val minDistanceFromRunner = if (contested) 2 else 1
        val candidates = tdSquares.filter { square ->
            isViableLooseBallSquare(setup, square, runner.square, minDistanceFromRunner)
        }
        check(candidates.isNotEmpty()) { "LOOSE_BALL: no viable loose ball square on TD path after scatter" }
        val ballSquare = setup.placeLooseBallAt(candidates.random())
        if (contested) placeGuardAdjacentToBall(setup, trainerSide.opposite(), ballSquare)
    }

    private fun placeLooseBallRunner(setup: TrainingBoardBuilder, trainerSide: TeamSide, scoringEndZone: TeamSide): PlacedPlayer {
        // At least 2 rows from the EZ so a TD path has a mid-square for the loose ball.
        return setup.placeRandomReserve(
            trainerSide,
            playerFilter = setup::isFixedMove,
            squareFilter = setup.withinRowsOfForPlayer(scoringEndZone, minRows = 2, excludeEndZone = true),
        )
    }

    private fun placeGuardAdjacentToBall(setup: TrainingBoardBuilder, opponentSide: TeamSide, ballSquare: BoardSquare) {
        setup.placeRandomReserve(opponentSide, setup.emptyAdjacentSquares(ballSquare))
    }

    private fun isViableLooseBallSquare(
        setup: TrainingBoardBuilder,
        square: BoardSquare,
        runnerSquare: BoardSquare,
        minDistanceFromRunner: Int,
    ): Boolean =
        setup.emptyPlayable(square) && square !is EndZoneSquare && setup.manhattanDistance(runnerSquare, square) >= minDistanceFromRunner
}
