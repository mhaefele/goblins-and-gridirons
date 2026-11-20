package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.api.dto.response.LegalAction

/**
 * One harness legal row — GUI-shaped [LegalAction] plus train stamps and gym catalog index.
 *
 * Policy samples [catalogIndex] in `Discrete(GYM_CATALOG_N)`; resolve matches that index to
 * a row and submits [action].id. Menu family is on [AiHarnessStepDto.menuFamily], not per row.
 * Sidecars / richer row meta are TODO (`ai/PPO_STRATEGY.md` § Next model upgrades).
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
     * On the lesson path toward drill PASS (may be an intermediate step).
     * Not the grade itself — [TrainingDrillStatus] / trainingOutcome own that.
     * Soft-mask defaults to this set; choice drills may widen [softMaskLegal] with fail distractors.
     */
    val passingLegal: Boolean = false,
    /**
     * Soft-mask logit bias (train sampling tilt) — lesson path, optionally plus fail distractors.
     * Does **not** remove other legal rows. Remap onto catalog logits in Python — not a policy feature.
     */
    val softMaskLegal: Boolean = false,
)
