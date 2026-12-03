package com.mhaefele.gridiron.game.dice

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.game.dice.dto.bestBlockFace
import com.mhaefele.gridiron.game.dice.dto.bestEnforcerOrder
import com.mhaefele.gridiron.game.dice.dto.blockDiceCount
import com.mhaefele.gridiron.game.dice.dto.distinctFaceOrders
import com.mhaefele.gridiron.game.dice.dto.rollBlockPool
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

class BlockDieTest {
    @ParameterizedTest
    @CsvSource(
        "1, false, 1",
        "2, false, 2",
        "2, true, 3",
        "3, true, 3",
    )
    fun blockDiceCount(blockStat: Int, assisted: Boolean, expected: Int) {
        assertThat(blockDiceCount(blockStat, assisted)).isEqualTo(expected)
    }

    @Test
    fun `weightedFaces expands shove twice`() {
        assertThat(BlockDieFace.SHOVE.weight).isEqualTo(2)
        assertThat(BlockDieFace.SMASH.weight).isEqualTo(1)
        assertThat(BlockDieFace.weightedFaces()).containsExactly(
            BlockDieFace.SMASH,
            BlockDieFace.FLATTEN,
            BlockDieFace.SHOVE,
            BlockDieFace.SHOVE,
            BlockDieFace.TACKLE,
            BlockDieFace.MISS,
        )
    }

    @Test
    fun `best face prefers smash over miss`() {
        assertThat(bestBlockFace(listOf(BlockDieFace.MISS, BlockDieFace.SMASH)))
            .isEqualTo(BlockDieFace.SMASH)
    }

    @Test
    fun `best enforcer order puts smash before miss`() {
        assertThat(bestEnforcerOrder(listOf(BlockDieFace.MISS, BlockDieFace.SMASH)))
            .containsExactly(BlockDieFace.SMASH, BlockDieFace.MISS)
    }

    @Test
    fun `distinct face orders are stable for the same multiset`() {
        val fromMissFirst = distinctFaceOrders(listOf(BlockDieFace.MISS, BlockDieFace.SMASH))
        val fromSmashFirst = distinctFaceOrders(listOf(BlockDieFace.SMASH, BlockDieFace.MISS))
        assertThat(fromMissFirst).isEqualTo(fromSmashFirst)
        // Canonical start = ordinal order (SMASH before MISS).
        assertThat(fromMissFirst).containsExactly(
            listOf(BlockDieFace.SMASH, BlockDieFace.MISS),
            listOf(BlockDieFace.MISS, BlockDieFace.SMASH),
        )
        assertThat(fromMissFirst.indexOf(listOf(BlockDieFace.SMASH, BlockDieFace.MISS))).isEqualTo(0)
        assertThat(fromMissFirst.indexOf(listOf(BlockDieFace.MISS, BlockDieFace.SMASH))).isEqualTo(1)
    }

    @Test
    fun `roll block pool picks best of queued dice`() {
        val roller = MatchDiceScriptRoller(MatchDiceScript(block = listOf(BlockDieFace.MISS, BlockDieFace.FLATTEN, BlockDieFace.SHOVE)))

        assertThat(rollBlockPool(roller, blockStat = 2, assisted = true))
            .isEqualTo(BlockDieFace.FLATTEN)
    }
}
