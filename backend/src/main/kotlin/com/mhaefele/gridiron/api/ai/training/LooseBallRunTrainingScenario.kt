package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.BallEncounter
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * Soft-mask / PASS: pickup the loose ball, then carrier Run into the scoring end zone.
 * PASS only on a Run touchdown — pickup alone and non-Run TDs must not grade PASS.
 *
 * [isPassingScenarioMove] covers mid-action RUN_CONTINUE (pickup→score often stays inside one
 * budgeted Run) — TrainingScenarios does not gate mid-action off the path.
 */
@Component
internal class LooseBallRunTrainingScenario : AbstractLooseBallTrainingScenario(contested = false) {
    override val scenario = TrainingScenarioEnum.LOOSE_BALL_RUN
    override val touchdownPassPolicy = TouchdownPassPolicy.RUN_ONLY
    override val passOnLessonPathSubmit = false

    override fun validateBoard(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>) {
        val openingPickups = legals.filter { isPassingScenarioMove(it, state, trainerSide, isOpeningMove = true) }
        TrainingScenarioBoardSupport.requireGoalRunFromEachLanding(scenario.name, state, trainerSide, openingPickups) { action ->
            val run = action as LegalAction.Run
            state.board.players.getValue(run.playerId) to state.board.squareAt(run.path.squares.last())
        }
    }

    override fun isPassingScenarioMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean =
        isLessonRun(action, state, trainerSide)

    private fun isLessonRun(action: LegalAction, state: MatchState, trainerSide: TeamSide): Boolean {
        if (action !is LegalAction.Run || state.board.players[action.playerId]?.team != trainerSide) return false
        else {
            val carrier = TrainingScenarioBoardSupport.trainerBallCarrierOrNull(state, trainerSide)
            return if (carrier == null) {
                action.ballEncounter == BallEncounter.PICK_UP
            } else {
                action.playerId == carrier.id && state.board.squareAt(action.path.squares.last()).isEndZone(trainerSide.opposite())
            }
        }
    }
}
