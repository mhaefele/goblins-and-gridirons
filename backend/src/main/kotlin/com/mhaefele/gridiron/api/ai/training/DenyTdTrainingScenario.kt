package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * Opponent carrier near **their** scoring end zone (trainer's end zone) with a trainer adjacent.
 * Opening lesson: Block the carrier before they walk in ([ai/BLINDSPOTS.md] `left-td-open`).
 *
 * Same helpers as [StripAndScoreTrainingScenario]; end zone is flipped (`trainerSide` vs opposite).
 */
@Component
internal class DenyTdTrainingScenario : AbstractTrainingScenario() {
    override val scenario = TrainingScenarioEnum.DENY_TD

    override fun buildBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide, difficulty: Int) =
        TrainingScenarioBoardSupport.buildAdjacentCarrierBlockBoard(setup, trainerSide, trainerSide, difficulty)

    override fun isPassingScenarioMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean =
        TrainingScenarioBoardSupport.isAdjacentCarrierBlock(action, state, trainerSide)
}
