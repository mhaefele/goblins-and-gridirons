package com.mhaefele.gridiron.model.persistence

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonInclude
import com.mhaefele.gridiron.model.MatchConfig
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.model.MatchProgress
import com.mhaefele.gridiron.model.TurnState
import com.mhaefele.gridiron.model.board.BallId
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.MatchId
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide

/**
 * General-purpose **persisted** match wire shape — **not** the runtime domain graph.
 *
 * Owned here so any caller (BlindSpot JSONL, future save/load, …) shares one catalog-compressed
 * snapshot. Convert at the boundary with [PersistentMatchStates.fromDomain] /
 * [PersistentMatchStates.toDomain]. Board/cards are compressed (coords on players/balls, catalog
 * indexes); [config] / [progress] / [currentTurnState] / etc. reuse domain value types that
 * already serialize cleanly.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PersistentMatchState(
    val id: MatchId,
    val board: PersistentBoard,
    val config: MatchConfig,
    val progress: MatchProgress,
    val currentTurnState: TurnState,
    val cards: PersistentCardState,
    val dice: MatchDiceScript? = null,
    val lastEventId: Int = 0,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PersistentBoard(
    /**
     * Players without catalog profile. On-pitch rows carry [PersistentPlayer.coordinate];
     * dugouts are rebuilt from [PlayerStatus.RESERVES] / null coordinate.
     */
    val players: List<PersistentPlayer>,
    /** Balls in the match; loose balls carry [PersistentBall.coordinate], held balls omit it. */
    val balls: List<PersistentBall>,
)

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PersistentPlayer(
    val id: PlayerId,
    val team: TeamSide,
    val status: PlayerStatus,
    val heldBallId: BallId? = null,
    /** Pitch cell when standing/prone; omitted in reserves. */
    val coordinate: Coordinate? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
data class PersistentBall(
    val id: BallId,
    /** Pitch cell when loose; omitted when held (see [PersistentPlayer.heldBallId]). */
    val coordinate: Coordinate? = null,
)

/**
 * Challenge piles as catalog [com.mhaefele.gridiron.model.catalog.ChallengeCardDefinition.deckIndex]
 * ints (1–26). Slot holes are JSON `null`.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class PersistentCardState(
    val activeSlots: List<Int?>,
    val deck: List<Int>,
    val discard: List<Int> = emptyList(),
    val homeHand: List<Int> = emptyList(),
    val awayHand: List<Int> = emptyList(),
    val claimsThisTurn: Int = 0,
    val ballsPossessedAtTurnStart: Set<BallId> = emptySet(),
)
