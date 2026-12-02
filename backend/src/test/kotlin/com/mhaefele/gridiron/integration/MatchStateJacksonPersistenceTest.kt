package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.api.MatchGame
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.board.Ball
import com.mhaefele.gridiron.model.board.BallId
import com.mhaefele.gridiron.model.board.FieldSquare
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.board.ReservesArea
import com.mhaefele.gridiron.model.catalog.TeamCatalog
import com.mhaefele.gridiron.model.persistence.PersistentMatchState
import com.mhaefele.gridiron.model.persistence.PersistentMatchStates
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.TeamSide
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.json.JsonMapper

/** Round-trip [PersistentMatchState] JSON ↔ domain [MatchState]. */
class MatchStateJacksonPersistenceTest : BaseApiTest() {
    @Autowired
    private lateinit var matchGame: MatchGame

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Test
    fun `PersistentMatchState JSON puts coords on players and balls and round-trips`() {
        val created = matchGame.createMatch(
            homeTeamId = TeamCatalog.DWARVES_ID,
            awayTeamId = TeamCatalog.ORCS_ID,
            homeControlledBy = CoachControl.HARNESS,
            awayControlledBy = CoachControl.HARNESS,
        )
        val original = withPiecesOnPitch(created)
        val persistent = PersistentMatchStates.fromDomain(original)

        val json = jsonMapper.writeValueAsString(persistent)
        val tree = jsonMapper.readTree(json)

        assertThat(tree.path("board").has("squares")).isFalse()
        assertThat(tree.path("board").has("reserves")).isFalse()

        val playersNode = tree.path("board").path("players")
        assertThat(playersNode.isArray).isTrue()
        assertThat(playersNode.size()).isEqualTo(original.board.players.size)
        val onPitch = playersNode.first { it.path("id").asString() == "h0" }
        assertThat(onPitch.has("profile")).isFalse()
        assertThat(onPitch.path("coordinate").path("x").asInt()).isEqualTo(5)
        assertThat(onPitch.path("coordinate").path("y").asInt()).isEqualTo(7)
        val inReserves = playersNode.first { it.path("id").asString() == "h1" }
        assertThat(inReserves.has("coordinate")).isFalse()

        val ballsNode = tree.path("board").path("balls")
        assertThat(ballsNode.isArray).isTrue()
        assertThat(ballsNode.size()).isEqualTo(1)
        assertThat(ballsNode[0].path("id").asString()).isEqualTo("ball-0")
        assertThat(ballsNode[0].path("coordinate").path("x").asInt()).isEqualTo(5)
        assertThat(ballsNode[0].path("coordinate").path("y").asInt()).isEqualTo(9)

        val cardsNode = tree.path("cards")
        assertThat(cardsNode.path("deck")[0].isNumber).isTrue()
        assertThat(cardsNode.path("deck")[0].asInt()).isEqualTo(original.cards.deck.first().deckIndex)

        val turnNode = tree.path("currentTurnState")
        assertThat(turnNode.has("actionsUsedThisTurn")).isFalse()
        assertThat(turnNode.has("actionsRemaining")).isFalse()
        assertThat(turnNode.has("regularActionSlotsRemaining")).isTrue()

        val roundTrip = PersistentMatchStates.toDomain(jsonMapper.readValue(json, PersistentMatchState::class.java))
        assertThat(roundTrip.board.squares).isEqualTo(original.board.squares)
        assertThat(roundTrip.board.players.keys).isEqualTo(original.board.players.keys)
        for ((id, player) in original.board.players) {
            val restored = roundTrip.board.players.getValue(id)
            assertThat(restored.team).isEqualTo(player.team)
            assertThat(restored.status).isEqualTo(player.status)
            assertThat(restored.heldBallId).isEqualTo(player.heldBallId)
            assertThat(restored.profile).isEqualTo(player.profile)
        }
        assertThat(roundTrip.board.balls).isEqualTo(original.board.balls)
        assertThat(roundTrip.board.reserves).isEqualTo(original.board.reserves)
        assertThat(roundTrip.cards).isEqualTo(original.cards)
        assertThat(roundTrip.config).isEqualTo(original.config)
    }

    /** Park one player + one loose ball so coords show up on both wire lists. */
    private fun withPiecesOnPitch(state: MatchState): MatchState {
        val id = state.board.reserves.getValue(TeamSide.HOME).playerIds.first()
        val player = state.board.player(id).copy(status = PlayerStatus.STANDING)
        val playerCoord = Coordinate(5, 7)
        val ballId = BallId("ball-0")
        val ballCoord = Coordinate(5, 9)
        val playerSquare = (state.board.squareAt(playerCoord) as FieldSquare).copy(playerId = id)
        val ballSquare = (state.board.squareAt(ballCoord) as FieldSquare).copy(looseBallId = ballId)
        val homeReserves = state.board.reserves.getValue(TeamSide.HOME).playerIds.filterNot { it == id }
        return state.copy(
            board = state.board.copy(
                squares = state.board.squares + (playerCoord to playerSquare) + (ballCoord to ballSquare),
                players = state.board.players + (id to player),
                balls = state.board.balls + (ballId to Ball(ballId)),
                reserves = state.board.reserves + (TeamSide.HOME to ReservesArea(homeReserves)),
            ),
        )
    }
}
