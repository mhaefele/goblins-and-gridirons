package com.mhaefele.gridiron.api.ai

import com.mhaefele.gridiron.game.action.dto.DomainEvent
import com.mhaefele.gridiron.model.CardState
import com.mhaefele.gridiron.model.catalog.BonusPlay
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.model.recordChallengeCardClaim
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.support.matchState
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ScoringDeltaTest {
    @Test
    fun `scoringDelta resolves own challenge and bonus from before tableau slot`() {
        val dealt = CardState.dealInCatalogOrder()
        val claimed = dealt.activeSlots[0]!!
        val before = matchState(cards = dealt)
        val afterSlots = dealt.activeSlots.toMutableList().also { it[0] = null }
        val after = before.copy(
            cards = dealt.copy(activeSlots = afterSlots, homeHand = listOf(claimed)),
            progress = before.progress.recordChallengeCardClaim(TeamSide.HOME, claimed.challenge.points),
        )
        val events = listOf(claimEvent(TeamSide.HOME, slotIndex = 0, condition = claimed.challenge))

        val delta = scoringDelta(before, after, TeamSide.HOME, events)

        assertThat(delta.challengeClaimsUs).hasSize(1)
        assertThat(delta.challengeClaimsUs.single().challenge).isEqualTo(claimed.challenge)
        assertThat(delta.challengeClaimsUs.single().bonusPlay).isEqualTo(claimed.bonusPlay)
        assertThat(delta.challengeClaimsThem).isEmpty()
        assertThat(delta.bonusPlaysUs).isEmpty()
        assertThat(delta.bonusHandDeltaUs).isEqualTo(1)
        assertThat(delta.bonusHandDeltaThem).isEqualTo(0)
    }

    @Test
    fun `scoringDelta names them claim without bonus`() {
        val dealt = CardState.dealInCatalogOrder()
        val claimed = dealt.activeSlots[1]!!
        val before = matchState(cards = dealt)
        val afterSlots = dealt.activeSlots.toMutableList().also { it[1] = null }
        val after = before.copy(
            cards = dealt.copy(activeSlots = afterSlots, awayHand = listOf(claimed)),
            progress = before.progress.recordChallengeCardClaim(TeamSide.AWAY, claimed.challenge.points),
        )
        val events = listOf(claimEvent(TeamSide.AWAY, slotIndex = 1, condition = claimed.challenge))

        val delta = scoringDelta(before, after, TeamSide.HOME, events)

        assertThat(delta.challengeClaimsUs).isEmpty()
        assertThat(delta.challengeClaimsThem).containsExactly(claimed.challenge)
        assertThat(delta.bonusPlaysUs).isEmpty()
        assertThat(delta.bonusHandDeltaUs).isEqualTo(0)
        assertThat(delta.bonusHandDeltaThem).isEqualTo(1)
    }

    @Test
    fun `scoringDelta lists bonus plays for both seats net of return`() {
        val state = matchState()
        val events = listOf(
            DomainEvent.BonusPlayed(team = TeamSide.HOME, bonusPlay = BonusPlay.Sprint),
            DomainEvent.BonusReturned(team = TeamSide.HOME, bonusPlay = BonusPlay.Sprint),
            DomainEvent.BonusPlayed(team = TeamSide.HOME, bonusPlay = BonusPlay.Brace),
            DomainEvent.BonusPlayed(team = TeamSide.AWAY, bonusPlay = BonusPlay.Underdog),
        )

        val delta = scoringDelta(state, state, TeamSide.HOME, events)

        assertThat(delta.bonusPlaysUs).containsExactly(BonusPlay.Brace)
        assertThat(delta.bonusPlaysThem).containsExactly(BonusPlay.Underdog)
        assertThat(delta.bonusHandDeltaUs).isEqualTo(-1)
        assertThat(delta.bonusHandDeltaThem).isEqualTo(-1)
    }

    @Test
    fun `scoringDelta is empty when unchanged`() {
        val state = matchState()
        val delta = scoringDelta(state, state, TeamSide.HOME, emptyList())
        assertThat(delta.challengeClaimsUs).isEmpty()
        assertThat(delta.challengeClaimsThem).isEmpty()
        assertThat(delta.bonusPlaysUs).isEmpty()
        assertThat(delta.bonusPlaysThem).isEmpty()
        assertThat(delta.bonusHandDeltaUs).isEqualTo(0)
        assertThat(delta.bonusHandDeltaThem).isEqualTo(0)
    }

    private fun claimEvent(team: TeamSide, slotIndex: Int, condition: ChallengeClaimCondition) =
        DomainEvent.ChallengeCardClaimed(
            team = team,
            slotIndex = slotIndex,
            claimCondition = condition,
            challengeTitle = condition.displayName,
            pointsAwarded = condition.points,
            homeScore = condition.points,
            awayScore = 0,
            claimsThisTurn = 1,
        )
}
