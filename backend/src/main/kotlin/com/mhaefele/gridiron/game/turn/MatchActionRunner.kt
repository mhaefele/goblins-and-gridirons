package com.mhaefele.gridiron.game.turn

import com.mhaefele.gridiron.api.ai.training.TrainingDrillGrader
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.PlayerActionExecutor
import com.mhaefele.gridiron.game.dice.DiceRollerContext
import com.mhaefele.gridiron.model.MatchState
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Component

/**
 * In-process takeAction + advance with dice session bound — the non-persisted half of
 * [com.mhaefele.gridiron.api.MatchGame.mutateAndPublish].
 *
 * When [MatchState.trainingEpisode] is set, also applies drill grading ([TrainingDrillGrader]) —
 * same as live submit. Callers must not grade again.
 *
 * [@Lazy] on the grader: [TrainingScenarios] uses this runner for placement, and the grader
 * reaches grading through [TrainingScenarios] — break the Spring cycle.
 */
@Component
class MatchActionRunner(
    private val executor: PlayerActionExecutor,
    private val turnEngine: TurnEngine,
    private val diceRollerContext: DiceRollerContext,
    @Lazy private val trainingDrillGrader: TrainingDrillGrader,
) {
    /** [PlayerActionExecutor.takeAction] then [TurnEngine.advance], dice-bound; then training grade if any. */
    fun play(session: MatchMutator, action: LegalAction) {
        val before = session.toMatchState()
        diceRollerContext.withMatchMutator(session) {
            executor.takeAction(session, action)
            turnEngine.advance(session)
        }
        trainingDrillGrader.applyAfterPlay(session, before, action)
    }

    fun play(state: MatchState, action: LegalAction): MatchState {
        val session = MatchMutator(state)
        play(session, action)
        return session.toMatchState()
    }

    /** [TurnEngine.advance] only (e.g. SEED → first decision), dice-bound. No training grade (no submit). */
    fun advance(session: MatchMutator) {
        diceRollerContext.withMatchMutator(session) { turnEngine.advance(session) }
    }

    fun advance(state: MatchState): MatchState {
        val session = MatchMutator(state)
        advance(session)
        return session.toMatchState()
    }
}
