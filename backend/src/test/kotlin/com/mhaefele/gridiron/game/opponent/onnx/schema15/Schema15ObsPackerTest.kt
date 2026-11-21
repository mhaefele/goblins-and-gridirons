package com.mhaefele.gridiron.game.opponent.onnx.schema15

/** SCHEMA15_DELETE — delete this test with the schema15 package (see Schema15Delete; grep SCHEMA15_DELETE). */

import com.mhaefele.gridiron.api.ai.dto.AiObsLayout
import com.mhaefele.gridiron.api.ai.dto.AiTeamRel
import com.mhaefele.gridiron.api.ai.dto.nested.AiCellObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiCellPlayerObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiChallengeSlotObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiHeldCheckObs
import com.mhaefele.gridiron.api.ai.dto.nested.AiNestedObsDto
import com.mhaefele.gridiron.api.ai.dto.nested.AiPlayerAffordance
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.shared.TurnPhase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class Schema15ObsPackerTest {
    @Test
    fun `pack length matches frozen schema-15 OBSERVATION_VECTOR_LENGTH`() {
        val packed = Schema15ObsPacker.pack(emptyObs())
        assertThat(packed).hasSize(3922)
        assertThat(packed).hasSize(Schema15Layout.OBSERVATION_VECTOR_LENGTH)
        assertThat(Schema15Layout.OBSERVATION_VECTOR_LENGTH).isNotEqualTo(AiObsLayout.OBSERVATION_VECTOR_LENGTH)
    }

    @Test
    fun `pack scalars then challenges — no live Markov prefix`() {
        val packed = Schema15ObsPacker.pack(
            emptyObs().copy(
                turnNumber = 3,
                phase = TurnPhase.PLAYER_ACTION,
                actionsRemaining = 2,
                scoreUs = 4,
                scoreThem = 1,
                heldBallAtActionWindowOpen = true,
                turnActionLog = emptyList(),
            ),
        )
        assertThat(packed[0]).isEqualTo(3f)
        assertThat(packed[1]).isEqualTo(TurnPhase.PLAYER_ACTION.ordinal.toFloat())
        assertThat(packed[2]).isEqualTo(2f)
        assertThat(packed[3]).isEqualTo(4f)
        assertThat(packed[4]).isEqualTo(1f)
        // After scalars, first challenge condition (null → SENTINEL) — not heldBall / turn log.
        assertThat(packed[Schema15Layout.SCALAR_COUNT]).isEqualTo(Schema15Layout.SENTINEL.toFloat())
    }

    @Test
    fun `pack remaps live 0-based reach bbox to schema-15 1-based`() {
        val player = AiCellPlayerObs(
            playerIndex = 1,
            teamRel = AiTeamRel.US,
            status = PlayerStatus.STANDING,
            turnEnded = false,
            move = 4,
            blockDice = 1,
            throwStat = 3,
            armour = 4,
            ability = null,
            canThrowTeammate = false,
            affordance = AiPlayerAffordance(
                canScoreTouchdown = true,
                reachMinX = 0,
                reachMaxX = 10,
                reachMinY = 0,
                reachMaxY = 14,
            ),
        )
        val cells = List(AiObsLayout.BOARD_SLOT_COUNT) { i ->
            if (i == 0) AiCellObs.emptyBench().copy(player = player) else AiCellObs.emptyBench()
        }
        val packed = Schema15ObsPacker.pack(emptyObs().copy(cells = cells))
        val cell0 = Schema15Layout.SCALAR_COUNT + Schema15Layout.ACTIVE_CHALLENGE_SLOTS * 2 + Schema15Layout.DECK_FIELD_COUNT + Schema15Layout.BONUS_HAND_SLOTS + Schema15Layout.HELD_CHECK_FIELD_COUNT
        // terrain, hasBall, then 10 occupant stats, then affordance bools (5), then reach (4)
        val reachMinX = cell0 + 2 + 10 + 5
        assertThat(packed[reachMinX]).isEqualTo(1f)
        assertThat(packed[reachMinX + 1]).isEqualTo(11f)
        assertThat(packed[reachMinX + 2]).isEqualTo(1f)
        assertThat(packed[reachMinX + 3]).isEqualTo(15f)
    }

    @Test
    fun `pack absent player uses unused index 0 not live SENTINEL`() {
        val packed = Schema15ObsPacker.pack(emptyObs())
        val cell0 = Schema15Layout.SCALAR_COUNT + Schema15Layout.ACTIVE_CHALLENGE_SLOTS * 2 + Schema15Layout.DECK_FIELD_COUNT + Schema15Layout.BONUS_HAND_SLOTS + Schema15Layout.HELD_CHECK_FIELD_COUNT
        assertThat(packed[cell0 + 2]).isEqualTo(Schema15Layout.UNUSED_PLAYER_INDEX.toFloat())
        assertThat(Schema15Layout.UNUSED_PLAYER_INDEX).isEqualTo(0)
    }

    private fun emptyObs(): AiNestedObsDto =
        AiNestedObsDto(
            turnNumber = 1,
            phase = TurnPhase.GAME_START,
            actionsRemaining = 0,
            scoreUs = 0,
            scoreThem = 0,
            touchdownsUs = 0,
            touchdownsThem = 0,
            challengeCardsUs = 0,
            challengeCardsThem = 0,
            pointsVictoryTurnsRemaining = null,
            emergencyReservesUs = 0,
            emergencyReservesThem = 0,
            claimsThisTurn = 0,
            oppHandSize = 0,
            modHoldTheLine = false,
            modGangUp = false,
            modAllInTackleProneAfterBlock = false,
            heldBallAtActionWindowOpen = false,
            turnActionLog = emptyList(),
            challenges = List(AiObsLayout.ACTIVE_CHALLENGE_SLOTS) { AiChallengeSlotObs(null, AiObsLayout.SENTINEL) },
            deckTopCondition = null,
            deckSize = 0,
            discardSize = 0,
            ownBonusPlay = List(AiObsLayout.BONUS_HAND_SLOTS) { null },
            heldCheck = AiHeldCheckObs.empty(),
            cells = List(AiObsLayout.BOARD_SLOT_COUNT) { AiCellObs.emptyBench() },
        )
}
