package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.TrainingScenarioFamily

/**
 * Wire shape for [GET /api/ai/training/scenarios].
 *
 * Fields come from [TrainingScenarioEnum] static facts (`family`, `difficultyProxy`,
 * `gatesProgress`) — same source the Python harness consumes via this DTO.
 */
data class TrainingScenarioCatalogEntry(
    val name: TrainingScenarioEnum,
    val family: TrainingScenarioFamily,
    val difficultyProxy: TrainingScenarioEnum? = null,
    val gatesProgress: Boolean = true,
)
