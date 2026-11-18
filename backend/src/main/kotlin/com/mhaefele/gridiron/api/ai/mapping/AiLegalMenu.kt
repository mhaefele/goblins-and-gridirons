package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead

/** Assigned menu family + pick-one-collapsed harness rows. */
data class AiLegalMenu(
    val policyHead: AiPolicyHead?,
    val rows: List<AiLegalChoiceDto>,
)
