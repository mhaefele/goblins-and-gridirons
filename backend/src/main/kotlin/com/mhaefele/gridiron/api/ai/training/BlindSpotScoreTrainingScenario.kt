package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.model.TrainingScenarioEnum
import org.springframework.stereotype.Component

/**
 * Graded BlindSpot bank lines — advisor own-turn **points** are the PASS oracle
 * ([openingTurnScoreGainGradesPass]). Touchdowns do not finalize ([TouchdownPassPolicy.NEVER]).
 *
 * Curriculum-gated and LA-solvable ([gatesProgress] / [lookaheadSolveEval] true) — fat lookahead
 * must be able to hit the advisor point target ([TrainingScenarioLookaheadTest]). Soft-mask still
 * tilts sampling; episode outcomes are US / THEM (not UNGRADED).
 */
@Component
internal class BlindSpotScoreTrainingScenario : AbstractBlindSpotTrainingScenario() {
    override val scenario = TrainingScenarioEnum.BLINDSPOT_SCORE
    override val gatesProgress = true
    override val lookaheadSolveEval = true
    override val requiresOpeningTurnScoreTarget = true
    override val openingTurnScoreGainGradesPass = true
}
