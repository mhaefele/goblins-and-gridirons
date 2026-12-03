package com.mhaefele.gridiron.api.ai.dto.nested

import com.mhaefele.gridiron.api.ai.dto.internal.AiEnumOrdinal
import com.mhaefele.gridiron.shared.ActionType

/**
 * One entry in the ordered turn-action log ([AiNestedObsDto.turnActionLog]) — **packed policy
 * obs only** (ordinal [verb] via [@AiEnumOrdinal]).
 *
 * The DTO list is **variable-length** (live rows only). [com.mhaefele.gridiron.api.ai.mapping.AiObsPacker]
 * pads to [com.mhaefele.gridiron.api.ai.dto.AiObsLayout.TURN_ACTION_LOG_SLOTS] with SENTINEL pairs.
 *
 * Every `actionsThisTurn` row is projected so we still see **who** acted. [verb] is the real
 * [ActionType] when it is a pitch spend ([isPitchVerb]); otherwise `null` (“other” — pack SENTINEL).
 * Do not drop the row for non-pitch types.
 *
 * **Do not reverse-engineer packed rows for eval / debug.** Use
 * [com.mhaefele.gridiron.api.ai.dto.HarnessRewardSnapshotDto.turnActionLog] /
 * [com.mhaefele.gridiron.api.ai.dto.HarnessTurnActionLogSlot] (JSON enum names).
 */
data class AiTurnActionLogSlot(
    /** Roster playerIndex `1 .. MAX_PLAYERS_PER_TEAM`. */
    val actorIndex: Int,
    /**
     * Pitch [ActionType], or `null` when the engine logged a non-pitch / menu atom.
     * Wire: ordinal or SENTINEL.
     */
    @get:AiEnumOrdinal
    val verb: ActionType?,
) {
    companion object {
        /** Pitch spends get a real verb ordinal; everything else → null verb (row still kept). */
        fun isPitchVerb(actionType: ActionType): Boolean =
            when (actionType) {
                ActionType.RUN,
                ActionType.MARK,
                ActionType.SIDESTEP,
                ActionType.THROW,
                ActionType.THROW_TEAMMATE,
                ActionType.BLOCK,
                ActionType.FOUL,
                ActionType.STAND_UP,
                ActionType.RESERVES,
                     -> true
                else -> false
            }

        /** Map one [com.mhaefele.gridiron.model.TurnAction] into a log slot (actor always set). */
        fun fromTurnAction(actorIndex: Int, actionType: ActionType): AiTurnActionLogSlot =
            AiTurnActionLogSlot(
                actorIndex = actorIndex,
                verb = actionType.takeIf { isPitchVerb(it) },
            )
    }
}
