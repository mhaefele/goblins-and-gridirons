package com.mhaefele.gridiron.model

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class MatchDiceScriptTest {
    @Test
    fun `queued consumes head first`() {
        val script = MatchDiceScript(d6 = listOf(4, 2), d8 = listOf(7), block = listOf(BlockDieFace.SHOVE, BlockDieFace.MISS))
        val (d6, afterD6) = script.takeD6()
        assertThat(d6).isEqualTo(4)
        assertThat(afterD6.d6).containsExactly(2)
        val (d8, afterD8) = afterD6.takeD8()
        assertThat(d8).isEqualTo(7)
        assertThat(afterD8.d8).isEmpty()
        val (block, afterBlock) = afterD8.takeBlock(2)
        assertThat(block).containsExactly(BlockDieFace.SHOVE, BlockDieFace.MISS)
        assertThat(afterBlock.block).isEmpty()
    }

    @Test
    fun `queues win then awesome forever`() {
        val script = MatchDiceScript.awesome().copy(d6 = listOf(1))
        val (a, mid) = script.takeD6()
        val (b, after) = mid.takeD6()
        assertThat(a).isEqualTo(1)
        assertThat(b).isEqualTo(6)
        assertThat(after.d6).isEmpty()
        assertThat(script.takeBlock(2).first).containsExactly(BlockDieFace.SMASH, BlockDieFace.SMASH)
    }

    @Test
    fun `terrible forever`() {
        val script = MatchDiceScript.terrible()
        assertThat(script.takeD6().first).isEqualTo(1)
        assertThat(script.takeBlock(1).first).containsExactly(BlockDieFace.MISS)
    }

    @Test
    fun `queued empty cannot provide — take still errors`() {
        val empty = MatchDiceScript()
        assertThat(empty.canProvideD6()).isFalse()
        assertThat(empty.canProvideD8()).isFalse()
        assertThat(empty.canProvideBlock(1)).isFalse()
        assertThrows<IllegalStateException> { empty.takeD6() }
        assertThrows<IllegalStateException> { empty.takeD8() }
    }

    @Test
    fun `fromSeed is deterministic`() {
        val a = MatchDiceScript.fromSeed(42L, queueLen = 8)
        val b = MatchDiceScript.fromSeed(42L, queueLen = 8)
        assertThat(a).isEqualTo(b)
        assertThat(a.d6).hasSize(8)
        assertThat(a.block).hasSize(8)
    }
}
