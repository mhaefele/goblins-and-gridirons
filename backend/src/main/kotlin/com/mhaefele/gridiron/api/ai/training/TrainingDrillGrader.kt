package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.ai.dto.AiTrainingOutcome
import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchProgress
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillResult
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.model.pending.ClaimChallenge
import com.mhaefele.gridiron.model.pending.ReplaceChallenge
import com.mhaefele.gridiron.shared.TeamSide

/** Sticky final grade + human-readable why — set together by [TrainingDrillGrader.stickFinal]. */
internal data class StickyDrillGrade(
    val status: TrainingDrillStatus,
    val why: String,
) {
    init {
        require(status.isFinal) { "StickyDrillGrade requires a final status, was $status" }
        require(why.isNotBlank()) { "StickyDrillGrade why must be non-blank" }
    }
}

/**
 * Package-internal grader — sticky [TrainingDrillStatus] / why, lesson clocks, harness outcome reads.
 *
 * Mutate only from [TrainingScenarios.afterPlay] / [TrainingScenarios.afterLegalMenu]
 * ([afterSubmit] / [afterLegalMenu]). Soft-mask head drops stay on [TrainingScenarios] before submit.
 * Setup stamps (`ON_PATH` / `EXPOSURE` at open) stay in [TrainingScenarios].
 * Same-module harness (AiStepMapper / Expert / tests) may read clocks here; do not grow a second
 * public mutate API.
 */
internal object TrainingDrillGrader {
    /**
     * After one play crank — sticky submit grades, score stamp, budget-doom, path-track, then
     * incomplete close when the opening coach turn is over. Idempotent when already final.
     *
     * [wasPassing] is [TrainingScenarios.isPassingLegal] for [before] + [action].
     * Call only from [TrainingScenarios.afterPlay].
     */
    fun afterSubmit(
        script: AbstractTrainingScenario,
        before: MatchState,
        after: MatchState,
        action: LegalAction,
        wasPassing: Boolean,
    ): TrainingEpisodeConfig {
        var episode = requireNotNull(after.trainingEpisode) { "afterSubmit requires trainingEpisode" }
        // Grade sticky outcomes only on opening-turn submits; experience turns should already be final.
        if (episode.drillStatus.isInProgress && isLessonGradeOpen(before)) {
            val finalGrade = finalDrillStatus(script, before, after, action, pathPassing = wasPassing)
            if (finalGrade != null) {
                episode = stickFinal(episode, finalGrade)
            }
            episode = afterScoreStamp(script, after, episode)
            episode = gradeIfLessonBudgetDoomed(script, after.copy(trainingEpisode = episode))
            if (episode.drillStatus.isInProgress) {
                episode = episode.copy(
                    drillStatus = trackAfterSubmit(episode.drillStatus, wasPassing, script.hasPassingLessonPath),
                )
            }
        } else {
            episode = afterScoreStamp(script, after, episode)
        }
        return finishIfOpeningCoachTurnOver(script, after.copy(trainingEpisode = episode))
    }

    /**
     * After a legal menu was built — [BUDGET_DOOMED] / [PATH_EMPTY], then coach-turn-over close.
     * Call **before** stamping ``passingLegal``. Call only from [TrainingScenarios.afterLegalMenu].
     */
    fun afterLegalMenu(
        script: AbstractTrainingScenario,
        state: MatchState,
        hasPassingLegalOnMenu: Boolean,
    ): TrainingEpisodeConfig {
        var episode = gradeIfLessonBudgetDoomed(script, state)
        episode = pathEmptyIfNeeded(
            episode = episode,
            hasPassingLessonPath = script.hasPassingLessonPath,
            hasPassingLegalOnMenu = hasPassingLegalOnMenu,
        ) ?: episode
        return finishIfOpeningCoachTurnOver(script, state.copy(trainingEpisode = episode))
    }

    /**
     * Soft-mask / path-stamp window: trainer choosing on the opening turn clock, match live.
     * Opponent mid-turn nests make this false (soft-mask off) without completing the coach turn.
     */
    fun isLessonGradeOpen(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (state.isGameEnded()) return false
        return state.progress.turnNumber == episode.openingTurnNumber && state.actingSeat() == episode.trainerSide
    }

    /** Sticky final already stuck — outside callers stop playing the lesson when this is true. */
    fun isLessonFinished(state: MatchState): Boolean =
        state.trainingEpisode?.drillStatus?.isFinal == true

    /** Lesson stuck [TrainingDrillStatus.PASS] (harness US). */
    fun isLessonPass(state: MatchState): Boolean =
        state.trainingEpisode?.drillStatus == TrainingDrillStatus.PASS

