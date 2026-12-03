package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/** Soft-mask / PASS: carrier Run into the scoring end zone. Non-Run touchdowns grade BAD_TD. */
@Component
internal class TdRunTrainingScenario : AbstractTrainingScenario() {
    override val scenario = TrainingScenarioEnum.TD_RUN
    override val touchdownPassPolicy = TouchdownPassPolicy.RUN_ONLY

    override fun buildBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide, difficulty: Int) {
        val scoringEndZone = trainerSide.opposite()
        val carrier = setup.placeRandomPlayerWithBall(
            trainerSide,
            playerFilter = setup::isFixedMove,
            squareFilter = setup.withinMoveOf(scoringEndZone, excludeEndZone = true),
        )
        val tdSquares = setup.squaresAlongRunPaths(setup.runPaths(carrier.player, setup.runPathEndsInEndZone(scoringEndZone)))
        setup.markOppositionScatterAvoid(*tdSquares.toTypedArray())
        val avoid = carrier.adjacentSquares() + tdSquares
        TrainingScenarioBoardSupport.scatterDifficultyExtras(setup, trainerSide, difficulty, opponentAvoid = avoid, trainerAvoid = avoid)
    }

    override fun isPassingScenarioMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean {
        val carrier = TrainingScenarioBoardSupport.trainerBallCarrierOrNull(state, trainerSide) ?: return false
        if (action !is LegalAction.Run || action.playerId != carrier.id) return false
        else return state.board.squareAt(action.path.squares.last()).isEndZone(trainerSide.opposite())
    }
}
