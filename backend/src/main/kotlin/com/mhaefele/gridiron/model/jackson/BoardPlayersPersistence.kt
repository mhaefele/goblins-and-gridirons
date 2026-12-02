package com.mhaefele.gridiron.model.jackson

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.mhaefele.gridiron.model.board.BallId
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.catalog.ArmourStat
import com.mhaefele.gridiron.model.catalog.MoveValue
import com.mhaefele.gridiron.model.catalog.PositionProfile
import com.mhaefele.gridiron.model.catalog.StatLine
import com.mhaefele.gridiron.model.catalog.ThrowStat
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.core.JsonToken
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.deser.std.StdDeserializer
import tools.jackson.databind.ser.std.StdSerializer
import tools.jackson.databind.type.TypeFactory

/**
 * Persist [Board.players] as a JSON **array** of [PersistedPlayer] (not a map).
 * [Player.profile] is omitted on the wire ([JsonIgnore] on the domain field).
 *
 * Deserialization builds players with [UNINFLATED_PLAYER_PROFILE]; [inflatePlayerProfiles]
 * fills real catalog profiles after the full [com.mhaefele.gridiron.model.MatchState] exists
 * (so we do not need config-before-board or context attributes).
 *
 * Assumes setup-shaped player ids (`hN`/`aN` = roster order). Backlog: first-class
 * team+rosterIndex [PlayerId].
 */
class BoardPlayersPersistenceSerializer : StdSerializer<Map<PlayerId, Player>>(Map::class.java) {
    override fun serialize(value: Map<PlayerId, Player>, gen: JsonGenerator, ctxt: SerializationContext) {
        val rows = value.values.sortedBy { it.id.value }.map { it.toPersisted() }
        ctxt.writeValue(gen, rows)
    }
}

class BoardPlayersPersistenceDeserializer : StdDeserializer<Map<PlayerId, Player>>(Map::class.java) {
    override fun deserialize(p: JsonParser, ctxt: DeserializationContext): Map<PlayerId, Player> {
        if (p.currentToken() != JsonToken.START_ARRAY) {
            throw ctxt.wrongTokenException(p, handledType(), JsonToken.START_ARRAY, "players must be a JSON array")
        }
        val rows: List<PersistedPlayer> = ctxt.readValue(p, persistedPlayerListType(ctxt.typeFactory))
        return rows.associate { row -> row.id to row.toUninflatedPlayer() }
    }
}

/**
 * Wire shape for one player on the board — same fields as [Player] minus catalog [Player.profile].
 * Jackson owns property names; we only map to/from the domain type.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
internal data class PersistedPlayer(
    val id: PlayerId,
    val team: TeamSide,
    val status: PlayerStatus,
    val heldBallId: BallId?,
)

/**
 * Placeholder until [inflatePlayerProfiles] runs. Throw-capable so [Player] init accepts a held ball.
 * Identity check (`===`) marks rows still needing catalog fill.
 */
internal val UNINFLATED_PLAYER_PROFILE = PositionProfile(
    name = "UNINFLATED",
    stats = StatLine(
        move = MoveValue.Fixed(1),
        blockDiceCount = 1,
        throwStat = ThrowStat.Threshold(4),
        armour = ArmourStat.Threshold(4),
    ),
)

private fun Player.toPersisted(): PersistedPlayer =
    PersistedPlayer(id = id, team = team, status = status, heldBallId = heldBallId)

private fun PersistedPlayer.toUninflatedPlayer(): Player =
    Player(id, team, UNINFLATED_PLAYER_PROFILE, status, heldBallId)

private fun persistedPlayerListType(typeFactory: TypeFactory) =
    typeFactory.constructCollectionType(List::class.java, PersistedPlayer::class.java)
