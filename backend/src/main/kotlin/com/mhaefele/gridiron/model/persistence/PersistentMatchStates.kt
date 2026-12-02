package com.mhaefele.gridiron.model.persistence

import com.mhaefele.gridiron.game.setupRosterIndex
import com.mhaefele.gridiron.model.CardState
import com.mhaefele.gridiron.model.MatchConfig
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.board.Ball
import com.mhaefele.gridiron.model.board.BallId
import com.mhaefele.gridiron.model.board.BlockedSquare
import com.mhaefele.gridiron.model.board.Board
import com.mhaefele.gridiron.model.board.BoardSquare
import com.mhaefele.gridiron.model.board.EndZoneSquare
import com.mhaefele.gridiron.model.board.FieldSquare
import com.mhaefele.gridiron.model.board.OutOfBoundsSquare
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.board.ReservesArea
import com.mhaefele.gridiron.model.board.TrapdoorSquare
import com.mhaefele.gridiron.model.catalog.ChallengeCardCatalog
import com.mhaefele.gridiron.model.catalog.PitchCatalog
import com.mhaefele.gridiron.model.catalog.TeamCatalog
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide

/** Kotlin boundary between [MatchState] and [PersistentMatchState]. */
object PersistentMatchStates {
    fun fromDomain(state: MatchState): PersistentMatchState =
        PersistentMatchState(
            id = state.id,
            board = state.board.toPersistent(),
            config = state.config,
            progress = state.progress,
            currentTurnState = state.currentTurnState,
            cards = state.cards.toPersistent(),
            dice = state.dice,
            lastEventId = state.lastEventId,
        )

    fun toDomain(persistent: PersistentMatchState): MatchState =
        MatchState(
            id = persistent.id,
            board = persistent.board.toDomain(persistent.config),
            config = persistent.config,
            progress = persistent.progress,
            currentTurnState = persistent.currentTurnState,
            cards = persistent.cards.toDomain(),
            dice = persistent.dice,
            lastEventId = persistent.lastEventId,
        )
}

private fun Board.toPersistent(): PersistentBoard {
    val playerAt = squares.values.mapNotNull { sq -> sq.playerId?.let { it to sq.coordinate } }.toMap()
    val looseBallAt = squares.values.mapNotNull { sq -> sq.looseBallId?.let { it to sq.coordinate } }.toMap()
    return PersistentBoard(
        players = players.values.sortedBy { it.id.value }.map { player ->
            PersistentPlayer(
                id = player.id,
                team = player.team,
                status = player.status,
                heldBallId = player.heldBallId,
                coordinate = playerAt[player.id],
            )
        },
        balls = balls.values.sortedBy { it.id.value }.map { ball ->
            PersistentBall(id = ball.id, coordinate = looseBallAt[ball.id])
        },
    )
}

private fun PersistentBoard.toDomain(config: MatchConfig): Board {
    val domainPlayers = players.associate { row -> row.id to row.toDomain(config) }
    val domainBalls = balls.associate { row -> row.id to Ball(row.id) }
    var squares = PitchCatalog.definition(config.pitchDefinitionId).emptyBoard().squares
    for (row in players) {
        when (row.status) {
            PlayerStatus.RESERVES -> require(row.coordinate == null) {
                "Reserves player ${row.id.value} must not have coordinate ${row.coordinate}"
            }
            PlayerStatus.STANDING, PlayerStatus.PRONE -> {
                val coord = row.coordinate
                    ?: error("On-pitch player ${row.id.value} (${row.status}) missing coordinate")
                squares = squares.withOccupant(coord, row.id)
            }
        }
    }
    for (row in balls) {
        val coord = row.coordinate ?: continue
        squares = squares.withLooseBall(coord, row.id)
    }
    val reserves = TeamSide.entries.associateWith { side ->
        ReservesArea(
            players.filter { it.team == side && it.status == PlayerStatus.RESERVES }.map { it.id },
        )
    }
    return Board(
        squares = squares,
        reserves = reserves,
        players = domainPlayers,
        balls = domainBalls,
    )
}

private fun PersistentPlayer.toDomain(config: MatchConfig): Player {
    val teamId = when (team) {
        TeamSide.HOME -> config.homeTeamId
        TeamSide.AWAY -> config.awayTeamId
    }
    val roster = TeamCatalog.team(teamId).roster
    val index = setupRosterIndex(id, team)
    require(index in roster.indices) {
        "Player ${id.value} roster index $index out of range for ${teamId.value} (size ${roster.size})"
    }
    return Player(id, team, roster[index], status, heldBallId)
}

private fun CardState.toPersistent(): PersistentCardState =
    PersistentCardState(
        activeSlots = activeSlots.map { it?.deckIndex },
        deck = deck.map { it.deckIndex },
        discard = discard.map { it.deckIndex },
        homeHand = homeHand.map { it.deckIndex },
        awayHand = awayHand.map { it.deckIndex },
        claimsThisTurn = claimsThisTurn,
        ballsPossessedAtTurnStart = ballsPossessedAtTurnStart,
    )

private fun PersistentCardState.toDomain(): CardState =
    CardState(
        activeSlots = activeSlots.map { it?.let(ChallengeCardCatalog::card) },
        deck = deck.map(ChallengeCardCatalog::card),
        discard = discard.map(ChallengeCardCatalog::card),
        homeHand = homeHand.map(ChallengeCardCatalog::card),
        awayHand = awayHand.map(ChallengeCardCatalog::card),
        claimsThisTurn = claimsThisTurn,
        ballsPossessedAtTurnStart = ballsPossessedAtTurnStart,
    )

private fun Map<Coordinate, BoardSquare>.withOccupant(coord: Coordinate, playerId: PlayerId): Map<Coordinate, BoardSquare> {
    val base = this[coord] ?: error("Player $playerId coordinate $coord is not on the pitch")
    return this + (coord to base.withPlayer(playerId))
}

private fun Map<Coordinate, BoardSquare>.withLooseBall(coord: Coordinate, ballId: BallId): Map<Coordinate, BoardSquare> {
    val base = this[coord] ?: error("Ball $ballId coordinate $coord is not on the pitch")
    return this + (coord to base.withBall(ballId))
}

private fun BoardSquare.withPlayer(playerId: PlayerId): BoardSquare = when (this) {
    is FieldSquare       -> copy(playerId = playerId)
    is EndZoneSquare     -> copy(playerId = playerId)
    is BlockedSquare     -> copy(playerId = playerId)
    is TrapdoorSquare    -> copy(playerId = playerId)
    is OutOfBoundsSquare -> error("Cannot place player on out-of-bounds square $coordinate")
}

private fun BoardSquare.withBall(ballId: BallId): BoardSquare = when (this) {
    is FieldSquare       -> copy(looseBallId = ballId)
    is EndZoneSquare     -> copy(looseBallId = ballId)
    is BlockedSquare     -> copy(looseBallId = ballId)
    is TrapdoorSquare    -> copy(looseBallId = ballId)
    is OutOfBoundsSquare -> error("Cannot place ball on out-of-bounds square $coordinate")
}
