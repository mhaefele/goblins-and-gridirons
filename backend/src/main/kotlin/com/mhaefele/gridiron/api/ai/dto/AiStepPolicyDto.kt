package com.mhaefele.gridiron.api.ai.dto

/**
 * Policy board/hand obs for one step — [Obs] is route-specific
 * ([nested.AiNestedObsDto] vs [packed.AiPackedObsDto]).
 *
 * Legal menu + head keys live on [AiHarnessStepDto.legalRows] (typed), not a packed int matrix.
 *
 * **[obs] is for the policy / packer only.** Do not reverse-engineer the packed float
 * vector (or nested ordinals) for harness concerns — use [AiHarnessStepDto.rewards] /
 * [AiHarnessStepDto.legalRows] instead.
 */
data class AiStepPolicyDto<Obs>(
    val obs: Obs,
)