    /** Synthetic coach-window play cutoff while the match is still live (not a grade write). */
    fun trainingEpisodeEnded(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (state.isGameEnded()) return false
        return isCoachWindowExceeded(state)
    }

    /**
     * Harness win/loss/draw — reads stuck [TrainingDrillStatus.result].
     * LOSS ([CLOSED]) → THEM only at play cutoff / match end; live → null.
     */
    fun trainingOutcome(state: MatchState): AiTrainingOutcome? {
        val episode = state.trainingEpisode ?: return null
        return when (episode.drillStatus.result) {
            TrainingDrillResult.WIN  -> AiTrainingOutcome.US
            TrainingDrillResult.DRAW -> AiTrainingOutcome.DRAW
            TrainingDrillResult.LOSS -> if (state.isGameEnded() || trainingEpisodeEnded(state)) {
                AiTrainingOutcome.THEM
            } else {
                null
            }
            null                     -> null
        }
    }

    /** Sticky final status when [trainingOutcome] is visible. */
    fun trainingTerminal(state: MatchState): TrainingDrillStatus? {
        if (trainingOutcome(state) == null) return null
        val status = state.trainingEpisode?.drillStatus ?: return null
        return status.takeIf { it.isFinal }
    }

    /** Dump why — [TrainingEpisodeConfig.drillTerminalWhy] when [trainingOutcome] is visible. */
    fun trainingOutcomeWhy(state: MatchState): String? {
        if (trainingOutcome(state) == null) return null
        return state.trainingEpisode?.drillTerminalWhy
    }

    // --- private: clocks / predicates / sticky writes ---

    /**
     * Opening coach turn over for score-oracle / incomplete close: match ended, or turn advanced
     * past [TrainingEpisodeConfig.openingTurnNumber]. Opponent nests mid-turn do not complete it.
     */
    private fun isOpeningCoachTurnComplete(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (state.isGameEnded()) return true
        return state.progress.turnNumber > episode.openingTurnNumber
    }

    private fun isCoachWindowExceeded(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        return state.progress.turnNumber >= episode.openingTurnNumber + scenarioCoachTurnWindow(episode.difficulty)
    }

    private fun finishIfOpeningCoachTurnOver(script: AbstractTrainingScenario, state: MatchState): TrainingEpisodeConfig {
        var episode = requireNotNull(state.trainingEpisode) { "finishIfOpeningCoachTurnOver requires trainingEpisode" }
        if (!episode.drillStatus.isInProgress) return episode
        if (!isOpeningCoachTurnComplete(state)) return episode
        episode = afterScoreStamp(script, state, episode)
        if (!episode.drillStatus.isInProgress) return episode
        return closeIncompleteDrill(episode)
    }

    private fun afterScoreStamp(script: AbstractTrainingScenario, after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        val withEndScore = recordOpeningTurnEndScore(after, episode)
        return maybeGradeOpeningTurnScore(script, after, withEndScore)
    }

