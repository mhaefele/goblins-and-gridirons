package com.mhaefele.gridiron.integration.playthrough

import com.mhaefele.gridiron.integration.support.BaseApiTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

/**
 * Short arena smoke — also asserts every live menu encodes through [AiStepMapper.toAiStepDto]
 * (wired in [SingleGameArenaRunner]).
 *
 * `mvn test -Dtest=OpponentArenaSmoke5Test -Dsurefire.useFile=false`
 */
class OpponentArenaSmoke5Test:BaseApiTest() {
    @Autowired
    lateinit var opponentArena: OpponentArena

    @BeforeEach
    fun setup() {
        dice.usePassThrough()
    }

    @Test
    fun `six paired games`() {
        val series = opponentArena.playSeries(games = 6, seed = 42L)
        println(series)
        check(series.details.size == 6)
    }
}
