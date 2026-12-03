package com.mhaefele.gridiron.api.ai.training

/**
 * How [TrainingScenarios.openScenario] builds the opening board — open-path kind only.
 *
 * Not a collapse of catalog booleans ([AbstractTrainingScenario.gatesProgress] /
 * [AbstractTrainingScenario.lookaheadSolveEval] stay separate harness knobs).
 */
internal enum class TrainingSetupKind {
    /** [AbstractTrainingScenario.buildBoard] + scatter / crank / optional held primes. */
    BOARD_PLACE,

    /** Claim drills: place board, then [claim.ClaimEpisodeOpener] parks forced replace. */
    CLAIM_REPLACE_PARK,

    /** BlindSpot SCORE/EXPOSURE: hydrate bank dump (no [AbstractTrainingScenario.buildBoard]). */
    BLINDSPOT_HYDRATE,
}