    private fun recordOpeningTurnEndScore(after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.openingTurnEndScoreUs != null) return episode
        if (!isOpeningCoachTurnComplete(after)) return episode
        return episode.copy(openingTurnEndScoreUs = trainerScore(after, episode))
    }

    private fun maybeGradeOpeningTurnScore(script: AbstractTrainingScenario, state: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (!episode.drillStatus.isInProgress) return episode
        val expected = script.expectedOpeningTurnPoints(state) ?: return episode
        val end = episode.openingTurnEndScoreUs ?: return episode
        val got = end - episode.openingTurnStartScoreUs
        if (got < expected) return episode
        return if (script.openingTurnScoreGainGradesPass) {
            stickFinal(episode, TrainingDrillStatus.PASS, "Expected $expected points and got $got")
        } else {
            stickFinal(episode, TrainingDrillStatus.WRONG_LESSON, "wrong-lesson score (got $got, needed $expected)")
        }
    }

    private fun closeIncompleteDrill(episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.drillStatus.isFinal) return episode
        return when (episode.drillStatus) {
            TrainingDrillStatus.PATH_DRIED -> stickFinal(episode, TrainingDrillStatus.PATH_EMPTY, "path dried at lesson close")
            TrainingDrillStatus.EXPOSURE   ->
                if (episode.openingTurnScoreGainTarget == null) {
                    stickFinal(episode, TrainingDrillStatus.UNGRADED, "BlindSpot exposure — no score oracle")
                } else {
                    stickFinal(episode, TrainingDrillStatus.CLOSED, scoreMissWhy(episode))
                }
            TrainingDrillStatus.ON_PATH,
            TrainingDrillStatus.OFF_PATH,
                 -> stickFinal(episode, TrainingDrillStatus.CLOSED, incompleteCloseWhy(episode))
            else -> episode
        }
    }

    private fun pathEmptyIfNeeded(
        episode: TrainingEpisodeConfig,
        hasPassingLessonPath: Boolean,
        hasPassingLegalOnMenu: Boolean,
    ): TrainingEpisodeConfig? {
        if (episode.drillStatus != TrainingDrillStatus.ON_PATH) return null
        if (!hasPassingLessonPath) return null
        if (hasPassingLegalOnMenu) return null
        return stickFinal(episode, TrainingDrillStatus.PATH_EMPTY, "path dried (no passingLegal left)")
    }

    private fun gradeIfLessonBudgetDoomed(script: AbstractTrainingScenario, state: MatchState): TrainingEpisodeConfig {
        val episode = requireNotNull(state.trainingEpisode) { "gradeIfLessonBudgetDoomed requires trainingEpisode" }
        if (episode.drillStatus != TrainingDrillStatus.ON_PATH) return episode
        if (!isLessonBudgetDoomed(script, state)) return episode
        val needed = script.budgetedActionsStillNeededForPass(state)
        val remaining = state.currentTurnState.actionsRemaining
        return stickFinal(
            episode,
            TrainingDrillStatus.BUDGET_DOOMED,
            "budget doomed (needed $needed, remaining $remaining)",
        )
    }

    /**
     * PASS unreachable this turn: coach-select and ``needed > actionsRemaining``.
     * Mid-action / Replace / Claim bridges stay live. Script supplies
     * [AbstractTrainingScenario.budgetedActionsStillNeededForPass]; sticky write stays here.
     */
    private fun isLessonBudgetDoomed(script: AbstractTrainingScenario, state: MatchState): Boolean {
        val turn = state.currentTurnState
        if (turn.currentPlayerAction != null) return false
        if (turn.pendingDecision is ReplaceChallenge || turn.pendingDecision is ClaimChallenge) return false
        val needed = script.budgetedActionsStillNeededForPass(state)
        return needed > 0 && needed > turn.actionsRemaining
    }

    private fun finalDrillStatus(
        script: AbstractTrainingScenario,
        before: MatchState,
        after: MatchState,
        action: LegalAction,
        pathPassing: Boolean,
    ): StickyDrillGrade? {
        if (script.isPass(before, after, action)) {
            return StickyDrillGrade(TrainingDrillStatus.PASS, passWhy(script))
        } else if (script.isLessonPathDistracted(before, after, action, pathPassing)) {
            return StickyDrillGrade(TrainingDrillStatus.LEFT_PATH, "left lesson path")
        } else {
            val trainerSide = requireNotNull(before.trainingEpisode) { "finalDrillStatus requires trainingEpisode" }.trainerSide
            if (MatchProgress.touchdownScored(before.progress, after.progress, trainerSide)) {
                return when (script.touchdownPassPolicy) {
                    TouchdownPassPolicy.ANY      -> StickyDrillGrade(TrainingDrillStatus.PASS, "touchdown")
                    TouchdownPassPolicy.RUN_ONLY -> if (action is LegalAction.Run) {
                        StickyDrillGrade(TrainingDrillStatus.PASS, "touchdown (Run)")
                    } else {
                        StickyDrillGrade(TrainingDrillStatus.BAD_TD, "touchdown was not a Run")
                    }
                    TouchdownPassPolicy.NEVER    -> null
                }
            } else if (script.passOnLessonPathSubmit && pathPassing) {
                return StickyDrillGrade(TrainingDrillStatus.PASS, "lesson-path submit")
            } else {
                return null
            }
        }
    }

    private fun trackAfterSubmit(
        current: TrainingDrillStatus,
        wasPassing: Boolean,
        hasPassingLessonPath: Boolean,
    ): TrainingDrillStatus {
        if (!hasPassingLessonPath) return TrainingDrillStatus.EXPOSURE
        else if (!current.isInProgress) return current
        else if (current == TrainingDrillStatus.OFF_PATH) return TrainingDrillStatus.OFF_PATH
        else return if (wasPassing) {
            when (current) {
                TrainingDrillStatus.PATH_DRIED -> TrainingDrillStatus.PATH_DRIED
                else                           -> TrainingDrillStatus.ON_PATH
            }
        } else {
            TrainingDrillStatus.OFF_PATH
        }
    }

    private fun stickFinal(episode: TrainingEpisodeConfig, grade: StickyDrillGrade): TrainingEpisodeConfig =
        stickFinal(episode, grade.status, grade.why)

    private fun stickFinal(episode: TrainingEpisodeConfig, status: TrainingDrillStatus, why: String): TrainingEpisodeConfig {
        require(status.isFinal) { "stickFinal requires a final status, was $status" }
        require(why.isNotBlank()) { "stickFinal why must be non-blank" }
        if (episode.drillStatus.isFinal) return episode
        return episode.copy(drillStatus = status, drillTerminalWhy = why)
    }

    private fun trainerScore(state: MatchState, episode: TrainingEpisodeConfig): Int =
        when (episode.trainerSide) {
            TeamSide.HOME -> state.progress.homeScore.points
            TeamSide.AWAY -> state.progress.awayScore.points
        }

    private fun passWhy(script: AbstractTrainingScenario): String =
        when (script) {
            is AbstractChallengeClaimTrainingScenario ->
                if (script.scenario == TrainingScenarioEnum.CLAIM_CLEAN_SWEEP) {
                    "claimed Clean Sweep"
                } else {
                    "claimed ${script.focusCondition.displayName}"
                }
            else                                      -> "lesson PASS"
        }

    private fun scoreMissWhy(episode: TrainingEpisodeConfig): String {
        val expected = requireNotNull(episode.openingTurnScoreGainTarget) { "scoreMissWhy requires openingTurnScoreGainTarget" }
        val end = episode.openingTurnEndScoreUs ?: episode.openingTurnStartScoreUs
        val got = end - episode.openingTurnStartScoreUs
        return "Expected $expected points but only got $got"
    }

    private fun incompleteCloseWhy(episode: TrainingEpisodeConfig): String {
        claimMissWhy(episode.scenario)?.let { return it }
        return when (episode.drillStatus) {
            TrainingDrillStatus.OFF_PATH -> "opening turn ended off path"
            else                         -> "opening turn ended without PASS"
        }
    }

    private fun claimMissWhy(scenario: TrainingScenarioEnum): String? {
        if (scenario == TrainingScenarioEnum.CLAIM_CLEAN_SWEEP) {
            return "did not claim Clean Sweep"
        }
        val condition = claimFocusCondition(scenario) ?: return null
        return "did not claim ${condition.displayName}"
    }

    private fun claimFocusCondition(scenario: TrainingScenarioEnum): ChallengeClaimCondition? =
        when (scenario) {
            TrainingScenarioEnum.CLAIM_GRAB_IT            -> ChallengeClaimCondition.GRAB_IT
            TrainingScenarioEnum.CLAIM_HUDDLE_UP          -> ChallengeClaimCondition.HUDDLE_UP
            TrainingScenarioEnum.CLAIM_PUSH_FORWARD       -> ChallengeClaimCondition.PUSH_FORWARD
            TrainingScenarioEnum.CLAIM_FAN_OUT            -> ChallengeClaimCondition.FAN_OUT
            TrainingScenarioEnum.CLAIM_PLAY_TO_THE_STANDS -> ChallengeClaimCondition.PLAY_TO_THE_STANDS
            TrainingScenarioEnum.CLAIM_CONNECT            -> ChallengeClaimCondition.CONNECT
            TrainingScenarioEnum.CLAIM_STRIP_IT           -> ChallengeClaimCondition.STRIP_IT
            TrainingScenarioEnum.CLAIM_KEEP_RUNNING       -> ChallengeClaimCondition.KEEP_RUNNING
            TrainingScenarioEnum.CLAIM_HOLD_THE_PIT       -> ChallengeClaimCondition.HOLD_THE_PIT
            TrainingScenarioEnum.CLAIM_THREAD_THE_NEEDLE  -> ChallengeClaimCondition.THREAD_THE_NEEDLE
            TrainingScenarioEnum.CLAIM_ALL_HANDS          -> ChallengeClaimCondition.ALL_HANDS
            TrainingScenarioEnum.CLAIM_STAR_TURN          -> ChallengeClaimCondition.STAR_TURN
            TrainingScenarioEnum.CLAIM_DROP_THEM          -> ChallengeClaimCondition.DROP_THEM
            TrainingScenarioEnum.CLAIM_LOCK_THEM_DOWN     -> ChallengeClaimCondition.LOCK_THEM_DOWN
            TrainingScenarioEnum.CLAIM_SEND_THEM_OFF,
            TrainingScenarioEnum.CLAIM_SEND_THEM_OFF_FOUL -> ChallengeClaimCondition.SEND_THEM_OFF
            else                                          -> null
        }
}
