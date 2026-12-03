package com.mhaefele.gridiron.api.testonly

import com.mhaefele.gridiron.game.dice.dto.BlockDieFace
import jakarta.validation.constraints.NotEmpty

/** Body for `POST /api/matches/{matchId}/test/dice/d6` or `.../d8`. */
data class QueueDiceValuesRequest(
    @field:NotEmpty
    val values: List<Int>,
)

/** Body for `POST /api/matches/{matchId}/test/dice/block`. */
data class QueueBlockDiceRequest(
    @field:NotEmpty
    val values: List<BlockDieFace>,
)
