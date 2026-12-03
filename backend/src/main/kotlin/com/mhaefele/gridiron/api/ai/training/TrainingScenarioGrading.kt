package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchProgress
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.shared.LegalActionId
import com.mhaefele.gridiron.shared.TeamSide

/**
 * **Only** writer of curriculum [TrainingDrillStatus] outcomes / path-track transitions.
 *
 * Owns every sticky or live status mutation after open:
 * - submit path-track ([trackAfterSubmit])
 * - PASS / DISTRACTED from [finalDrillStatus]
 * - opening-turn score threshold grade
 * - budget-doom DISTRACTED
 * - path-dry DISTRACTED on a live menu
 * - lesson-closed finals ([closeIncompleteDrill]: CLOSED / UNGRADED / PATH_DRIED→DISTRACTED)
 *
 * Setup stamps (`ON_PATH` / `EXPOSURE` at open) and placement-prime path reset stay in
 * [TrainingScenarios]. Soft-mask chain edits are not grades — callers pass the post-drop list.
 *
 * [TrainingEpisodeEnd] owns clocks + [com.mhaefele.gridiron.api.ai.dto.AiTrainingOutcome] reads.
 */
internal object TrainingScenarioGrading {
    /**
     * Path-track + sticky grade + score stamp + budget-doom after one opening-turn submit.
     * [wasPassing] is [TrainingScenarios.isPassingScenarioMove] for [before] + [action].
     * [softMaskActionIds] is the chain after any BlindSpot head drop.
     *
     * Early-out when status is already final or the lesson grade window is closed (experience
     * turns) — still refresh soft-mask ids + opening-turn end-score stamp.
     */
    fun applyAfterOpeningSubmit(
        script: AbstractTrainingScenario,
        before: MatchState,
        after: MatchState,
        action: LegalAction,
        wasPassing: Boolean,
        softMaskActionIds: List<LegalActionId>,
    ): TrainingEpisodeConfig {
        val episode = requireNotNull(after.trainingEpisode) { "applyAfterOpeningSubmit requires trainingEpisode" }
        // Grade only on opening-turn submits; experience turns should already be isFinal (CLOSED/…).
        if (!episode.drillStatus.isInProgress || !TrainingEpisodeEnd.isLessonGradeOpen(before)) {
            return afterScoreStamp(script, after, episode.copy(softMaskActionIds = softMaskActionIds))
        }
        val afterTrack = episode.copy(
            drillStatus = trackAfterSubmit(episode.drillStatus, wasPassing, script.hasPassingLessonPath),
            softMaskActionIds = softMaskActionIds,
        )
        val afterForGrade = after.copy(trainingEpisode = afterTrack)
        val finalGrade = finalDrillStatus(script, before, afterForGrade, action, pathPassing = wasPassing)
        val graded = when (finalGrade) {
            TrainingDrillStatus.PASS,
            TrainingDrillStatus.DISTRACTED,
            TrainingDrillStatus.UNGRADED,
                 -> afterTrack.copy(drillStatus = finalGrade)
            else -> afterTrack
        }
        val withScore = afterScoreStamp(script, after, graded)
        return distractIfLessonBudgetDoomed(script, after.copy(trainingEpisode = withScore), withScore)
    }

    /**
     * [ON_PATH] → sticky [DISTRACTED] when ``passingLegal`` is empty after only path clicks.
     * Null when unchanged.
     */
    fun pathDriedDistractedIfNeeded(
        episode: TrainingEpisodeConfig,
        hasPassingLessonPath: Boolean,
        hasPassingLegalOnMenu: Boolean,
    ): TrainingEpisodeConfig? {
        if (episode.drillStatus != TrainingDrillStatus.ON_PATH) return null
        if (!hasPassingLessonPath) return null
        if (hasPassingLegalOnMenu) return null
        return episode.copy(drillStatus = TrainingDrillStatus.DISTRACTED)
    }

