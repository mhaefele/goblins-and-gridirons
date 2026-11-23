package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.game.dice.ContextualDiceRoller
import com.mhaefele.gridiron.game.dice.DiceRollerContext
import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.integration.support.BaseApiTest
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpEntity
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.web.client.HttpStatusCodeException
import org.springframework.web.client.RestTemplate

/** HTTP queue endpoints for [com.mhaefele.gridiron.api.testonly.ScriptedDiceController]. */
class ScriptedDiceApiTest : BaseApiTest() {

    @Autowired
    private lateinit var restTemplate: RestTemplate

    @Autowired
    private lateinit var contextualDice: ContextualDiceRoller

    @Autowired
    private lateinit var diceRollerContext: DiceRollerContext

    @Test
    fun `posts queue overrides onto match state and rolls consume them`() {
        val created = api.createMatch(api.defaultCreateMatchRequest())
        matchId = created.matchId
        val base = "/api/matches/${matchId.value}/test/dice"

        restTemplate.exchange("$base/d6", HttpMethod.POST, HttpEntity(mapOf("values" to listOf(6, 2))), Void::class.java)
        restTemplate.exchange("$base/d8", HttpMethod.POST, HttpEntity(mapOf("values" to listOf(7))), Void::class.java)
        restTemplate.exchange("$base/block", HttpMethod.POST, HttpEntity(mapOf("values" to listOf("MISS"))), Void::class.java)

        val queued = loadMatch(matchId).dice!!
        assertThat(queued.d6).containsExactly(6, 2)
        assertThat(queued.d8).containsExactly(7)
        assertThat(queued.block).containsExactly(BlockDieFace.MISS)

        val session = MatchMutator(loadMatch(matchId))
        diceRollerContext.withMatchMutator(session) {
            assertThat(contextualDice.d6()).isEqualTo(6)
            assertThat(contextualDice.d6()).isEqualTo(2)
            assertThat(contextualDice.d8()).isEqualTo(7)
            assertThat(contextualDice.blockDice(1)).containsExactly(BlockDieFace.MISS)
        }
        assertThat(session.toMatchState().dice!!.d6).isEmpty()
        assertThat(session.toMatchState().dice!!.d8).isEmpty()
        assertThat(session.toMatchState().dice!!.block).isEmpty()
    }

    @Test
    fun `rejects empty queue bodies`() {
        val created = api.createMatch(api.defaultCreateMatchRequest())
        matchId = created.matchId
        assertThatThrownBy { restTemplate.exchange("/api/matches/${matchId.value}/test/dice/d6", HttpMethod.POST, HttpEntity(mapOf("values" to emptyList<Int>())), Void::class.java,) }
            .isInstanceOf(HttpStatusCodeException::class.java)
            .extracting { (it as HttpStatusCodeException).statusCode }
            .isEqualTo(HttpStatus.BAD_REQUEST)
    }

    @Test
    fun `rejects out-of-range d6 values`() {
        val created = api.createMatch(api.defaultCreateMatchRequest())
        matchId = created.matchId
        assertThatThrownBy { restTemplate.exchange("/api/matches/${matchId.value}/test/dice/d6", HttpMethod.POST, HttpEntity(mapOf("values" to listOf(9))), Void::class.java,) }
            .isInstanceOf(HttpStatusCodeException::class.java)
            .extracting { (it as HttpStatusCodeException).statusCode }
            .isEqualTo(HttpStatus.BAD_REQUEST)
    }
}
