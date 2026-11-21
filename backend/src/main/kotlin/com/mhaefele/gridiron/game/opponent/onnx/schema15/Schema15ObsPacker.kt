package com.mhaefele.gridiron.game.opponent.onnx.schema15

/** SCHEMA15_DELETE — delete this file with the schema15 package (see Schema15Delete; grep SCHEMA15_DELETE). */

import com.mhaefele.gridiron.api.ai.dto.internal.AiObsEncoding
import com.mhaefele.gridiron.api.ai.dto.nested.AiCellObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiCellPlayerObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiChallengeSlotObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiHeldCheckObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiNestedObsDto
import com.mhaefele.gridiron.api.ai.dto.nested.AiPlayerAffordance

/**
 * Flattens live [AiNestedObsDto] into the **frozen schema-15** float vector
 * ([Schema15Layout.OBSERVATION_VECTOR_LENGTH] = 3922) for classpath product ONNX.
 *
 * ## Why not [com.mhaefele.gridiron.api.ai.mapping.AiObsPacker]
 *
 * Live pack is the learning contract (schema 27, length 2825): turn-action log, held-ball-at-window,
 * slim cells (no affordance / reach channels), SENTINEL absent-player pads, 0-based reach on the
 * nested DTO. Classpath ONNX graphs bake the schema-15 channel order and width — feeding live
 * floats would fail the input dim check (or silently misalign every channel if we only lied about
 * length). The honest owner cannot emit two wire contracts from one packer without forking the
 * learning schema; this sandbox is that fork (same pattern as [Schema15LegalChoiceMapper]).
 *
 * ## What lies
 *
 * - Nested DTO still carries [AiPlayerAffordance] for tests/debug even though live pack drops it —
 *   we pack those channels again for ONNX.
 * - Live reach bbox is 0-based (schema 22+); schema-15 models saw 1-based — [schema15ReachCoord]
 *   adds 1 on present coords.
 * - Absent player pads use [Schema15Layout.UNUSED_PLAYER_INDEX] (0) and zeroed enum slots, not
 *   live all-[Schema15Layout.SENTINEL].
 * - Held D6 absent → `0` (schema-15), not SENTINEL.
 * - Live Markov fields ([AiNestedObsDto.heldBallAtActionWindowOpen], [AiNestedObsDto.turnActionLog])
 *   are **ignored** — they did not exist on the schema-15 wire.
 */
object Schema15ObsPacker {
    fun pack(obs: AiNestedObsDto): FloatArray {
        val out = FloatArray(Schema15Layout.OBSERVATION_VECTOR_LENGTH)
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
        check(i == Schema15Layout.SCALAR_COUNT) { "schema-15 scalar pack width $i != ${Schema15Layout.SCALAR_COUNT}" }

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
        check(i == Schema15Layout.OBSERVATION_VECTOR_LENGTH) { "schema-15 packed obs length $i != ${Schema15Layout.OBSERVATION_VECTOR_LENGTH}" }
        return out
    }

    private inline fun packChallenge(slot: AiChallengeSlotObs, put: (Int) -> Unit) {
        put(AiObsEncoding.run { slot.condition.toObsCode() })
        put(slot.points)
    }

    private inline fun packHeldCheck(held: AiHeldCheckObs, put: (Int) -> Unit) {
        put(AiObsEncoding.run { held.kind.toObsCode() })
        put(held.d6 ?: 0)
        for (face in held.blockFaces) {
            put(AiObsEncoding.run { face.toObsCode() })
        }
    }

    private inline fun packCell(cell: AiCellObs, put: (Int) -> Unit) {
        put(AiObsEncoding.run { cell.terrain.toObsCode() })
        put(AiObsEncoding.run { cell.hasBall.toObsCode() })
        val player = cell.player
        if (player == null) {
            packAbsentPlayer(put)
        } else {
            packPresentPlayer(player, put)
        }
    }

    private inline fun packAbsentPlayer(put: (Int) -> Unit) {
        put(Schema15Layout.UNUSED_PLAYER_INDEX)
        put(0) // teamRel
        put(0) // status
        put(Schema15Layout.SENTINEL) // turnEnded
        put(Schema15Layout.SENTINEL) // move
        put(Schema15Layout.SENTINEL) // blockDice
        put(Schema15Layout.SENTINEL) // throwStat
        put(Schema15Layout.SENTINEL) // armour
        put(0) // ability
        put(Schema15Layout.SENTINEL) // canThrowTeammate
        packAbsentAffordance(put)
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
        packAffordance(player.affordance, put)
    }

    private inline fun packAffordance(affordance: AiPlayerAffordance, put: (Int) -> Unit) {
        put(AiObsEncoding.run { affordance.canScoreTouchdown.toObsCode() })
        put(AiObsEncoding.run { affordance.mightClaimChallenge.toObsCode() })
        put(AiObsEncoding.run { affordance.certainClaimChallenge.toObsCode() })
        put(AiObsEncoding.run { affordance.canReachBallSquare.toObsCode() })
        put(AiObsEncoding.run { affordance.canPickupBall.toObsCode() })
        put(schema15ReachCoord(affordance.reachMinX))
        put(schema15ReachCoord(affordance.reachMaxX))
        put(schema15ReachCoord(affordance.reachMinY))
        put(schema15ReachCoord(affordance.reachMaxY))
    }

    private inline fun packAbsentAffordance(put: (Int) -> Unit) {
        put(Schema15Layout.SENTINEL) // canScoreTouchdown
        put(Schema15Layout.SENTINEL) // mightClaimChallenge
        put(Schema15Layout.SENTINEL) // certainClaimChallenge
        put(Schema15Layout.SENTINEL) // canReachBallSquare
        put(Schema15Layout.SENTINEL) // canPickupBall
        put(Schema15Layout.SENTINEL) // reachMinX
        put(Schema15Layout.SENTINEL) // reachMaxX
        put(Schema15Layout.SENTINEL) // reachMinY
        put(Schema15Layout.SENTINEL) // reachMaxY
    }

    /** Live nested reach is 0-based; schema-15 ONNX trained on 1-based pitch coords. */
    private fun schema15ReachCoord(live0Based: Int): Int =
        if (live0Based == Schema15Layout.SENTINEL) Schema15Layout.SENTINEL else live0Based + 1
}
