package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.pending.PlayerDecisionType
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.Path
import com.mhaefele.gridiron.shared.PlayerId
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class AiPolicyHeadAssignerTest {

    private val player = PlayerId("h3")
    private val path = Path(listOf(Coordinate(3, 4), Coordinate(3, 5)))
    private val run = LegalAction.Run(playerId = player, path = path)

    @Test
    fun `H1 pending types stamp REGULAR_PLAYER_ACTION from state`() {
        for (type in listOf(
            PlayerDecisionType.REGULAR_PLAYER_ACTION,
            PlayerDecisionType.INITIAL_PLAYER_PLACEMENT,
            PlayerDecisionType.EMERGENCY_RESERVES,
        )) {
            assertThat(AiPolicyHeadAssigner.assign(listOf(run), type))
                .isEqualTo(AiPolicyHead.REGULAR_PLAYER_ACTION)
        }
    }

    @Test
    fun `Skip alone on non-H1 pending is H1e not H1`() {
        assertThat(
            AiPolicyHeadAssigner.assign(
                listOf(LegalAction.Skip(player)),
                PlayerDecisionType.RUN_CONTINUE,
            ),
        ).isEqualTo(AiPolicyHead.GEOMETRY_OR_ESCAPE)
    }

    @Test
    fun `DeclineBonus alone on offer pending is H1e`() {
        assertThat(
            AiPolicyHeadAssigner.assign(
                listOf(LegalAction.DeclineBonus),
                PlayerDecisionType.DANCE_STEP_OFFER,
            ),
        ).isEqualTo(AiPolicyHead.GEOMETRY_OR_ESCAPE)
    }

    @Test
    fun `geometry plus Skip on continue is H1e`() {
        assertThat(
            AiPolicyHeadAssigner.assign(
                listOf(run, LegalAction.Skip(player)),
                PlayerDecisionType.MARK_CONTINUE,
            ),
        ).isEqualTo(AiPolicyHead.GEOMETRY_OR_ESCAPE)
    }

    @Test
    fun `PlayBonus plus Decline on Extra Effort offer is H7`() {
        assertThat(
            AiPolicyHeadAssigner.assign(
                listOf(LegalAction.PlayExtraEffort, LegalAction.DeclineBonus),
                PlayerDecisionType.EXTRA_EFFORT_OFFER,
            ),
        ).isEqualTo(AiPolicyHead.PLAY_BONUS_OR_DECLINE)
    }

    @Test
    fun `Extra Effort after Accept is H1 via REGULAR_PLAYER_ACTION pending type`() {
        // Offer nests selecting RPA; playDecisionType becomes REGULAR_PLAYER_ACTION.
        assertThat(AiPolicyHeadAssigner.assign(listOf(run), PlayerDecisionType.REGULAR_PLAYER_ACTION))
            .isEqualTo(AiPolicyHead.REGULAR_PLAYER_ACTION)
    }

    @Test
    fun `non-H1 geometry-only menu does not fall back to H1`() {
        assertThatThrownBy { AiPolicyHeadAssigner.assign(listOf(run), PlayerDecisionType.RUN_CONTINUE) }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("no heuristic head")
    }
}
