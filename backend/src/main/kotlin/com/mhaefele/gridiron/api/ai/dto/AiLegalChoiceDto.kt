package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.api.dto.response.LegalAction

/**
 * One harness legal row — GUI-shaped [LegalAction] plus train stamps and gym catalog index.
 *
 * Policy samples [catalogIndex] in `Discrete(GYM_CATALOG_N)`; resolve matches that index to
 * a row and submits [action].id. Menu family is on [AiHarnessStepDto.policyHead], not per row.
 * Sidecars / richer row meta are TODO (`ai/action-heads/PLAN.md` per-move metadata).
 */
data class AiLegalChoiceDto(
    val action: LegalAction,
    /**
     * Gym Discrete index in `0 .. GYM_CATALOG_N-1` ([AiPolicyHeadAxes]).
     * Server-owned encoding — Python must not re-derive band math.
     */
    val catalogIndex: Int,
    /**
     * Perspective pitch linear `0 .. 164` for spatial gather (finish-B); **-1** = no square
     * (bench / non-geometry). Not a padded-menu annotation sidecar — gather keys only.
     */
    val pitchActorLin: Int = -1,
    /** Perspective pitch linear for dest / Ball Guard; **-1** when the move has no board dest. */
    val pitchDestLin: Int = -1,
    /**
     * Would grade [TrainingDrillStatus.PASS] on the opening coach turn.
     * Choice drills may flag a strict PASS subset while [softMaskLegal] covers a wider class.
     */
    val passingLegal: Boolean = false,
    /**
     * Rows that receive soft-mask logit bias (train sampling tilt). Does **not** remove other
     * legal rows. Remap onto catalog logits in Python — not a policy feature.
     */
    val softMaskLegal: Boolean = false,
)
