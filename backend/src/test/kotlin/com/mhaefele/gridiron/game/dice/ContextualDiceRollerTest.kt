package com.mhaefele.gridiron.game.dice

import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.support.matchState
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.Random

class ContextualDiceRollerTest {
    private val context = DiceRollerContext()
    private val random = RandomDiceRoller(Random(0))
    private val bean = ContextualDiceRoller(context, random)

    private fun session(dice: MatchDiceScript? = null) = MatchMutator(matchState().copy(dice = dice))

    private fun <T> withSession(dice: MatchDiceScript? = null, block: () -> T): T =
        context.withMatchMutator(session(dice), block)

    @Test
    fun `roll without match session throws`() {
        assertThatThrownBy { bean.d6() }.hasMessageContaining("no MatchMutator bound")
        assertThatThrownBy { bean.d8() }.hasMessageContaining("no MatchMutator bound")
        assertThatThrownBy { bean.blockDice(1) }.hasMessageContaining("no MatchMutator bound")
    }

    @Test
    fun `nested withMatchMutator throws`() {
        withSession {
            assertThatThrownBy {
                context.withMatchMutator(session()) { }
            }.hasMessageContaining("already bound")
        }
    }

    @Test
    fun `match script consumed when bound`() {
        val s = session(MatchDiceScript(d6 = listOf(4, 2)))
        context.withMatchMutator(s) {
            assertThat(bean.d6()).isEqualTo(4)
            assertThat(bean.d6()).isEqualTo(2)
            assertThat(s.toMatchState().dice!!.d6).isEmpty()
        }
    }

    @Test
    fun `null match script falls through to random`() {
        withSession(dice = null) { assertThat(bean.d6()).isBetween(1, 6) }
    }

    @Test
    fun `queued empty channel falls through to random`() {
        // Script present but D8 queue empty (e.g. leftover placement tape) — must not crash bounce.
        withSession(MatchDiceScript(d6 = listOf(3))) {
            assertThat(bean.d6()).isEqualTo(3)
            assertThat(bean.d8()).isBetween(1, 8)
            assertThat(bean.d6()).isBetween(1, 6)
        }
    }

    @Test
    fun `awesome match script forever`() {
        withSession(MatchDiceScript.awesome()) {
            assertThat(bean.d6()).isEqualTo(6)
            assertThat(bean.d6()).isEqualTo(6)
            assertThat(bean.d8()).isEqualTo(1)
        }
    }

    @Test
    fun `coinTossCoachA uses true random not match script`() {
        val seeded = ContextualDiceRoller(context, RandomDiceRoller(Random(1)))
        val a = seeded.coinTossCoachA()
        val b = ContextualDiceRoller(context, RandomDiceRoller(Random(1))).coinTossCoachA()
        assertThat(a).isEqualTo(b)
    }
}
