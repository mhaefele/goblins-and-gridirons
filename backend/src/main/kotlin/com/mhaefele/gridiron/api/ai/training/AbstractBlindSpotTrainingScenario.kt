package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.shared.TeamSide

/**
 * BlindSpotArena JSONL hydrate drills — soft-mask advisor chain, no `passingLegal` path.
 *
 * Opens via [TrainingScenarios] bank path (not [buildBoard] / placement). Soft-mask is the
 * head of [com.mhaefele.gridiron.model.TrainingEpisodeConfig.softMaskActionIds]; playing it
 * drops the head in [TrainingScenarios.afterPlay].
 *
 * [requiresOpeningTurnScoreTarget] picks the bank partition and whether PASS/THEM grading
 * applies ([BlindSpotScoreTrainingScenario] vs [BlindSpotExposureTrainingScenario]).
 */
internal abstract class AbstractBlindSpotTrainingScenario : AbstractTrainingScenario() {
    override val setupKind = TrainingSetupKind.BLINDSPOT_HYDRATE
    override val lookaheadSolveEval = false
    override val hasPassingLessonPath = false
    /**
     * Points oracle only — a TD is not a BlindSpot PASS. SCORE grades when opening-turn score
     * gain meets the target; EXPOSURE stays ungraded on close. Default ANY would stamp
     * US(touchdown) while still short of the advisor points (e.g. 5-0 when target was 6).
     */
    override val touchdownPassPolicy = TouchdownPassPolicy.NEVER

    /**
     * When true, bank lines must carry `advisorPointsOwnTurn` → opening score-gain target;
     * miss closes to THEM. When false, soft-mask-only lines; lesson close → UNGRADED.
     */
    abstract val requiresOpeningTurnScoreTarget: Boolean

    override fun buildBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide, difficulty: Int) {
        error("${scenario.name}: hydrates from BlindSpotEpisodeBank — buildBoard is unused")
    }

    override fun expectedOpeningTurnPoints(state: MatchState): Int? =
        requireTrainingEpisode(state).openingTurnScoreGainTarget

    override fun isAdditionalSoftMaskMove(
        action: LegalAction,
        state: MatchState,
        trainerSide: TeamSide,
        isOpeningMove: Boolean,
    ): Boolean {
        val current = requireTrainingEpisode(state).currentSoftMaskActionId() ?: return false
        return action.id == current
    }
}
