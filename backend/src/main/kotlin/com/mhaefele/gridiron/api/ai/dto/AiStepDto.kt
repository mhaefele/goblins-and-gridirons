package com.mhaefele.gridiron.api.ai.dto

import com.fasterxml.jackson.annotation.JsonUnwrapped
import com.mhaefele.gridiron.api.ai.dto.internal.AiStepEnvelopeValidation

/**
 * One gym decision step — [Obs] selects nested vs packed [policy.obs]; [harness] is shared.
 *
 * | Block | Fields | Consumer |
 * |-------|--------|----------|
 * | **Policy** | [policy.obs] | Board / hand tensors |
 * | **Harness** | [harness] meta, rewards, [harness.legalRows] | Head masks + resolve + submit |
 *
 * [@JsonUnwrapped] on [policy] and [harness] — JSON wire is flat (`obs`, `rewards`, `legalRows`, …).
 */
data class AiStepDto<Obs>(
    val schemaVersion: Int = AiObsLayout.SCHEMA_VERSION,
    @field:JsonUnwrapped
    val policy: AiStepPolicyDto<Obs>,
    @field:JsonUnwrapped
    val harness: AiHarnessStepDto,
) {
    init {
        AiStepEnvelopeValidation.validate(schemaVersion, harness)
    }

    fun isEpisodeEnded(): Boolean = harness.isEpisodeEnded()
}
