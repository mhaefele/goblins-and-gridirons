package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.model.catalog.BonusPlay
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition

/**
 * One challenge card claimed this submit for the perspective seat (“us”).
 *
 * [bonusPlay] is seat-private — only safe on [AiScoringDeltaDto.challengeClaimsUs].
 * Resolved from the pre-submit tableau slot
 * ([com.mhaefele.gridiron.game.action.dto.DomainEvent.ChallengeCardClaimed.slotIndex]),
 * not from the event payload (bonus stays off the shared event stream).
 */
data class AiOwnChallengeClaimDto(
    val challenge: ChallengeClaimCondition,
    val bonusPlay: BonusPlay,
)

/**
 * Scoring outcomes of one AI submit, from **forSeat**’s perspective (“us” / “them”).
 *
 * Harness reward / metrics only — not packed into the obs vector. Lists are **this submit’s
 * diffs** (usually empty or one row), not full hand / career totals (those live on
 * [AiNestedObsDto] / [HarnessRewardSnapshotDto]).
 *
 * [challengeClaimsUs] includes [BonusPlay] (own hand). [challengeClaimsThem] is challenge
 * only — opponent bonus reverses stay hidden. [bonusPlaysUs] / [bonusPlaysThem] are bonuses
 * played (public; net of BonusReturned); EOT trim is not a play.
 * [bonusHandDeltaUs] / [bonusHandDeltaThem] = claims − plays for that side (Python should not
 * re-derive). Clean Sweep bonus points are not a claim.
 */
data class AiScoringDeltaDto(
    val touchdownsUs: Int = 0,
    val touchdownsThem: Int = 0,
    val challengeClaimsUs: List<AiOwnChallengeClaimDto> = emptyList(),
    val challengeClaimsThem: List<ChallengeClaimCondition> = emptyList(),
    val bonusPlaysUs: List<BonusPlay> = emptyList(),
    val bonusPlaysThem: List<BonusPlay> = emptyList(),
    val bonusHandDeltaUs: Int = 0,
    val bonusHandDeltaThem: Int = 0,
) {
    init {
        require(touchdownsUs >= 0) { "touchdownsUs cannot be negative" }
        require(touchdownsThem >= 0) { "touchdownsThem cannot be negative" }
        require(bonusHandDeltaUs == challengeClaimsUs.size - bonusPlaysUs.size) { "bonusHandDeltaUs $bonusHandDeltaUs != claims ${challengeClaimsUs.size} - plays ${bonusPlaysUs.size}" }
        require(bonusHandDeltaThem == challengeClaimsThem.size - bonusPlaysThem.size) { "bonusHandDeltaThem $bonusHandDeltaThem != claims ${challengeClaimsThem.size} - plays ${bonusPlaysThem.size}" }
    }
}
