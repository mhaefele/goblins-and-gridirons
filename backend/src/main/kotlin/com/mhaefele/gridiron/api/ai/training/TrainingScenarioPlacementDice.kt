package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.shared.Direction

/** Deterministic [MatchDiceScript] tapes for scenario placement (crank + held-check primes). */
object TrainingScenarioPlacementDice {
    /** Failed throw check — Pinpoint Passer / Do-Over held reroll window. */
    val FAILED_SHORT_THROW: MatchDiceScript = MatchDiceScript(
        d6 = List(48) { 1 },
        d8 = List(16) { Direction.S.d8Value },
        block = List(8) { BlockDieFace.MISS },
    )

    /** OS block pool without Smash — keep vs re-roll is unambiguous (re-roll). */
    val SECOND_SWING_BLOCK: MatchDiceScript = MatchDiceScript(
        d6 = List(24) { 6 },
        d8 = List(16) { Direction.S.d8Value },
        block = List(16) { BlockDieFace.MISS },
    )
}
