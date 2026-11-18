package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiPitchSquare
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.api.dto.response.ThrowTarget
import com.mhaefele.gridiron.model.catalog.BonusPlay
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.shared.AtomicAction
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.Path
import com.mhaefele.gridiron.shared.ThrowRange
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class AiCatalogPickOneTest {

    private val dest = AiPitchSquare(x = 2, y = 3)
    private val player = PlayerId("h1")
    private val thrower = PlayerId("h2")
    private val square = Coordinate(3, 4)

    @Test
    fun `prefers bare over bonus twin`() {
        val bare = h1(atom = AtomicAction.Run, bonus = null)
        val twin = h1(atom = AtomicAction.Run, bonus = BonusPlay.Sprint)
        val winner = AiCatalogPickOne.collapse(listOf(twin, bare)).single()
        assertThat(winner.action.requiredBonusCard).isNull()
        assertThat(winner.action.actionType.atomicAction).isEqualTo(AtomicAction.Run)
    }

    @Test
    fun `prefers Mark over Run when both bare`() {
        val run = h1(atom = AtomicAction.Run, bonus = null)
        val mark = h1(atom = AtomicAction.Mark, bonus = null)
        val winner = AiCatalogPickOne.collapse(listOf(run, mark)).single()
        assertThat(winner.action.actionType.atomicAction).isEqualTo(AtomicAction.Mark)
        assertThat(winner.action.requiredBonusCard).isNull()
    }

    @Test
    fun `among bonus twins prefers lower BonusPlay ordinal`() {
        assertThat(BonusPlay.Weave.ordinal).isLessThan(BonusPlay.Sprint.ordinal)
        val sprint = h1(atom = AtomicAction.Run, bonus = BonusPlay.Sprint)
        val weave = h1(atom = AtomicAction.Run, bonus = BonusPlay.Weave)
        val winner = AiCatalogPickOne.collapse(listOf(sprint, weave)).single()
        assertThat(winner.action.requiredBonusCard).isEqualTo(BonusPlay.Weave)
    }

    @Test
    fun `bare Run beats Mark plus Press`() {
        val run = h1(atom = AtomicAction.Run, bonus = null)
        val press = h1(atom = AtomicAction.Mark, bonus = BonusPlay.Press)
        val winner = AiCatalogPickOne.collapse(listOf(press, run)).single()
        assertThat(winner.action.actionType.atomicAction).isEqualTo(AtomicAction.Run)
        assertThat(winner.action.requiredBonusCard).isNull()
    }

    @Test
    fun `prefers Block over ThrowTeammate on occupied landing twin`() {
        // TT actor = thrown; Block by that same player onto the landing foe shares (actor, dest).
        val block = h1(atom = AtomicAction.Block, bonus = null)
        val tt = h1(atom = AtomicAction.ThrowTeammate, bonus = null)
        val winner = AiCatalogPickOne.collapse(listOf(tt, block)).single()
        assertThat(winner.action.actionType.atomicAction).isEqualTo(AtomicAction.Block)
    }

    @Test
    fun `prefers Mark over ThrowTeammate when both bare`() {
        val mark = h1(atom = AtomicAction.Mark, bonus = null)
        val tt = h1(atom = AtomicAction.ThrowTeammate, bonus = null)
        val winner = AiCatalogPickOne.collapse(listOf(tt, mark)).single()
        assertThat(winner.action.actionType.atomicAction).isEqualTo(AtomicAction.Mark)
    }

    @Test
    fun `prefers Throw over ThrowTeammate when thrown player can also throw ball`() {
        // H1 actor = thrown for TT and thrower for Throw — same player index + dest collide.
        val throwBall = h1(atom = AtomicAction.Throw, bonus = null)
        val tt = h1(atom = AtomicAction.ThrowTeammate, bonus = null)
        val winner = AiCatalogPickOne.collapse(listOf(tt, throwBall)).single()
        assertThat(winner.action.actionType.atomicAction).isEqualTo(AtomicAction.Throw)
    }

    @Test
    fun `prefers lower ReplaceChallenge slot when titles collide`() {
        // H3 indexes by challenge type; deck allows two physical cards with the same title.
        val slot2 = replace(slot = 2, catalogIndex = 50)
        val slot0 = replace(slot = 0, catalogIndex = 50)
        val winner = AiCatalogPickOne.collapse(listOf(slot2, slot0)).single()
        assertThat((winner.action as LegalAction.ReplaceChallenge).slotIndex).isEqualTo(0)
    }

    @Test
    fun `rejects unexpected twin atoms`() {
        val run = h1(atom = AtomicAction.Run, bonus = null)
        val standUp = AiLegalChoiceDto(
            action = LegalAction.StandUp(player, square),
            catalogIndex = run.catalogIndex,
            pitchActorLin = run.pitchActorLin,
            pitchDestLin = run.pitchDestLin,
        )
        assertThatThrownBy { AiCatalogPickOne.collapse(listOf(run, standUp)) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("unexpected catalog collision")
    }

    @Test
    fun `distinct dests stay distinct`() {
        val a = h1(atom = AtomicAction.Run, bonus = null, dest = AiPitchSquare(0, 0))
        val b = h1(atom = AtomicAction.Run, bonus = null, dest = AiPitchSquare(1, 0))
        assertThat(AiCatalogPickOne.collapse(listOf(a, b))).hasSize(2)
    }

    private fun h1(
        atom: AtomicAction,
        bonus: BonusPlay?,
        dest: AiPitchSquare = this.dest,
    ): AiLegalChoiceDto {
        val action = when (atom) {
            AtomicAction.Run           -> LegalAction.Run(player, Path(listOf(square)), requiredBonusCard = bonus)
            AtomicAction.Mark          -> LegalAction.Mark(player, Path(listOf(square)), requiredBonusCard = bonus)
            AtomicAction.Block         -> LegalAction.Block(player, square, blockDiceCount = 1, requiredBonusCard = bonus)
            AtomicAction.ThrowTeammate -> LegalAction.ThrowTeammate(
                playerId = player,
                throwerId = thrower,
                target = ThrowTarget(destination = square, range = ThrowRange.SHORT, obstructed = false, throwCheckNeeded = 2),
                requiredBonusCard = bonus,
            )
            AtomicAction.Throw -> LegalAction.Throw(
                playerId = player,
                target = ThrowTarget(destination = square, range = ThrowRange.SHORT, obstructed = false, throwCheckNeeded = 2),
                requiredBonusCard = bonus,
            )
            else -> error("test helper unsupported atom=$atom")
        }
        return AiLegalChoiceDto(
            action = action,
            catalogIndex = AiPolicyHeadAxes.h1CatalogIndex(
                AiPolicyHeadAxes.actorAxisIndex(1),
                AiPolicyHeadAxes.destLinearIndex(dest),
            ),
            pitchActorLin = -1,
            pitchDestLin = AiPolicyHeadAxes.destLinearIndex(dest),
        )
    }

    private fun replace(slot: Int, catalogIndex: Int): AiLegalChoiceDto =
        AiLegalChoiceDto(
            action = LegalAction.ReplaceChallenge(
                slotIndex = slot,
                claimCondition = ChallengeClaimCondition.CONNECT,
                challengeTitle = ChallengeClaimCondition.CONNECT.displayName,
            ),
            catalogIndex = catalogIndex,
            pitchActorLin = -1,
            pitchDestLin = -1,
        )
}
