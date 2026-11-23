package com.mhaefele.gridiron.game.dice

import com.mhaefele.gridiron.game.turn.MatchMutator
import org.springframework.stereotype.Component

/**
 * Thread-local [MatchMutator] bind so [ContextualDiceRoller] can read [MatchState.dice]
 * without threading the session through every roll site.
 */
@Component
class DiceRollerContext {
    private val matchSession = ThreadLocal<MatchMutator>()

    /**
     * Glue: [DiceRoller] is a Spring singleton; [MatchMutator] is a per-call session that owns
     * [com.mhaefele.gridiron.model.MatchState.dice]. The honest owner would thread the session
     * through every roll site — we do not. Bind once per mutate/dry-run window; nested bind is a
     * bug (no stack). What lies: roll sites still see a plain [DiceRoller], but
     * [ContextualDiceRoller] refuses to roll unless this bind is active. Real signal: this
     * ThreadLocal non-null — not "session was constructed" and not [MatchMutator.hasDiceScript]
     * (null script still rolls via the leaf).
     */
    fun <T> withMatchMutator(session: MatchMutator, block: () -> T): T {
        check(matchSession.get() == null) { "MatchMutator already bound for dice on this thread — nested withMatchMutator is not allowed" }
        matchSession.set(session)
        return try {
            block()
        } finally {
            matchSession.remove()
        }
    }

    /** Bound session — required for every d6/d8/block through [ContextualDiceRoller]. */
    fun matchMutator(): MatchMutator =
        checkNotNull(matchSession.get()) { "Dice roll requires DiceRollerContext.withMatchMutator — no MatchMutator bound on this thread" }
}
