package com.mhaefele.gridiron.api.ai.dto.packed

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.annotation.JsonUnwrapped
import com.mhaefele.gridiron.api.ai.dto.AiObsLayout
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes
import com.mhaefele.gridiron.shared.LegalActionId

/**
 * One dumped (board, chosen move) example for behavioral cloning.
 *
 * [policy] matches HTTP `…/step/packed` [AiPackedStepPolicyDto]; [@JsonUnwrapped] keeps JSONL
 * flat (`obs` at top level). Soft-mask flags are train-rollout only — not dumped.
 *
 * [chosenCatalogIndex] is the gym Discrete label. Parallel [legalCatalogIndex] /
 * [legalPitchActorLin] / [legalPitchDestLin] are gather keys for finish-B clone masks
 * (not a rich annotation sidecar).
 *
 * [episodeFamily] is dump-stats only (`scenario` | `regular`); clone / pack ignore it.
 * Null on legacy lines (pre-tag dumps) — kind mix puts those steps in **total** only.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class ExpertStepRecord(
    val schemaVersion: Int = AiObsLayout.SCHEMA_VERSION,
    @field:JsonUnwrapped
    val policy: AiPackedStepPolicyDto,
    val chosenLegalActionId: LegalActionId,
    /** Gym Discrete index of [chosenLegalActionId] on the AI pick-one menu. */
    val chosenCatalogIndex: Int,
    /** Legal menu catalog indices (same order as gather pitch lins). */
    val legalCatalogIndex: List<Int>,
    /** Perspective pitch linear per legal (−1 = no actor square). */
    val legalPitchActorLin: List<Int>,
    /** Perspective pitch linear per legal (−1 = no dest). */
    val legalPitchDestLin: List<Int>,
    /** ``scenario`` / ``regular`` for kind-mix; null = legacy untagged dump. */
    val episodeFamily: String? = null,
) {
    init {
        require(schemaVersion == AiObsLayout.SCHEMA_VERSION) { "Unsupported expert schemaVersion=$schemaVersion" }
        require(episodeFamily == null || episodeFamily == EPISODE_FAMILY_SCENARIO || episodeFamily == EPISODE_FAMILY_REGULAR,) { "episodeFamily must be null, '$EPISODE_FAMILY_SCENARIO', or '$EPISODE_FAMILY_REGULAR', got $episodeFamily" }
        require(chosenCatalogIndex in 0 until AiPolicyHeadAxes.GYM_CATALOG_N) { "chosenCatalogIndex=$chosenCatalogIndex out of range" }
        require(legalCatalogIndex.size == legalPitchActorLin.size && legalCatalogIndex.size == legalPitchDestLin.size) { "legal gather arrays size mismatch" }
        require(chosenCatalogIndex in legalCatalogIndex) { "chosenCatalogIndex not in legalCatalogIndex" }
    }

    companion object {
        const val EPISODE_FAMILY_SCENARIO = "scenario"
        const val EPISODE_FAMILY_REGULAR = "regular"
    }
}
