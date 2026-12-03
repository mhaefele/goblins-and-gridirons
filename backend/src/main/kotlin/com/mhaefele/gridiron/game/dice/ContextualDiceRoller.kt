package com.mhaefele.gridiron.game.dice

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.context.annotation.Primary
import org.springframework.stereotype.Component

/**
 * Injected [DiceRoller] for d6 / d8 / block:
 * 0. [DiceRollerContext.withMatchMutator] must be active (else throw)
 * 1. Bound session [MatchState.dice] when that channel can still provide a face
 *    (queue head, or awesome/terrible forever) — empty [MatchDiceSupply.QUEUED] → fall through
 * 2. [RandomDiceRoller]
 *
 * [shuffle] is always [random] (match script does not own deck entropy).
 *
 * [coinTossCoachA] is create-time only: always true-random via [random], never scripted / never
 * session-bound (there is no match yet).
 */
@Component
@Primary
class ContextualDiceRoller(
    private val diceRollerContext: DiceRollerContext,
    private val random: RandomDiceRoller,
) : DiceRoller {
    /**
     * Toss **loser** is Coach A (sets up first, acts first). D6 1–3 HOME wins → AWAY is Coach A;
     * 4–6 AWAY wins → HOME is Coach A. Not on [DiceRoller] — not scriptable.
     */
    fun coinTossCoachA(): TeamSide =
        if (random.d6() <= 3) TeamSide.AWAY else TeamSide.HOME

    override fun d6(): Int {
        val session = diceRollerContext.matchMutator()
        if (session.canTakeD6()) return session.takeD6()
        return random.d6()
    }

    override fun d8(): Int {
        val session = diceRollerContext.matchMutator()
        if (session.canTakeD8()) return session.takeD8()
        return random.d8()
    }

    override fun blockDice(count: Int): List<BlockDieFace> {
        val session = diceRollerContext.matchMutator()
        if (session.canTakeBlock(count)) return session.takeBlockDice(count)
        return random.blockDice(count)
    }

    override fun <T> shuffle(items: List<T>): List<T> = random.shuffle(items)
}
