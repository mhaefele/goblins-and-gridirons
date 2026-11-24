package com.mhaefele.gridiron.api.ai

import com.mhaefele.gridiron.model.CardState
import com.mhaefele.gridiron.model.recordChallengeCardClaim
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.support.matchState
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ScoringDeltaTest {
    @Test
    fun `scoringDelta names challenge titles gained in hand`() {
        val dealt = CardState.dealInCatalogOrder()
        val claimed = dealt.deck.first()
        val beforeCards = dealt.copy(deck = dealt.deck.drop(1))
        val before = matchState(cards = beforeCards)
        val after = before.copy(
            cards = beforeCards.copy(homeHand = listOf(claimed)),
            progress = before.progress.recordChallengeCardClaim(TeamSide.HOME, claimed.challenge.points),
        )

        val delta = scoringDelta(before, after, TeamSide.HOME)

        assertThat(delta.challengeCardsUs).isEqualTo(1)
        assertThat(delta.challengeClaimsUs).containsExactly(claimed.challenge.displayName)
        assertThat(delta.challengeClaimsThem).isEmpty()
    }

    @Test
    fun `scoringDelta is empty when hand unchanged`() {
        val state = matchState()
        val delta = scoringDelta(state, state, TeamSide.HOME)
        assertThat(delta.challengeCardsUs).isEqualTo(0)
        assertThat(delta.challengeClaimsUs).isEmpty()
    }
}
