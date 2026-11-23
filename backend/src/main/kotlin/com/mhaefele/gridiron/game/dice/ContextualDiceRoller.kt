package com.mhaefele.gridiron.game.dice

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component

/**
 * Injected [DiceRoller] priority for d6 / d8 / block:
 * 0. [DiceRollerContext.withMatchMutator] must be active (else throw)
 * 1. [DiceRollerContext] overlay (lookahead [withRoller])
 * 2. Bound session [MatchState.dice] when set
 * 3. [ScriptedDiceRoller] profile bean, else [RandomDiceRoller]
 *
 * [shuffle] stays leaf/overlay only — match script does not own deck entropy; setup may shuffle
 * before a session exists.
 *
 * [coinTossCoachA] is create-time only: always true-random via [random], never scripted / never
 * session-bound (there is no match yet).
 */
@Component
@Primary
class ContextualDiceRoller(
    private val diceRollerContext: DiceRollerContext,
    private val random: RandomDiceRoller,
    private val scripted: ScriptedDiceRoller? = null,
) : DiceRoller {
    private fun leaf(): DiceRoller = scripted ?: random

    /**
     * Toss **loser** is Coach A (sets up first, acts first). D6 1–3 HOME wins → AWAY is Coach A;
     * 4–6 AWAY wins → HOME is Coach A. Not on [DiceRoller] — not scriptable.
     */
    fun coinTossCoachA(): TeamSide =
        if (random.d6() <= 3) TeamSide.AWAY else TeamSide.HOME

    override fun d6(): Int {
        val session = diceRollerContext.matchMutator()
        diceRollerContext.delegate(this)?.let { return it.d6() }
        if (session.hasDiceScript()) return session.takeD6()
        return leaf().d6()
    }

    override fun d8(): Int {
        val session = diceRollerContext.matchMutator()
        diceRollerContext.delegate(this)?.let { return it.d8() }
        if (session.hasDiceScript()) return session.takeD8()
        return leaf().d8()
    }

    override fun blockDice(count: Int): List<BlockDieFace> {
        val session = diceRollerContext.matchMutator()
        diceRollerContext.delegate(this)?.let { return it.blockDice(count) }
        if (session.hasDiceScript()) return session.takeBlockDice(count)
        return leaf().blockDice(count)
    }

    override fun <T> shuffle(items: List<T>): List<T> {
        diceRollerContext.delegate(this)?.let { return it.shuffle(items) }
        return leaf().shuffle(items)
    }
}
