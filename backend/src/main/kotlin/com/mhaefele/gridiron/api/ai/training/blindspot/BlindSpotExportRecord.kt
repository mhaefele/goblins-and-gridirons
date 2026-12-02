package com.mhaefele.gridiron.api.ai.training.blindspot

import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.model.persistence.PersistentMatchState
import com.mhaefele.gridiron.shared.LegalActionId

/**
 * One JSONL line from BlindSpotArena: divergence board + seeded dice + advisor soft-mask chain.
 *
 * **Runtime** (enough to open an exposure episode):
 * - deserialize [state] → [com.mhaefele.gridiron.model.persistence.PersistentMatchStates.toDomain]
 * - `domain.copy(dice = MatchDiceScript.fromSeed(diceSeed))`
 * - soft-mask the head of [softMaskActionIds]; playing it drops the head
 *
 * Trainer seat is domain `actingSeat()` at the split — not stored again.
 * Advisor's opening pick is [softMaskActionIds].first() — not duplicated.
 *
 * **[meta]** is dump provenance / filter labels only (not required to play the line).
 */
data class BlindSpotExportRecord(
    /**
     * Match at the model≠advisor split (often mid-turn). Dice queues are not persisted —
     * rebuild from [diceSeed].
     */
    val state: PersistentMatchState,
    /** Seed for [com.mhaefele.gridiron.model.MatchDiceScript.fromSeed]. */
    val diceSeed: Long,
    /**
     * Advisor own-turn [LegalActionId]s from the split, capped — soft-mask while on-path.
     * Index 0 is the advisor pick that disagreed with the model.
     */
    val softMaskActionIds: List<LegalActionId>,
    val meta: BlindSpotExportMeta,
)

/**
 * Why this line was captured / how to filter the bank — not needed to soft-mask or reseed.
 */
data class BlindSpotExportMeta(
    val tags: List<BlindSpotTag>,
    /** Challenge titles advisor banked (us) that the model fork did not. */
    val missedClaims: List<ChallengeClaimCondition> = emptyList(),
    /** Challenge titles they banked more on the model fork than the advisor fork. */
    val leftOpenClaims: List<ChallengeClaimCondition> = emptyList(),
    /** Arena series game index (0-based). */
    val gameIndex: Int,
    /**
     * 1-based count of model≠advisor disagreements so far in this live turn
     * (not budgeted-action index — only forks where the two policies disagreed).
     */
    val disagreementOrdinalInTurn: Int,
    /** Model's wrong pick at the split (advisor pick = runtime softMaskActionIds.first()). */
    val modelActionId: LegalActionId,
)
