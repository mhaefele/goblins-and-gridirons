package com.mhaefele.gridiron.game.dice

import com.mhaefele.gridiron.game.turn.MatchMutator
import org.springframework.stereotype.Component

/**
 * Thread-local dice binding for in-process work.
 *
 * 1. [withRoller] — explicit overlay (lookahead scripted tape) that must not touch the leaf.
 * 2. [withMatchMutator] — required for every [ContextualDiceRoller] d6/d8/block; faces come from
 *    [com.mhaefele.gridiron.model.MatchDiceScript] when set, else the leaf. Nested bind throws.
 *
 * Overlay ([withRoller]) still wins over match script once a session is bound.
 */
@Component
class DiceRollerContext {
    private val current = ThreadLocal<DiceRoller>()
    private val matchSession = ThreadLocal<MatchMutator>()

    fun <T> withRoller(roller: DiceRoller, block: () -> T): T {
        val previous = current.get()
        current.set(roller)
        return try {
            block()
        } finally {
            if (previous == null) current.remove() else current.set(previous)
        }
    }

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

    /**
     * Overlay for [self] to forward to. Null when unbound, or when [self] *is* the overlay
     * (the leaf must serve its own queues / RNG).
     */
    fun delegate(self: DiceRoller): DiceRoller? {
        val overlay = current.get()
        return if (overlay != null && overlay !== self) overlay else null
    }

    /** Bound session — required for every d6/d8/block through [ContextualDiceRoller]. */
    fun matchMutator(): MatchMutator =
        checkNotNull(matchSession.get()) { "Dice roll requires DiceRollerContext.withMatchMutator — no MatchMutator bound on this thread" }
}
