package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.api.MatchGame
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.catalog.TeamCatalog
import com.mhaefele.gridiron.shared.CoachControl
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.json.JsonMapper

/** Round-trip [MatchState] JSON: players/cards as catalog indexes, no embedded blobs. */
class MatchStateJacksonPersistenceTest : BaseApiTest() {
    @Autowired
    private lateinit var matchGame: MatchGame

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Test
    fun `MatchState JSON stores players and cards as catalog indexes and reinflates`() {
        val original = matchGame.createMatch(
            homeTeamId = TeamCatalog.DWARVES_ID,
            awayTeamId = TeamCatalog.ORCS_ID,
            homeControlledBy = CoachControl.HARNESS,
            awayControlledBy = CoachControl.HARNESS,
        )

        val json = jsonMapper.writeValueAsString(original)
        val tree = jsonMapper.readTree(json)

        val playersNode = tree.path("board").path("players")
        assertThat(playersNode.isArray).isTrue()
        assertThat(playersNode.size()).isEqualTo(original.board.players.size)
        assertThat(playersNode[0].has("profile")).isFalse()
        assertThat(playersNode[0].has("id")).isTrue()

        val cardsNode = tree.path("cards")
        assertThat(cardsNode.path("activeSlots").isArray).isTrue()
        assertThat(cardsNode.path("deck").isArray).isTrue()
        assertThat(cardsNode.path("deck")[0].isNumber).isTrue()
        assertThat(cardsNode.path("deck")[0].asInt()).isEqualTo(original.cards.deck.first().deckIndex)
        assertThat(cardsNode.path("activeSlots")[0].has("challenge")).isFalse()
        assertThat(cardsNode.path("activeSlots")[0].has("bonusPlay")).isFalse()

        val roundTrip = jsonMapper.readValue(json, MatchState::class.java)
        assertThat(roundTrip.board.players.keys).isEqualTo(original.board.players.keys)
        for ((id, player) in original.board.players) {
            val restored = roundTrip.board.players.getValue(id)
            assertThat(restored.team).isEqualTo(player.team)
            assertThat(restored.status).isEqualTo(player.status)
            assertThat(restored.heldBallId).isEqualTo(player.heldBallId)
            assertThat(restored.profile).isEqualTo(player.profile)
        }
        assertThat(roundTrip.cards).isEqualTo(original.cards)
        assertThat(roundTrip.config).isEqualTo(original.config)
    }
}
