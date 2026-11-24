package com.mhaefele.gridiron.integration.support

import com.mhaefele.gridiron.api.MatchGame
import com.mhaefele.gridiron.api.MatchNotFoundException
import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.shared.Direction
import com.mhaefele.gridiron.shared.MatchId

/**
 * Fluent match-scoped dice scripting for API tests — queues onto [com.mhaefele.gridiron.model.MatchState.dice]
 * via [MatchGame], not a process-wide roller.
 */
class MatchTestDice(
    private val matchGame: MatchGame,
    private val matchId: () -> MatchId,
) {
    private fun id(): MatchId =
        try {
            matchId()
        } catch (_: UninitializedPropertyAccessException) {
            error("Set matchId (create/seed match) before scripting dice")
        }

    fun reset(): MatchTestDice {
        // Before/AfterEach always call reset; arena / deleteMatch may already have removed the match.
        if (hasMatchId()) {
            try {
                matchGame.clearTestDice(matchId())
            } catch (_: MatchNotFoundException) {
            }
        }
        return this
    }

    /** Live [com.mhaefele.gridiron.game.dice.RandomDiceRoller] until the next [reset]. */
    fun usePassThrough(): MatchTestDice = reset()

    fun useAwesome(): MatchTestDice {
        matchGame.replaceTestDice(id(), MatchDiceScript.awesome())
        return this
    }

    fun useTerrible(): MatchTestDice {
        matchGame.replaceTestDice(id(), MatchDiceScript.terrible())
        return this
    }

    fun queueD6(vararg values: Int) = queueD6(values.toList())

    fun queueD6(values: List<Int>): MatchTestDice {
        matchGame.enqueueTestDiceD6(id(), values)
        return this
    }

    fun queueD8(vararg values: Int) = queueD8(values.toList())

    fun queueD8(values: List<Int>): MatchTestDice {
        matchGame.enqueueTestDiceD8(id(), values)
        return this
    }

    fun queueBounce(vararg directions: Direction) = queueD8(directions.map { it.d8Value })

    fun queueBlockDice(vararg faces: BlockDieFace) = queueBlockDice(faces.toList())

    fun queueBlockDice(faces: List<BlockDieFace>): MatchTestDice {
        matchGame.enqueueTestDiceBlock(id(), faces)
        return this
    }

    private fun hasMatchId(): Boolean =
        try {
            val host = matchId()
            host.value.isNotBlank()
        } catch (_: UninitializedPropertyAccessException) {
            false
        } catch (_: IllegalStateException) {
            false
        }
}