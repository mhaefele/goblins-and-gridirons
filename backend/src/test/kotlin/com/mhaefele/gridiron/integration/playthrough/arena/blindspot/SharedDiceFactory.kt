package com.mhaefele.gridiron.integration.playthrough.arena.blindspot

import com.mhaefele.gridiron.model.MatchDiceScript

/**
 * Builds identical [MatchDiceScript] tapes from a seed so two forks consume the same roll stream
 * in order (not event-aligned — different action trees still share luck order).
 */
internal object SharedDiceFactory {
    private const val QUEUE_LEN = 512

    fun identicalPair(seed: Long): Pair<MatchDiceScript, MatchDiceScript> {
        val script = MatchDiceScript.fromSeed(seed, QUEUE_LEN)
        return script to script.copy()
    }
}