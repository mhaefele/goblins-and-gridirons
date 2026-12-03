package com.mhaefele.gridiron.model

import com.mhaefele.gridiron.model.board.Board
import com.mhaefele.gridiron.shared.MatchId
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TurnPhase

/**
 * Root runtime match aggregate — board layout, frozen config, cumulative progress, and current turn.
 * Turn transitions live in [com.mhaefele.gridiron.game.turn.TurnEngine] (Phase 5).
 *
 * Persistence wire shape is [com.mhaefele.gridiron.model.persistence.PersistentMatchState], not this type.
 */
data class MatchState(
    val id: MatchId,
    val board: Board,
    val config: MatchConfig,
    val progress: MatchProgress,
    val currentTurnState: TurnState,
    /** Challenge tableau, deck, discard, and bonus hands (D1). */
    val cards: CardState,
    /** Curriculum episode metadata — null on regular matches. */
    val trainingEpisode: TrainingEpisodeConfig? = null,
    /**
     * Optional match-owned dice script (queues and/or awesome/terrible supply).
     * Null → Spring [com.mhaefele.gridiron.game.dice.ContextualDiceRoller] leaf (random).
     * Travels with forks and undo so dice stay aligned with board time.
     */
    val dice: MatchDiceScript? = null,
    /** Highest stored `domainId` for this match; `0` when no events have been persisted yet. */
    val lastEventId: Int = 0,
) {
    init {
        if (currentTurnState.phase == TurnPhase.GAME_OVER) {
            require(progress.result != null) { "GAME_OVER requires a MatchResult" }
        }
    }

    /** True when [MatchProgress.result] is set — the match is finished. */
    fun isGameEnded(): Boolean = progress.result != null

    /**
     * Seat that must choose next — pending [com.mhaefele.gridiron.model.pending.PendingDecision.respondingCoach]
     * when set, else [TurnState.activeCoach].
     */
    fun actingSeat(): TeamSide =
        currentTurnState.pendingDecision?.respondingCoach
            ?: currentTurnState.activeCoach

    /** Sticky training lesson grade is final (no episode → false). */
    fun isTrainingLessonFinished(): Boolean =
        trainingEpisode?.isLessonFinished() ?: false

    /** Lesson stuck [TrainingDrillStatus.PASS]. */
    fun isTrainingLessonPass(): Boolean =
        trainingEpisode?.isLessonPass() ?: false

    /**
     * Soft-mask / path / submit grading still live — reads [TrainingDrillStatus.isInProgress].
     * No episode → false. Writers stick a final when the opening coach turn ends; readers
     * do **not** recompute from turn number or acting seat.
     */
    fun isTrainingLessonInProgress(): Boolean =
        trainingEpisode?.drillStatus?.isInProgress ?: false

    /**
     * Training episode stop for the gym while the match is still live — sticky final and
     * [isGameEnded] is false (wire ``trainingEpisodeEnded``; mutually exclusive with match result).
     */
    fun isTrainingEpisodeEnded(): Boolean =
        !isGameEnded() && isTrainingLessonFinished()

    /** Match finished or training lesson sticky-final — no further trainer decisions. */
    fun isMatchOrTrainingDone(): Boolean =
        isGameEnded() || isTrainingLessonFinished()

    /** Sticky final [TrainingDrillStatus] when the lesson grade is final; live / non-training → null. */
    fun trainingTerminal(): TrainingDrillStatus? =
        trainingEpisode?.drillStatus?.takeIf { it.isFinal }

    /** [TrainingEpisodeConfig.drillTerminalWhy] when [trainingTerminal] is set. */
    fun trainingOutcomeWhy(): String? {
        if (trainingTerminal() == null) return null
        return trainingEpisode?.drillTerminalWhy
    }
}
