package com.mhaefele.gridiron.game.turn

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.PlayerActionExecutor
import com.mhaefele.gridiron.game.dice.DiceRollerContext
import com.mhaefele.gridiron.model.MatchState
import org.springframework.stereotype.Component

/**
 * In-process takeAction + advance with dice session bound — the non-persisted half of
 * [com.mhaefele.gridiron.api.MatchGame.mutateAndPublish].
 *
 * Single owner of [DiceRollerContext.withMatchMutator] for action resolution so MatchGame,
 * dry-run search, and scenario placement do not each wrap the crank.
 *
 * Prefer [play]/[advance] on [MatchState] when the caller does not already own a [MatchMutator]
 * ([com.mhaefele.gridiron.api.MatchGame] keeps the session overload for load→mutate→persist).
 */
@Component
class MatchActionRunner(
    private val executor: PlayerActionExecutor,
    private val turnEngine: TurnEngine,
    private val diceRollerContext: DiceRollerContext,
) {
    /** [PlayerActionExecutor.takeAction] then [TurnEngine.advance], dice-bound. */
    fun play(session: MatchMutator, action: LegalAction) {
        diceRollerContext.withMatchMutator(session) {
            executor.takeAction(session, action)
            turnEngine.advance(session)
        }
    }

    fun play(state: MatchState, action: LegalAction): MatchState {
        val session = MatchMutator(state)
        play(session, action)
        return session.toMatchState()
    }

    /** [TurnEngine.advance] only (e.g. SEED → first decision), dice-bound. */
    fun advance(session: MatchMutator) {
        diceRollerContext.withMatchMutator(session) { turnEngine.advance(session) }
    }

    fun advance(state: MatchState): MatchState {
        val session = MatchMutator(state)
        advance(session)
        return session.toMatchState()
    }
}