    /**
     * Lesson-closed finals when grade window is over and status is still live.
     * [PATH_DRIED] → [DISTRACTED]; score-target [EXPOSURE] miss → [CLOSED]; null-target
     * [EXPOSURE] → [UNGRADED] (draw — not THEM, not DISTRACTED); other live → [CLOSED].
     */
    fun closeIncompleteDrill(episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.drillStatus.isFinal) return episode
        val final = when (episode.drillStatus) {
            TrainingDrillStatus.PATH_DRIED -> TrainingDrillStatus.DISTRACTED
            // Soft-mask-only BlindSpot lines have no score oracle — not a fail / not distracted.
            TrainingDrillStatus.EXPOSURE   ->
                if (episode.openingTurnScoreGainTarget == null) {
                    TrainingDrillStatus.UNGRADED
                } else {
                    TrainingDrillStatus.CLOSED
                }
            TrainingDrillStatus.ON_PATH,
            TrainingDrillStatus.OFF_PATH,
                 -> TrainingDrillStatus.CLOSED
            else -> return episode
        }
        return episode.copy(drillStatus = final)
    }

    /**
     * Final sticky grade for one opening-turn submit, or null when this submit does not finalize.
     * [pathPassing] is [TrainingScenarios.isPassingScenarioMove] for [before] + [action].
     */
    fun finalDrillStatus(
        script: AbstractTrainingScenario,
        before: MatchState,
        after: MatchState,
        action: LegalAction,
        pathPassing: Boolean,
    ): TrainingDrillStatus? {
        if (script.isPass(before, after, action)) return TrainingDrillStatus.PASS
        else if (script.isLessonPathDistracted(before, after, action, pathPassing)) return TrainingDrillStatus.DISTRACTED
        else {
            val trainerSide = requireNotNull(before.trainingEpisode) { "finalDrillStatus requires trainingEpisode" }.trainerSide
            if (MatchProgress.touchdownScored(before.progress, after.progress, trainerSide)) {
                return when (script.touchdownPassPolicy) {
                    TouchdownPassPolicy.ANY      -> TrainingDrillStatus.PASS
                    TouchdownPassPolicy.RUN_ONLY -> if (action is LegalAction.Run) TrainingDrillStatus.PASS else TrainingDrillStatus.DISTRACTED
                    TouchdownPassPolicy.NEVER    -> null
                }
            } else if (script.passOnLessonPathSubmit && pathPassing) {
                return TrainingDrillStatus.PASS
            } else {
                return null
            }
        }
    }

    /** Opening-turn end-score stamp, then score-threshold PASS / DISTRACTED while still live. */
    fun afterScoreStamp(script: AbstractTrainingScenario, after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        val withEndScore = recordOpeningTurnEndScore(after, episode)
        return maybeGradeOpeningTurnScore(script, after, withEndScore)
    }

    /**
     * Submit transition for path drills: non-`passingLegal` → [OFF_PATH]; otherwise keep
     * [ON_PATH] / [PATH_DRIED] / [OFF_PATH]. Exposure stays [EXPOSURE].
     */
    fun trackAfterSubmit(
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

    private fun distractIfLessonBudgetDoomed(
        script: AbstractTrainingScenario,
        after: MatchState,
        episode: TrainingEpisodeConfig,
    ): TrainingEpisodeConfig {
        if (episode.drillStatus != TrainingDrillStatus.ON_PATH) return episode
        if (!script.isLessonBudgetDoomed(after)) return episode
        return episode.copy(drillStatus = TrainingDrillStatus.DISTRACTED)
    }

    private fun recordOpeningTurnEndScore(after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.openingTurnEndScoreUs != null) return episode
        else if (after.progress.turnNumber <= episode.openingTurnNumber) return episode
        else return episode.copy(openingTurnEndScoreUs = trainerScore(after, episode))
    }

    /**
     * Opening-turn score threshold while still live (incl. PATH_DRIED / OFF_PATH / EXPOSURE):
     * claim wrong-lesson → [DISTRACTED]; BlindSpot → [PASS] when [AbstractTrainingScenario.openingTurnScoreGainGradesPass].
     */
    private fun maybeGradeOpeningTurnScore(script: AbstractTrainingScenario, state: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (!episode.drillStatus.isInProgress) return episode
        else if (!openingTurnScoreGainMeetsExpected(script, episode, state)) return episode
        else {
            val grade = if (script.openingTurnScoreGainGradesPass) {
                TrainingDrillStatus.PASS
            } else {
                TrainingDrillStatus.DISTRACTED
            }
            return episode.copy(drillStatus = grade)
        }
    }

    private fun openingTurnScoreGainMeetsExpected(script: AbstractTrainingScenario, episode: TrainingEpisodeConfig, state: MatchState): Boolean {
        val end = episode.openingTurnEndScoreUs ?: return false
        val expected = script.expectedOpeningTurnPoints(state) ?: return false
        return end - episode.openingTurnStartScoreUs >= expected
    }

    private fun trainerScore(state: MatchState, episode: TrainingEpisodeConfig): Int =
        when (episode.trainerSide) {
            TeamSide.HOME -> state.progress.homeScore.points
            TeamSide.AWAY -> state.progress.awayScore.points
        }
}
