package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.model.TrainingScenarioEnum
import org.springframework.stereotype.Component

/**
 * Graded BlindSpot bank lines — advisor own-turn scoreboard is the PASS oracle.
 *
 * Curriculum-gated ([gatesProgress] true). Soft-mask still tilts sampling; episode outcomes
 * are US / THEM (not UNGRADED).
 */
@Component
class BlindSpotScoreTrainingScenario : AbstractBlindSpotTrainingScenario() {
    override val scenario = TrainingScenarioEnum.BLINDSPOT_SCORE
    override val gatesProgress = true
    override val requiresOpeningTurnScoreTarget = true
    override val openingTurnScoreGainGradesPass = true
}
