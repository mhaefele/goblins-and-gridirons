package com.mhaefele.gridiron.api.ai.dto

/**
 * Policy board/hand obs for one step — [Obs] is route-specific
 * ([nested.AiNestedObsDto] vs [packed.AiPackedObsDto]).
 *
 * Legal menu + head keys live on [AiHarnessStepDto.legalRows] (typed), not a packed int matrix.
 */
data class AiStepPolicyDto<Obs>(
    val obs: Obs,
)
