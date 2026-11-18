package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.model.pending.PlayerDecisionType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AiPolicyHeadPendingMapTest {

    @Test
    fun `draft map is non-empty and H1 set matches assigner`() {
        assertThat(AiPolicyHeadPendingMap.EXPECTED).isNotEmpty
        assertThat(AiPolicyHeadPendingMap.H1_PENDING_TYPES).containsExactlyInAnyOrder(
            PlayerDecisionType.REGULAR_PLAYER_ACTION,
            PlayerDecisionType.INITIAL_PLAYER_PLACEMENT,
            PlayerDecisionType.EMERGENCY_RESERVES,
        )
        assertThat(AiPolicyHeadPendingMap.EXPECTED.map { it.head }.toSet())
            .contains(
                AiPolicyHead.REGULAR_PLAYER_ACTION,
                AiPolicyHead.GEOMETRY_OR_ESCAPE,
                AiPolicyHead.PLAY_BONUS_OR_DECLINE,
                AiPolicyHead.CLAIM_CHALLENGE,
                AiPolicyHead.REPLACE_CHALLENGE,
                AiPolicyHead.KEEP_OR_REROLL,
                AiPolicyHead.DO_OVER_OR_DECLINE,
                AiPolicyHead.BLOCK_FACE_ORDER,
                AiPolicyHead.BALL_GUARD,
            )
    }
}
