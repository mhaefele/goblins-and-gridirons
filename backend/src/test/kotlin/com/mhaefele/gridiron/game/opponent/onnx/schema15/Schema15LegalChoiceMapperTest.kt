package com.mhaefele.gridiron.game.opponent.onnx.schema15

/** SCHEMA15_DELETE — delete this test with the schema15 package (see Schema15Delete; grep SCHEMA15_DELETE). */

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.model.catalog.BonusPlay
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.Path
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

/**
 * Schema-15 legal mapping: Play* rows carry `requiredBonusCard` but must not demand AttachedBonus
 * sugar; only expandFromHand geometry twins use the frozen 0..4 indices.
 */
class Schema15LegalChoiceMapperTest : BaseApiTest() {
    @Autowired
    private lateinit var mapper: Schema15LegalChoiceMapper

    private val pid = PlayerId("h0")
    private val path = Path(listOf(Coordinate(5, 5), Coordinate(5, 6)))

    @Test
    fun `PlayGangUp maps without AttachedBonus sugar`() {
        val choices = mapper.toLegalChoices(listOf(LegalAction.PlayGangUp, LegalAction.DeclineBonus), TeamSide.HOME)
        assertThat(choices.map { it.kind }).containsExactlyInAnyOrder(Schema15LegalKind.playGangUp, Schema15LegalKind.declineOffer)
        assertThat(choices.single { it.kind == Schema15LegalKind.playGangUp }.sugarFactors.filterIsInstance<Schema15Factor.AttachedBonus>()).isEmpty()
    }

    @Test
    fun `every PlayBonusCard maps without throwing`() {
        val plays = listOf(
            LegalAction.PlayGangUp,
            LegalAction.PlayHoldTheLine,
            LegalAction.PlayExtraEffort,
            LegalAction.PlayStickClose,
            LegalAction.PlayBackOnYourFeet,
            LegalAction.PlayFreshLegs,
            LegalAction.PlayBrace,
            LegalAction.PlayUnderdog,
            LegalAction.PlaySpikedGauntlets,
            LegalAction.PlayDeadEye,
            LegalAction.PlayHailMary,
            LegalAction.PlaySprint,
        )
        assertThatCode { mapper.toLegalChoices(plays, TeamSide.HOME) }.doesNotThrowAnyException()
        val choices = mapper.toLegalChoices(plays, TeamSide.HOME)
        assertThat(choices).hasSize(plays.size)
        assertThat(choices.flatMap { it.sugarFactors }.filterIsInstance<Schema15Factor.AttachedBonus>()).isEmpty()
    }

    @Test
    fun `Sprint geometry twin keeps AttachedBonus sugar`() {
        // expandFromHand only emits Sprint when geometry is absent from base — distinct dest.
        val plain = LegalAction.Run(pid, path)
        val sprintPath = Path(listOf(Coordinate(5, 5), Coordinate(5, 6), Coordinate(5, 7), Coordinate(5, 8)))
        val sprint = LegalAction.Run(pid, sprintPath, requiredBonusCard = BonusPlay.Sprint)
        val choices = mapper.toLegalChoices(listOf(plain, sprint), TeamSide.HOME)
        assertThat(choices).hasSize(2)
        val sugar = choices.single { it.legalActionId == sprint.id }.sugarFactors.filterIsInstance<Schema15Factor.AttachedBonus>()
        assertThat(sugar).containsExactly(Schema15Factor.AttachedBonus(0))
    }

    @Test
    fun `Momentum geometry twin is dropped — no frozen AttachedBonus index`() {
        val plain = LegalAction.Block(pid, Coordinate(6, 6), blockDiceCount = 1)
        val momentum = plain.copy(requiredBonusCard = BonusPlay.Momentum)
        val choices = mapper.toLegalChoices(listOf(plain, momentum), TeamSide.HOME)
        assertThat(choices).hasSize(1)
        assertThat(choices.single().legalActionId).isEqualTo(plain.id)
    }
}
