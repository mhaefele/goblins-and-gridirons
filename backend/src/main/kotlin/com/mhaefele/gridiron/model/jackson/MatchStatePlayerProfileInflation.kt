package com.mhaefele.gridiron.model.jackson

import com.mhaefele.gridiron.game.setupRosterIndex
import com.mhaefele.gridiron.model.MatchConfig
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.model.catalog.TeamCatalog
import com.mhaefele.gridiron.shared.TeamSide
import tools.jackson.core.JsonParser
import tools.jackson.databind.BeanDescription
import tools.jackson.databind.DeserializationConfig
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.deser.ValueDeserializerModifier
import tools.jackson.databind.deser.std.DelegatingDeserializer

/**
 * After a normal [MatchState] bean deserialize, replace [UNINFLATED_PLAYER_PROFILE] rows with
 * catalog profiles from [MatchConfig] team ids + setup roster index.
 *
 * # DEVIATION / smell: post-pass wrap, not config-before-board
 *
 * Honest owner would be [Player] / board-players deser, but that runs before [MatchConfig]
 * exists on the graph ([MatchState] declares `board` before `config`). Context-attribute
 * stash + force config-first field order both lie about ownership. Instead: board deser
 * builds placeholder profiles; this wrap runs once the full bean exists and fills from
 * catalog. Wired via [ValueDeserializerModifier] + [DelegatingDeserializer] so we wrap
 * the stock bean deser (forwards `resolve` / contextualization; no `@JsonDeserialize` on
 * [MatchState] that would replace it).
 */
class MatchStatePlayerProfileInflatingDeserializer(
    delegatee: ValueDeserializer<*>,
) : DelegatingDeserializer(delegatee) {
    override fun newDelegatingInstance(newDelegatee: ValueDeserializer<*>): ValueDeserializer<*> =
        MatchStatePlayerProfileInflatingDeserializer(newDelegatee)

    override fun deserialize(p: JsonParser, ctxt: DeserializationContext): Any =
        inflatePlayerProfiles(super.deserialize(p, ctxt) as MatchState)
}

/** Module hook: wrap only [MatchState]'s bean deserializer. */
object MatchStatePlayerProfileInflationModifier : ValueDeserializerModifier() {
    override fun modifyDeserializer(
        config: DeserializationConfig,
        beanDescRef: BeanDescription.Supplier,
        deserializer: ValueDeserializer<*>,
    ): ValueDeserializer<*> {
        if (beanDescRef.get().beanClass != MatchState::class.java) return deserializer
        return MatchStatePlayerProfileInflatingDeserializer(deserializer)
    }
}

internal fun inflatePlayerProfiles(state: MatchState): MatchState {
    val players = state.board.players.mapValues { (_, player) -> player.withCatalogProfile(state.config) }
    return state.copy(board = state.board.copy(players = players))
}

private fun Player.withCatalogProfile(config: MatchConfig): Player {
    val teamId = when (team) {
        TeamSide.HOME -> config.homeTeamId
        TeamSide.AWAY -> config.awayTeamId
    }
    val roster = TeamCatalog.team(teamId).roster
    val index = setupRosterIndex(id, team)
    require(index in roster.indices) {
        "Player ${id.value} roster index $index out of range for ${teamId.value} (size ${roster.size})"
    }
    return copy(profile = roster[index])
}
