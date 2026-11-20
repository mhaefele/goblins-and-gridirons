package com.mhaefele.gridiron.api.ai.dto.nested

import com.mhaefele.gridiron.shared.ActionType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AiTurnActionLogSlotTest {
    @Test
    fun `pitch ActionType keeps verb`() {
        val slot = AiTurnActionLogSlot.fromTurnAction(actorIndex = 4, actionType = ActionType.RUN)
        assertThat(slot.actorIndex).isEqualTo(4)
        assertThat(slot.verb).isEqualTo(ActionType.RUN)
    }

    @Test
    fun `non-pitch ActionType keeps actor and nulls verb`() {
        val slot = AiTurnActionLogSlot.fromTurnAction(actorIndex = 7, actionType = ActionType.DECLINE)
        assertThat(slot.actorIndex).isEqualTo(7)
        assertThat(slot.verb).isNull()
    }

    @Test
    fun `claim is other — actor still present`() {
        val slot = AiTurnActionLogSlot.fromTurnAction(actorIndex = 2, actionType = ActionType.CLAIM_CHALLENGE)
        assertThat(slot.actorIndex).isEqualTo(2)
        assertThat(slot.verb).isNull()
        assertThat(AiTurnActionLogSlot.isPitchVerb(ActionType.CLAIM_CHALLENGE)).isFalse()
    }
}
