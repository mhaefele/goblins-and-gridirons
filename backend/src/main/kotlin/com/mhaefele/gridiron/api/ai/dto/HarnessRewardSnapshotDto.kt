package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.shared.Coordinate

/**
 * Harness-only reward / metrics snapshot — JSON on the wire, never concatenated into policy [obs].
 *
 * Board facts: [players] (who / where / status) + [ballCoordinate] (where the ball is). Legal rows stay
 * [LegalAction] + curriculum flags — join by `playerId` / absolute coords.
 *
 * Mid-turn claim history: [turnActionLog] (same facts as the packed turn-action log). Eval and
 * curriculum must use **this JSON** — do **not** reverse-engineer packed policy `obs` for it.
 *
 * Active tableau: [activeChallenges] (harness additive — no pack bump). Same for eval `cards=` lines.
 */
data class HarnessRewardSnapshotDto(
    val turnNumber: Int,
    val scoreUs: Int,
    val scoreThem: Int,
    val touchdownsUs: Int,
    val touchdownsThem: Int,
    val challengeCardsUs: Int,
    val challengeCardsThem: Int,
    /** Own bonus-play hand size (secret contents stay on policy obs only). */
    val bonusHandUs: Int,
    /** Every roster player still in the match (pitch + dugout). */
    val players: List<HarnessPlayerDto>,
    /**
     * Absolute square of the **one** in-play ball (held or loose). Null when no ball is
     * on a playable square (e.g. removed after a TD). Mapper fails if multiple on-pitch
     * ball locations exist. Carrier = player whose [HarnessPlayerDto.coordinate] matches.
     */
    val ballCoordinate: Coordinate? = null,
    /**
     * Ordered actions already on this coach turn (live rows only). Includes scripted-prefix
     * spends before the learner seat — empty when the turn log is still empty.
     */
    val turnActionLog: List<HarnessTurnActionLogSlot> = emptyList(),
    /**
     * Public challenge tableau in slot order ([AiObsLayout.ACTIVE_CHALLENGE_SLOTS]).
     * Empty slots are JSON objects with null title/points — not omitted.
     */
    val activeChallenges: List<HarnessActiveChallengeSlotDto> = List(AiObsLayout.ACTIVE_CHALLENGE_SLOTS) {
        HarnessActiveChallengeSlotDto()
    },
) {
    init {
        require(players.size <= AiObsLayout.MAX_PLAYERS_PER_TEAM * 2) { "players size ${players.size} exceeds 2×${AiObsLayout.MAX_PLAYERS_PER_TEAM}" }
        val ids = players.map { it.playerId }.toSet()
        require(ids.size == players.size) { "duplicate playerId in harness players" }
        require(turnActionLog.size <= AiObsLayout.TURN_ACTION_LOG_SLOTS) {
            "turnActionLog size ${turnActionLog.size} > ${AiObsLayout.TURN_ACTION_LOG_SLOTS}"
        }
        require(activeChallenges.size == AiObsLayout.ACTIVE_CHALLENGE_SLOTS) {
            "activeChallenges size ${activeChallenges.size} != ${AiObsLayout.ACTIVE_CHALLENGE_SLOTS}"
        }
    }
}

/** One public active-challenge slot for harness eval dumps (title + points). */
data class HarnessActiveChallengeSlotDto(
    val challengeTitle: String? = null,
    val points: Int? = null,
) {
    init {
        require((challengeTitle == null) == (points == null)) {
            "challengeTitle and points must both be set or both null"
        }
        if (challengeTitle != null) {
            require(challengeTitle.isNotBlank()) { "challengeTitle blank" }
            require(points != null && points > 0) { "points must be > 0 when title set" }
        }
    }
}

/**
 * One harness player — absolute geometry + perspective [teamRel] + [status].
 *
 * [coordinate] null = dugout ([status] [PlayerStatus.RESERVES]). Ball possession is
 * [HarnessRewardSnapshotDto.ballCoordinate], not here. [status] lets reward shaping credit
 * knock-downs (STANDING→PRONE) separately from send-offs (→RESERVES).
 */
data class HarnessPlayerDto(
    val playerId: String,
    val playerIndex: Int,
    val teamRel: AiTeamRel,
    val coordinate: Coordinate?,
    val status: PlayerStatus,
) {
    init {
        require(playerId.isNotBlank()) { "playerId blank" }
        require(playerIndex in 1..AiObsLayout.MAX_PLAYERS_PER_TEAM) { "playerIndex=$playerIndex out of range 1..${AiObsLayout.MAX_PLAYERS_PER_TEAM}" }
        require((coordinate == null) == (status == PlayerStatus.RESERVES)) {
            "coordinate null iff RESERVES (playerId=$playerId status=$status)"
        }
    }
}
