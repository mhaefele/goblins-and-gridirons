package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.api.dto.response.MatchResultKind
import com.mhaefele.gridiron.shared.TeamSide

/** Harness slice of one step — rewards, episode meta, legal menu. */
data class AiHarnessStepDto(
    val actingSeat: TeamSide,
    val perspectiveSeat: TeamSide,
    val resultKind: MatchResultKind?,
    val resultWinnerRel: AiTeamRel?,
    val trainingEpisodeEnded: Boolean = false,
    val trainingOutcome: AiTrainingOutcome? = null,
    val rewards: HarnessRewardSnapshotDto,
    /**
     * Live menu family for [legalRows] (null when the menu is empty / terminal).
     * Peer of the list — not repeated on each row.
     */
    val menuFamily: AiPolicyHead? = null,
    val legalRows: List<AiLegalChoiceDto>,
) {
    init {
        if (trainingEpisodeEnded) {
            require(resultKind == null) { "trainingEpisodeEnded must not combine with match resultKind=$resultKind" }
            require(trainingOutcome != null) { "trainingEpisodeEnded requires trainingOutcome" }
        }
        // US may precede window end; loss grades only at episode close (coach window *or* match end).
        // Match-end keeps trainingEpisodeEnded=false (window-only flag) and sets resultKind instead —
        // DISTRACTED mid-window then a TD/points finish must still pack without 400.
        if (trainingOutcome == AiTrainingOutcome.THEM || trainingOutcome == AiTrainingOutcome.DISTRACTED) {
            require(trainingEpisodeEnded || resultKind != null) { "trainingOutcome=$trainingOutcome requires trainingEpisodeEnded or match resultKind" }
        }
    }

    fun isGameEnded(): Boolean = resultKind != null

    fun isEpisodeEnded(): Boolean = isGameEnded() || trainingEpisodeEnded
}
