package com.mhaefele.gridiron.api.ai.dto.internal

import com.mhaefele.gridiron.api.ai.dto.AiHarnessStepDto
import com.mhaefele.gridiron.api.ai.dto.AiObsLayout

/** Shared invariants for nested and packed step envelopes (harness legals). */
internal object AiStepEnvelopeValidation {
    fun validate(schemaVersion: Int, harness: AiHarnessStepDto) {
        require(schemaVersion == AiObsLayout.SCHEMA_VERSION) { "Unsupported AI step schemaVersion=$schemaVersion" }
        val turnNumber = harness.rewards.turnNumber
        val ended = harness.isEpisodeEnded()
        val rows = harness.legalRows
        if (ended) {
            require(rows.isEmpty()) { "terminal step must have empty legalRows(got ${rows.size}) actingSeat=${harness.actingSeat} turn=$turnNumber trainingEnded=${harness.trainingEpisodeEnded}" }
            require(harness.policyHead == null) { "terminal step must have null policyHead got=${harness.policyHead}" }
        } else {
            require(rows.isNotEmpty()) { "live step must have non-empty legalRows actingSeat=${harness.actingSeat} perspectiveSeat=${harness.perspectiveSeat} turn=$turnNumber trainingEnded=${harness.trainingEpisodeEnded}" }
            require(harness.policyHead != null) { "live step missing policyHead" }
        }
    }
}
