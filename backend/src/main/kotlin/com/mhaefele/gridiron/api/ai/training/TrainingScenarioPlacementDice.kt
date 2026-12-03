package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.model.MatchDiceSupply

/** Deterministic [MatchDiceScript] tapes for scenario placement (crank + held-check primes). */
internal object TrainingScenarioPlacementDice {
    /** Failed throw check — Pinpoint Passer / Do-Over held reroll window. */
    val FAILED_SHORT_THROW: MatchDiceScript = MatchDiceScript.terrible()

    /**
     * OS block pool without Smash — keep vs re-roll is unambiguous (re-roll).
     * Mixed: queued high D6 (armor / follow-ups) + MISS blocks — cannot be a single forever supply.
     */
    val SECOND_SWING_BLOCK: MatchDiceScript = MatchDiceScript(
        supply = MatchDiceSupply.QUEUED,
        d6 = List(24) { 6 },
        block = List(16) { BlockDieFace.MISS },
    )
}
