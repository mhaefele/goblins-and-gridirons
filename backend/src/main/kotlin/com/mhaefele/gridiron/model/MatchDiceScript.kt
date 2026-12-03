package com.mhaefele.gridiron.model

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import kotlin.random.Random

/**
 * Match-owned dice script — travels with [MatchState] so undo / fork / bank reload keep the same
 * upcoming rolls (and awesome/terrible supply) without a parallel roller side-channel.
 *
 * Consume order: non-empty queue heads first, then forever [MatchDiceSupply.AWESOME] /
 * [MatchDiceSupply.TERRIBLE]. [MatchDiceSupply.QUEUED] with an empty channel is “no script face”
 * — [com.mhaefele.gridiron.game.dice.ContextualDiceRoller] falls through to live random
 * ([canProvideD6] / [canProvideD8] / [canProvideBlock]); [takeD6] / [takeD8] / [takeBlock] still
 * error if called when that channel cannot provide (direct unit / overlay misuse).
 */
data class MatchDiceScript(
    /** Forever faces after queues empty; [QUEUED] means no forever fallback (roller fallthrough). */
    val supply: MatchDiceSupply = MatchDiceSupply.QUEUED,
    /** Upcoming D6 faces (1–6), head-first. */
    val d6: List<Int> = emptyList(),
    /** Upcoming D8 faces (1–8), head-first. */
    val d8: List<Int> = emptyList(),
    /** Upcoming block faces, head-first. */
    val block: List<BlockDieFace> = emptyList(),
) {
    init {
        d6.forEach { require(it in 1..6) { "MatchDiceScript D6 must be 1–6, got $it" } }
        d8.forEach { require(it in 1..8) { "MatchDiceScript D8 must be 1–8, got $it" } }
    }

    fun canProvideD6(): Boolean = d6.isNotEmpty() || supply != MatchDiceSupply.QUEUED

    fun canProvideD8(): Boolean = d8.isNotEmpty() || supply != MatchDiceSupply.QUEUED

    fun canProvideBlock(count: Int): Boolean {
        require(count > 0) { "Block dice count must be positive" }
        return block.size >= count || supply != MatchDiceSupply.QUEUED
    }

    fun takeD6(): Pair<Int, MatchDiceScript> {
        if (d6.isNotEmpty()) return d6.first() to copy(d6 = d6.drop(1))
        return when (supply) {
            MatchDiceSupply.AWESOME  -> 6 to this
            MatchDiceSupply.TERRIBLE -> 1 to this
            MatchDiceSupply.QUEUED   -> error("MatchDiceScript D6 queue exhausted")
        }
    }

    fun takeD8(): Pair<Int, MatchDiceScript> {
        if (d8.isNotEmpty()) return d8.first() to copy(d8 = d8.drop(1))
        return when (supply) {
            MatchDiceSupply.AWESOME  -> 1 to this
            MatchDiceSupply.TERRIBLE -> 1 to this
            MatchDiceSupply.QUEUED   -> error("MatchDiceScript D8 queue exhausted")
        }
    }

    fun takeBlock(count: Int): Pair<List<BlockDieFace>, MatchDiceScript> {
        require(count > 0) { "Block dice count must be positive" }
        if (block.size >= count) {
            return block.take(count) to copy(block = block.drop(count))
        }
        // Partial queue + forever supply: drain queue then pad (same spirit as Scripted per-die).
        when (supply) {
            MatchDiceSupply.AWESOME, MatchDiceSupply.TERRIBLE -> {
                val padFace = if (supply == MatchDiceSupply.AWESOME) BlockDieFace.SMASH else BlockDieFace.MISS
                val faces = block + List(count - block.size) { padFace }
                return faces to copy(block = emptyList())
            }
            MatchDiceSupply.QUEUED                            -> error("MatchDiceScript block queue exhausted (need $count, have ${block.size})")
        }
    }

    /** Append upcoming faces (head still consumed first). */
    fun appendD6(values: List<Int>): MatchDiceScript = copy(d6 = d6 + values)

    fun appendD8(values: List<Int>): MatchDiceScript = copy(d8 = d8 + values)

    fun appendBlock(faces: List<BlockDieFace>): MatchDiceScript = copy(block = block + faces)

    companion object {
        fun awesome(): MatchDiceScript = MatchDiceScript(supply = MatchDiceSupply.AWESOME)

        fun terrible(): MatchDiceScript = MatchDiceScript(supply = MatchDiceSupply.TERRIBLE)

        /** Oversized queued tape from a seed (bank / repeatable play). */
        fun fromSeed(seed: Long, queueLen: Int = 64): MatchDiceScript {
            require(queueLen > 0) { "queueLen must be > 0" }
            val rng = Random(seed)
            val weighted = BlockDieFace.weightedFaces()
            return MatchDiceScript(
                supply = MatchDiceSupply.QUEUED,
                d6 = List(queueLen) { rng.nextInt(1, 7) },
                d8 = List(queueLen) { rng.nextInt(1, 9) },
                block = List(queueLen) { weighted[rng.nextInt(weighted.size)] },
            )
        }
    }
}

/** How [MatchDiceScript] produces faces. */
enum class MatchDiceSupply {
    /** Consume queues; empty channel → live random via [com.mhaefele.gridiron.game.dice.ContextualDiceRoller]. */
    QUEUED,
    /** Forever 6 / bounce-1 / SMASH. */
    AWESOME,
    /** Forever 1 / MISS. */
    TERRIBLE,
}
