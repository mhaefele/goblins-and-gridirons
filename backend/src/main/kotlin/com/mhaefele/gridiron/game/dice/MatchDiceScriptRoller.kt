package com.mhaefele.gridiron.game.dice

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.model.MatchDiceScript

/**
 * [DiceRoller] adapter over a mutable [MatchDiceScript] — unit tests and rare overlays that still
 * need a [DiceRoller] without a [com.mhaefele.gridiron.game.turn.MatchMutator] session.
 *
 * Prefer putting the script on [com.mhaefele.gridiron.model.MatchState.dice] for real play.
 */
class MatchDiceScriptRoller(
    initial: MatchDiceScript = MatchDiceScript(),
) : DiceRoller {
    var script: MatchDiceScript = initial
        private set

    fun reset(to: MatchDiceScript = MatchDiceScript()) {
        script = to
    }

    override fun d6(): Int {
        val (face, next) = script.takeD6()
        script = next
        return face
    }

    override fun d8(): Int {
        val (face, next) = script.takeD8()
        script = next
        return face
    }

    override fun blockDice(count: Int): List<BlockDieFace> {
        val (faces, next) = script.takeBlock(count)
        script = next
        return faces
    }

    override fun <T> shuffle(items: List<T>): List<T> = items
}
