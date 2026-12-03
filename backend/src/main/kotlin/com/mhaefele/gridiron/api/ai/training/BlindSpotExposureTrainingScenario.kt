package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.model.TrainingScenarioEnum
import org.springframework.stereotype.Component

/**
 * Ungraded BlindSpot bank lines — soft-mask advisor chain only (no score oracle).
 *
 * Exposure / optional ([gatesProgress] false). Lesson close → [com.mhaefele.gridiron.model.TrainingDrillStatus.UNGRADED],
 * not a LEFT_PATH draw and not THEM.
 */
@Component
internal class BlindSpotExposureTrainingScenario : AbstractBlindSpotTrainingScenario() {
    override val scenario = TrainingScenarioEnum.BLINDSPOT_EXPOSURE
    override val gatesProgress = false
    override val requiresOpeningTurnScoreTarget = false
    override val openingTurnScoreGainGradesPass = false
}
