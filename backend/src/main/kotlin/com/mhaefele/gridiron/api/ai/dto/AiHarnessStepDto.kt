package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.api.dto.response.MatchResultKind
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.shared.TeamSide

/** Harness slice of one step — rewards, episode meta, legal menu. */
data class AiHarnessStepDto(
    val actingSeat: TeamSide,
    val perspectiveSeat: TeamSide,
    val resultKind: MatchResultKind?,
    val resultWinnerRel: AiTeamRel?,
    val trainingEpisodeEnded: Boolean = false,
    /**
     * Win/loss/draw only ([AiTrainingOutcome.US] / [THEM] / [DRAW]). Specific reason is
     * [trainingTerminal].
     */
    val trainingOutcome: AiTrainingOutcome? = null,
    /**
     * Sticky [TrainingDrillStatus] final when [trainingOutcome] is set (PASS / CLOSED /
     * LEFT_PATH / PATH_EMPTY / BUDGET_DOOMED / WRONG_LESSON / BAD_TD / UNGRADED).
     */
    val trainingTerminal: TrainingDrillStatus? = null,
    /**
     * Plain-English why for the sticky drill final, when [trainingOutcome] is set
     * (from [com.mhaefele.gridiron.model.TrainingEpisodeConfig.drillTerminalWhy]).
     * Null while the lesson is live or CLOSED mid-window (outcome still null).
     */
    val trainingOutcomeWhy: String? = null,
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
        // US / DRAW may precede window end (sticky finals). CLOSED may stick mid-window with
        // trainingOutcome still null; THEM only at episode close (coach window *or* match end).
        // Match-end keeps trainingEpisodeEnded=false (window-only flag) and sets resultKind instead.
        if (trainingOutcome == AiTrainingOutcome.THEM) {
            require(trainingEpisodeEnded || resultKind != null) { "trainingOutcome=$trainingOutcome requires trainingEpisodeEnded or match resultKind" }
        }
        if (trainingOutcome != null) {
            require(trainingTerminal != null) { "trainingOutcome=$trainingOutcome requires trainingTerminal" }
            require(trainingTerminal.isFinal) { "trainingTerminal must be final, was $trainingTerminal" }
        }
        if (trainingTerminal != null) {
            require(trainingOutcome != null) { "trainingTerminal=$trainingTerminal requires trainingOutcome" }
        }
    }

    fun isGameEnded(): Boolean = resultKind != null

    fun isEpisodeEnded(): Boolean = isGameEnded() || trainingEpisodeEnded
}
