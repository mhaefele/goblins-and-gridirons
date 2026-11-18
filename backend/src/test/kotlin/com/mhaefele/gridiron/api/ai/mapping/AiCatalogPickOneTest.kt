package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiPitchSquare
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.catalog.BonusPlay
import com.mhaefele.gridiron.shared.AtomicAction
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.Path
import com.mhaefele.gridiron.shared.PlayerId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AiCatalogPickOneTest {

    private val dest = AiPitchSquare(x = 2, y = 3)
    private val player = PlayerId("h1")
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
            AtomicAction.Run  -> LegalAction.Run(player, Path(listOf(square)), requiredBonusCard = bonus)
            AtomicAction.Mark -> LegalAction.Mark(player, Path(listOf(square)), requiredBonusCard = bonus)
            else              -> error("test helper only Run/Mark")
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
}
