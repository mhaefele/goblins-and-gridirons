package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.ai.dto.AiTrainingOutcome
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig

/** Pure training-episode end helpers — no side session store. */
object TrainingEpisodeEnd {
    fun isCoachWindowExceeded(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        return state.progress.turnNumber >= episode.openingTurnNumber + scenarioCoachTurnWindow(episode.difficulty)
    }

    /**
     * Lesson grade / soft-mask still open: trainer must choose on the opening turn clock, match live.
     *
     * Uses [MatchState.actingSeat] (pending [com.mhaefele.gridiron.model.pending.PendingDecision.respondingCoach]
     * when set), not [com.mhaefele.gridiron.model.TurnState.activeCoach] alone — BlindSpot dumps and
     * live Slip Away / Cut Off parks have the **trainer** responding while activeCoach is still the
     * opponent. activeCoach-only lied “lesson closed” and wiped soft-mask on those menus.
     *
     * When this becomes false, [finalizeIfLessonClosed] must stick a final on [TrainingDrillStatus]
     * ([CLOSED] / [DISTRACTED] / [UNGRADED] / already [PASS]) — do not leave a lying live status.
     */
    fun isLessonGradeOpen(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (state.isGameEnded()) return false
        return state.progress.turnNumber == episode.openingTurnNumber && state.actingSeat() == episode.trainerSide
    }

    /** Synthetic coach-window end while the match is still live (play cutoff — not grade cutoff). */
    fun trainingEpisodeEnded(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (state.isGameEnded()) return false
        else return isCoachWindowExceeded(state)
    }

    /**
     * Harness grade clock — reads [TrainingDrillStatus] only.
     *
     * - [PASS] / [DISTRACTED] / [UNGRADED] → immediate US / DISTRACTED / UNGRADED
     * - [CLOSED] → THEM when play cutoff or match ended; null while experience turns continue
     * - Live → null (lesson must still be open; callers finalize before leaving the opening turn)
     */
    fun trainingOutcome(state: MatchState): AiTrainingOutcome? {
        val episode = state.trainingEpisode ?: return null
        return when (episode.drillStatus) {
            TrainingDrillStatus.PASS       -> AiTrainingOutcome.US
            TrainingDrillStatus.DISTRACTED -> AiTrainingOutcome.DISTRACTED
            TrainingDrillStatus.UNGRADED   -> AiTrainingOutcome.UNGRADED
            TrainingDrillStatus.CLOSED     -> if (state.isGameEnded() || trainingEpisodeEnded(state)) {
                AiTrainingOutcome.THEM
            } else {
                null
            }
            TrainingDrillStatus.ON_PATH,
            TrainingDrillStatus.PATH_DRIED,
            TrainingDrillStatus.OFF_PATH,
            TrainingDrillStatus.EXPOSURE,
                                           -> null
        }
    }

    /**
     * When [isLessonGradeOpen] is false and status is still live, stick the lesson-closed final:
     * [PATH_DRIED] → [DISTRACTED]; gradeable [EXPOSURE] miss → [CLOSED]; ungradeable
     * [EXPOSURE] (no [TrainingEpisodeConfig.openingTurnScoreGainTarget]) → [UNGRADED]
     * (draw — not THEM, not DISTRACTED). Other live → [CLOSED]. Idempotent if already final
     * or still open.
     */
    fun finalizeIfLessonClosed(state: MatchState): TrainingEpisodeConfig {
        val episode = requireNotNull(state.trainingEpisode) { "finalizeIfLessonClosed requires trainingEpisode" }
        if (!episode.drillStatus.isInProgress) return episode
        if (isLessonGradeOpen(state)) return episode
        return closeIncompleteDrill(episode)
    }

    /** @deprecated Prefer [finalizeIfLessonClosed]; kept for tests that pass episode alone. */
    fun finalizeDrillStatusAtPlayEnd(episode: TrainingEpisodeConfig): TrainingEpisodeConfig =
        closeIncompleteDrill(episode)

    private fun closeIncompleteDrill(episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.drillStatus.isFinal) return episode
        val final = when (episode.drillStatus) {
            TrainingDrillStatus.PATH_DRIED -> TrainingDrillStatus.DISTRACTED
            // Soft-mask-only BlindSpot lines have no score oracle — not a fail / not distracted.
            TrainingDrillStatus.EXPOSURE ->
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
}
