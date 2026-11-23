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
    private val leaf = ScriptedDiceRoller(fallbackToDefaultPattern = false)
    private val bean = ContextualDiceRoller(context, RandomDiceRoller(Random(0)), leaf)

    private fun session(dice: MatchDiceScript? = null) = MatchMutator(matchState().copy(dice = dice))

    private fun <T> withSession(dice: MatchDiceScript? = null, block: () -> T): T =
        context.withMatchMutator(session(dice), block)

    @Test
    fun `thread overlay is used then previous roller is restored`() {
        leaf.queueD6(5)
        val overlay = ScriptedDiceRoller(fallbackToDefaultPattern = false).queueD6(4, 3)

        withSession {
            context.withRoller(overlay) {
                assertThat(bean.d6()).isEqualTo(4)
                context.withRoller(ScriptedDiceRoller(fallbackToDefaultPattern = false).queueD6(1)) { assertThat(bean.d6()).isEqualTo(1) }
                assertThat(bean.d6()).isEqualTo(3)
            }
            assertThat(bean.d6()).isEqualTo(5)
        }
    }

    @Test
    fun `bound overlay does not recurse into itself`() {
        leaf.queueD6(6)
        withSession {
            context.withRoller(bean) { assertThat(bean.d6()).isEqualTo(6) }
        }
    }

    @Test
    fun `overlay restore runs when the block throws`() {
        leaf.queueD6(5)
        assertThatThrownBy {
            withSession {
                context.withRoller(ScriptedDiceRoller(fallbackToDefaultPattern = false).queueD6(1)) { error("boom") }
            }
        }.hasMessage("boom")
        withSession { assertThat(bean.d6()).isEqualTo(5) }
    }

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
    fun `match script consumed when bound and no overlay`() {
        leaf.queueD6(5)
        val s = session(MatchDiceScript(d6 = listOf(4, 2)))
        context.withMatchMutator(s) {
            assertThat(bean.d6()).isEqualTo(4)
            assertThat(bean.d6()).isEqualTo(2)
            assertThat(s.toMatchState().dice!!.d6).isEmpty()
        }
        withSession { assertThat(bean.d6()).isEqualTo(5) }
    }

    @Test
    fun `overlay wins over match script`() {
        leaf.queueD6(5)
        val s = session(MatchDiceScript(d6 = listOf(4)))
        val overlay = ScriptedDiceRoller(fallbackToDefaultPattern = false).queueD6(3)
        context.withMatchMutator(s) {
            context.withRoller(overlay) { assertThat(bean.d6()).isEqualTo(3) }
            assertThat(bean.d6()).isEqualTo(4)
        }
        withSession { assertThat(bean.d6()).isEqualTo(5) }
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
    fun `coinTossCoachA uses true random not scripted leaf`() {
        leaf.queueD6(6, 6, 6) // must not affect toss
        val seeded = ContextualDiceRoller(context, RandomDiceRoller(Random(1)), leaf)
        // Random(1) first nextInt(6)+1 is deterministic; assert toss ignores leaf queue.
        val a = seeded.coinTossCoachA()
        val b = ContextualDiceRoller(context, RandomDiceRoller(Random(1)), leaf).coinTossCoachA()
        assertThat(a).isEqualTo(b)
        assertThat(leaf.d6()).isEqualTo(6) // queue untouched by toss
    }
}
