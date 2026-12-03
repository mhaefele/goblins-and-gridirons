package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.shared.LegalActionId

/** Cached result of evaluating one [com.mhaefele.gridiron.model.MatchState] under seeded dice. */
internal sealed interface ScenarioBankExpandOutcome {
    /** No legal line from here reaches [com.mhaefele.gridiron.model.TrainingDrillStatus.PASS]. */
    data object Dead : ScenarioBankExpandOutcome

    /** At least one legal from this state reaches PASS under the seeded dice tape. */
    data class Active(
        /** Depth from the learner opening (0 = opening menu). */
        val moveIndex: Int,
        /** Lesson-seat fingerprint for this board (JSONL delta key). */
        val fingerprint: ScenarioBankFingerprint,
        /**
         * True when [com.mhaefele.gridiron.api.ai.training.AbstractTrainingScenario.budgetedActionsStillNeededForPass]
         * is 1 — last budgeted lesson step; stats roll into `disagreeLastStep`.
         */
        val lastBudgetedStep: Boolean,
        /**
         * Per-legal live `passingLegal` vs expand “child reaches PASS” counts at this state.
         * Aggregated into opening stats only for Active nodes — not product deltas.
         */
        val disagree: ScenarioBankDisagreeBucket,
        /** Expand reaches PASS, heuristic did not — ids to add to `passingLegal`. */
        val addPassing: List<LegalActionId>,
        /** Heuristic yes, expand cannot reach PASS — ids to remove from `passingLegal`. */
        val removePassing: List<LegalActionId>,
    ) : ScenarioBankExpandOutcome
}
