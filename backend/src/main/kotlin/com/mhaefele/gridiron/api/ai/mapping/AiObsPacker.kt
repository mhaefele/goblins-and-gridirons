package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.internal.AiObsEncoding
import com.mhaefele.gridiron.api.ai.dto.AiObsLayout
import com.mhaefele.gridiron.api.ai.dto.nested.AiCellObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiCellPlayerObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiChallengeSlotObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiHeldCheckObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiNestedObsDto
import org.springframework.stereotype.Component

/**
 * Flattens [AiNestedObsDto] into the learning float vector (length [AiObsLayout.OBSERVATION_VECTOR_LENGTH]).
 *
 * Concat order matches `ai/gridiron_ai/model/constants.py` / Python `obs_flat_to_dict`:
 * scalars → heldBallAtActionWindowOpen → turnActionLog → challenges → deck → hand → heldCheck → cells[0..184]
 * (each cell: terrain, hasBall, pitchX, pitchY, distToBall, then occupant or SENTINEL block).
 *
 * Menu-summary [com.mhaefele.gridiron.api.ai.dto.nested.AiPlayerAffordance] stays on the nested
 * DTO for tests / debug — it is **not** packed (schema 25).
 *
 * **Packed output is policy-only.** Do not reverse-engineer this vector for harness / eval /
 * reward / curriculum — those facts ship as JSON on
 * [com.mhaefele.gridiron.api.ai.dto.HarnessRewardSnapshotDto] and legal rows. Turn-action log
 * for humans: [com.mhaefele.gridiron.api.ai.dto.HarnessRewardSnapshotDto.turnActionLog], not
 * the packed turn-log band.
 */
@Component
class AiObsPacker {
    fun pack(obs: AiNestedObsDto): FloatArray {
        val out = FloatArray(AiObsLayout.OBSERVATION_VECTOR_LENGTH)
        var i = 0
        fun put(v: Int) {
            out[i++] = v.toFloat()
        }
        put(obs.turnNumber)
        put(AiObsEncoding.run { obs.phase.toObsCode() })
        put(obs.actionsRemaining)
        put(obs.scoreUs)
        put(obs.scoreThem)
        put(obs.touchdownsUs)
        put(obs.touchdownsThem)
        put(obs.challengeCardsUs)
        put(obs.challengeCardsThem)
        put(AiObsEncoding.run { obs.pointsVictoryTurnsRemaining.toObsCode() })
        put(obs.emergencyReservesUs)
        put(obs.emergencyReservesThem)
        put(obs.claimsThisTurn)
        put(obs.oppHandSize)
        put(AiObsEncoding.run { obs.modHoldTheLine.toObsCode() })
        put(AiObsEncoding.run { obs.modGangUp.toObsCode() })
        put(AiObsEncoding.run { obs.modAllInTackleProneAfterBlock.toObsCode() })
        check(i == AiObsLayout.SCALAR_COUNT) { "scalar pack width $i != ${AiObsLayout.SCALAR_COUNT}" }
        put(AiObsEncoding.run { obs.heldBallAtActionWindowOpen.toObsCode() })
        check(i == AiObsLayout.SCALAR_COUNT + AiObsLayout.HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT) { "heldBallAtActionWindowOpen pack width $i" }
        for (slot in obs.turnActionLog) {
            put(slot.actorIndex)
            // null verb = non-pitch “other” — still see the actor.
            put(AiObsEncoding.run { slot.verb.toObsCode() })
        }
        repeat(AiObsLayout.TURN_ACTION_LOG_SLOTS - obs.turnActionLog.size) {
            put(AiObsLayout.SENTINEL)
            put(AiObsLayout.SENTINEL)
        }
        check(i == AiObsLayout.SCALAR_COUNT + AiObsLayout.HELD_BALL_AT_ACTION_WINDOW_OPEN_COUNT + AiObsLayout.TURN_ACTION_LOG_PACK) { "turnActionLog pack end $i" }

        for (slot in obs.challenges) {
            packChallenge(slot) { put(it) }
        }
        put(AiObsEncoding.run { obs.deckTopCondition.toObsCode() })
        put(obs.deckSize)
        put(obs.discardSize)
        for (card in obs.ownBonusPlay) {
            put(AiObsEncoding.run { card.toObsCode() })
        }
        packHeldCheck(obs.heldCheck) { put(it) }
        for (cell in obs.cells) {
            packCell(cell) { put(it) }
        }
        check(i == AiObsLayout.OBSERVATION_VECTOR_LENGTH) { "packed obs length $i != ${AiObsLayout.OBSERVATION_VECTOR_LENGTH}" }
        return out
    }

    private inline fun packChallenge(slot: AiChallengeSlotObs, put: (Int) -> Unit) {
        put(AiObsEncoding.run { slot.condition.toObsCode() })
        put(slot.points)
    }

    private inline fun packHeldCheck(held: AiHeldCheckObs, put: (Int) -> Unit) {
        put(AiObsEncoding.run { held.kind.toObsCode() })
        put(AiObsEncoding.run { held.d6.toObsCode() })
        for (face in held.blockFaces) {
            put(AiObsEncoding.run { face.toObsCode() })
        }
    }

    private inline fun packCell(cell: AiCellObs, put: (Int) -> Unit) {
        put(AiObsEncoding.run { cell.terrain.toObsCode() })
        put(AiObsEncoding.run { cell.hasBall.toObsCode() })
        put(cell.pitchX)
        put(cell.pitchY)
        put(cell.distToBall)
        val player = cell.player
        if (player == null) {
            packAbsentPlayer(put)
        } else {
            packPresentPlayer(player, put)
        }
    }

    private inline fun packAbsentPlayer(put: (Int) -> Unit) {
        put(AiObsLayout.SENTINEL) // playerIndex
        put(AiObsLayout.SENTINEL) // teamRel
        put(AiObsLayout.SENTINEL) // status
        put(AiObsLayout.SENTINEL) // turnEnded
        put(AiObsLayout.SENTINEL) // move
        put(AiObsLayout.SENTINEL) // blockDice
        put(AiObsLayout.SENTINEL) // throwStat
        put(AiObsLayout.SENTINEL) // armour
        put(AiObsLayout.SENTINEL) // ability
        put(AiObsLayout.SENTINEL) // canThrowTeammate
    }

    private inline fun packPresentPlayer(player: AiCellPlayerObs, put: (Int) -> Unit) {
        put(player.playerIndex)
        put(AiObsEncoding.run { player.teamRel.toObsCode() })
        put(AiObsEncoding.run { player.status.toObsCode() })
        put(AiObsEncoding.run { player.turnEnded.toObsCode() })
        put(player.move)
        put(player.blockDice)
        put(player.throwStat)
        put(player.armour)
        put(AiObsEncoding.run { player.ability.toObsCode() })
        put(AiObsEncoding.run { player.canThrowTeammate.toObsCode() })
    }
}
