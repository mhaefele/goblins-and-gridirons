package com.mhaefele.gridiron.api.testonly

import com.mhaefele.gridiron.api.MatchGame
import com.mhaefele.gridiron.shared.MatchId
import jakarta.validation.Valid
import org.springframework.context.annotation.Profile
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

/**
 * Queues override rolls onto [com.mhaefele.gridiron.model.MatchState.dice] for one match —
 * present on `test` / `scripted-dice` only.
 *
 * Posted values append in order for that die type; consumption is via
 * [com.mhaefele.gridiron.game.turn.MatchActionRunner] (match-owned script before the leaf roller).
 */
@RestController
@RequestMapping("/api/matches/{matchId}/test/dice")
@Profile("test", "scripted-dice")
class ScriptedDiceController(
    private val matchGame: MatchGame,
) {
    @PostMapping("/d6")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun queueD6(@PathVariable matchId: MatchId, @Valid @RequestBody request: QueueDiceValuesRequest) {
        matchGame.enqueueTestDiceD6(matchId, request.values)
    }

    @PostMapping("/d8")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun queueD8(@PathVariable matchId: MatchId, @Valid @RequestBody request: QueueDiceValuesRequest) {
        matchGame.enqueueTestDiceD8(matchId, request.values)
    }

    @PostMapping("/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun queueBlock(@PathVariable matchId: MatchId, @Valid @RequestBody request: QueueBlockDiceRequest) {
        matchGame.enqueueTestDiceBlock(matchId, request.values)
    }
}
