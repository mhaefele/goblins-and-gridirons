package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.model.MatchDiceScript

/**
 * Eval memo key: lesson [ScenarioBankFingerprint] **and** leftover [MatchDiceScript].
 *
 * Fingerprint merge for JSONL ignores dice (reload from [ScenarioBankDiceSeed]); the same
 * board/legals with a different remaining tape can flip Active ↔ Dead.
 */
internal data class ScenarioBankReachabilityKey(
    val fingerprint: ScenarioBankFingerprint,
    val remainingDice: MatchDiceScript?,
)
