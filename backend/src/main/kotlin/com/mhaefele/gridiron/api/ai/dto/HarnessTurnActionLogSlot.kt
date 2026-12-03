package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.shared.ActionType

/**
 * One row of [HarnessRewardSnapshotDto.turnActionLog] — harness JSON only.
 *
 * Same facts as packed [com.mhaefele.gridiron.api.ai.dto.nested.AiTurnActionLogSlot]
 * (actor + pitch verb). **Read this list** for eval / curriculum / debug. Do **not**
 * unpack policy `obs` for the turn log.
 *
 * [verb] is a Jackson enum **name** (not an ordinal) — harness stays human-readable.
 */
data class HarnessTurnActionLogSlot(
    /** Roster playerIndex `1 .. MAX_PLAYERS_PER_TEAM` (same as packed turn log). */
    val actorIndex: Int,
    /** Pitch [ActionType], or `null` when the engine logged a non-pitch / menu atom. */
    val verb: ActionType?,
)
