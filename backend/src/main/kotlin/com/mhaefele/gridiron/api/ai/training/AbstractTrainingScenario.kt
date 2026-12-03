package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.catalog.TeamCard
import com.mhaefele.gridiron.shared.TeamSide

/**
 * Board setup and post-crank validation for one [TrainingScenarioEnum] curriculum episode.
 *
 * ## Package invariants (curriculum)
 *
 * Scripts expose **path** ([isPassingScenarioMove]), **soft-mask extras**
 * ([isAdditionalSoftMaskMove]), and **PASS predicates** ([isPass] / TD policy / score target).
 * [TrainingDrillGrader] owns sticky status writes; [TrainingScenarios] owns open + after-hooks.
 * Outside code reads finished / PASS from [MatchState] — not `drillStatus` clocks, and not by
 * injecting [TrainingScenarios] as a terminal oracle.
 *
 * 1. **Lookahead can PASS** when [lookaheadSolveEval] is true — fat LA choose→submit must
 *    [MatchState.isTrainingLessonPass] (LookaheadTest / expert export). Default on for non-proxy.
 * 2. **Gated ⇒ solvable** — [gatesProgress] true implies [lookaheadSolveEval] true, except the
 *    explicit allowlist in [TrainingScenarios] (Keep Running / All Hands). BlindSpot SCORE is
 *    gated and must solve.
 * 3. **Proxy ⇒ not gated** — [difficultyProxy] non-null requires [gatesProgress] false (wired).
 * 4. **Exposure opt-out** — [gatesProgress] / [lookaheadSolveEval] false for drills we train but
 *    do not trust to gate or require LA PASS (Star Turn, Clean Sweep, BlindSpot exposure, …).
 * 5. **Path vs exposure** — [hasPassingLessonPath] false ⇒ no ``passingLegal`` / PATH_EMPTY;
 *    soft-mask may still teach (SoftMaskWalkTest).
 * 6. **Open surface** — after open, trainer has ≥1 legal; when [hasPassingLessonPath], ≥1
 *    ``passingLegal`` (plus [validateBoard] extras).
 */
internal abstract class AbstractTrainingScenario {
    abstract val scenario: TrainingScenarioEnum

    /** Catalog taxonomy for the Python harness (board vs claim unlock gates). */
    open val family: TrainingScenarioFamily = TrainingScenarioFamily.BOARD

    /**
     * How [TrainingScenarios.openScenario] builds this drill's opening board.
     * Default [TrainingSetupKind.BOARD_PLACE]; claim / BlindSpot abstracts override.
     */
    open val setupKind: TrainingSetupKind = TrainingSetupKind.BOARD_PLACE

    /**
     * When non-null, curriculum difficulty is stored/read under this scenario's name
     * (e.g. bounce tracks loose-ball run). The harness skips scenario-specific after-eval on
     * this drill; difficulty follows the proxy target instead.
     *
     * Must pair with [gatesProgress] = false — proxy drills are never curriculum gates.
     */
    open val difficultyProxy: TrainingScenarioEnum? = null

    /**
     * When false, the harness still trains, evals, and bumps difficulty on this drill but
     * excludes it from curriculum unlock gates (lead pack, claim unlock, scenario_a/b, full-game).
     *
     * Use when we want exposure in the training mix but do not yet trust the drill for gating.
     * Required false when [difficultyProxy] is set. Gated drills must be LA-solvable — see class
     * invariants ([lookaheadSolveEval]).
     */
    open val gatesProgress: Boolean = true

    /**
     * When true, [com.mhaefele.gridiron.integration.TrainingScenarioLookaheadTest] and expert
     * export require [TrainingDrillStatus.PASS] from real lookahead. Default on unless
     * [difficultyProxy] is set (proxies omitted from the solve test). Opt out only for clear
     * exposure / untrusted-oracle exceptions (class invariants).
     */
    open val lookaheadSolveEval: Boolean get() = difficultyProxy == null

    /**
     * Trainer-roster gate for scenario match creation. Default accepts every team; ability drills
     * override to require Pinpoint Passer, Enforcer, Second Swing, etc.
     */
    open val trainerTeamFilter: (TeamCard) -> Boolean = { true }

    /**
     * After the first crank, [TrainingScenarios] keeps calling this and playing the returned
     * legal until null (stop). Held-check drills return the Block/Throw once, then null once
     * the held window is open. Default none.
     *
     * Suffix curriculum ([scriptedPrefixLength]) is a sibling auto-advance on the PASS path —
     * do not encode it here; [TrainingScenarios] plays those rows after the opening surface is parked.
     */
    open fun pickPlacementAdvanceMove(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>): LegalAction? = null

    /**
     * When non-null, [TrainingScenarios] stamps this onto [MatchState.dice] for crank + held-check
     * primes so those windows open reliably (production + export).
     */
    open fun placementDiceScript(): MatchDiceScript? = null

    abstract fun buildBoard(setup: TrainingBoardBuilder, trainerSide: TeamSide, difficulty: Int)

    /**
     * Lesson-path length / lookahead solve budget before [TrainingDrillStatus.PASS]
     * (Keep Running = 3, Marked Run = 2, one-shots = 1). Not the coach-turn episode window —
     * that is [com.mhaefele.gridiron.model.TrainingEpisodeConfig.coachTurnWindow].
     */
    open val expectedBudgetedActions: Int = 1

    /**
     * Coach-budgeted actions still required before PASS is reachable this turn.
     * One-shots stay at 1 while live; multi-step drills override via [lessonBudgetedActionsCompleted].
     * [TrainingDrillGrader] owns the budget-doom sticky write from this number — not a path stamp.
     */
    open fun budgetedActionsStillNeededForPass(state: MatchState): Int {
        if (!hasPassingLessonPath) return 0
        else if (expectedBudgetedActions <= 1) return 1
        else return (expectedBudgetedActions - lessonBudgetedActionsCompleted(state)).coerceAtLeast(0)
    }

    /**
     * How many of [expectedBudgetedActions] are already done toward PASS this turn.
     * Default: non-free [TurnState.actionsThisTurn] size — override when chaff (Reserves, …)
     * must not count as lesson progress (Keep Running counts Runs only, …).
     */
    protected open fun lessonBudgetedActionsCompleted(state: MatchState): Int =
        state.currentTurnState.actionsThisTurn.count { !it.isFree }

    /**
     * When false, exposure-only board: no lesson path (`passingLegal` stays empty). Soft-mask may
     * still flag rows for sampling; empty path does **not** grade [TrainingDrillStatus.PATH_EMPTY].
     * [com.mhaefele.gridiron.integration.TrainingScenarioPassingPathTest] skips these;
     * [com.mhaefele.gridiron.integration.TrainingScenarioSoftMaskWalkTest] covers them.
     */
    open val hasPassingLessonPath: Boolean = true

    /**
     * How many lesson steps to play out before handing the seat to the learner (suffix curriculum).
     * Default: d0 leaves 1 step, d1 leaves 2, … up to [expectedBudgetedActions]; one-shot /
     * exposure boards → 0. [TrainingScenarios] plays live [isPassingScenarioMove] rows (same
     * mutator path as [pickPlacementAdvanceMove]); a dead path fails placement — no walk-back.
     */
    open fun scriptedPrefixLength(difficulty: Int): Int =
        if (expectedBudgetedActions <= 1 || !hasPassingLessonPath) {
            0
        } else {
            (expectedBudgetedActions - minOf(expectedBudgetedActions, difficulty + 1)).coerceAtLeast(0)
        }

    /**
     * How a trainer TD on the opening turn grades. [TrainingDrillGrader] applies this —
     * drills only pick the policy (run-to-score → [TouchdownPassPolicy.RUN_ONLY], claims → NEVER).
     */
    open val touchdownPassPolicy: TouchdownPassPolicy = TouchdownPassPolicy.ANY

    /**
     * When true, a lesson-path submit ([TrainingScenarios.isPassingLegal]) grades PASS.
     * Default: one-shot drills ([expectedBudgetedActions] == 1). Claims turn this off (card/`isPass`).
     */
    open val passOnLessonPathSubmit: Boolean get() = expectedBudgetedActions == 1

    /**
     * Opening-turn score **gain** target (end − [TrainingEpisodeConfig.openingTurnStartScoreUs]).
     * When non-null and the gain is met while the drill is still live,
     * [TrainingDrillGrader] sticks [TrainingDrillStatus.WRONG_LESSON] by default (claim
     * wrong-lesson draw), or [TrainingDrillStatus.PASS] when [openingTurnScoreGainGradesPass].
     * Null = no score-threshold grade.
     */
    open fun expectedOpeningTurnPoints(state: MatchState): Int? = null

    /**
     * When true, meeting [expectedOpeningTurnPoints] grades [TrainingDrillStatus.PASS]
     * instead of [TrainingDrillStatus.WRONG_LESSON]. BlindSpot score oracle.
     */
    open val openingTurnScoreGainGradesPass: Boolean = false

    /**
     * Optional match-level tweaks after the board is placed (challenge tableau, turn number, …).
     * Default leaves [state] unchanged.
     */
    open fun configureEpisode(state: MatchState, trainerSide: TeamSide): MatchState = state

    /**
     * Extra opening-menu checks beyond [TrainingScenarios]' default (≥1 legal; ≥1 ``passingLegal``
     * when [hasPassingLessonPath]). Override only for geometry/card invariants the path predicate
     * does not already cover.
     */
    open fun validateBoard(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>) {}

    /**
     * Lesson-path move (``passingLegal``): on the way to drill PASS, including intermediates.
     * Does **not** grade by itself — [TrainingDrillGrader.afterSubmit] owns PASS.
     *
     * [TrainingScenarios] applies episode gates, then delegates here. [isOpeningMove] is true when
     * no budgeted action has started yet (empty ``actionsThisTurn`` and no open player-action).
     * Multi-step drills branch on it; claim one-shots use live mid-turn predicates. Board one-shots
     * may still see a frozen-id follow-up that re-enters with ``isOpeningMove=true`` (smell — TODO
     * on that gate in [TrainingScenarios]).
     */
    open fun isPassingScenarioMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean = false

    /**
     * Soft-mask rows beyond the lesson path (intentional fail distractors). Path rows are already
     * soft-masked by [TrainingScenarios.isSoftMaskLegal]. Default none.
     */
    open fun isAdditionalSoftMaskMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean = false

    /**
     * Scenario-specific PASS (card banked, succeeds-on-attempt focus click, Clean Sweep trio, …).
     * TD / lesson-path PASS are owned by [TrainingDrillGrader] via [touchdownPassPolicy] /
     * [passOnLessonPathSubmit] — do not re-encode those here.
     */
    open fun isPass(before: MatchState, after: MatchState, action: LegalAction): Boolean = false

    /**
     * Sticky [TrainingDrillStatus.LEFT_PATH] on this submit (draw) — e.g. early Clean Sweep
     * dice miss that pollutes the trio. Default none; [isPass] wins when both could apply.
     */
    open fun isLessonPathDistracted(before: MatchState, after: MatchState, action: LegalAction, pathPassing: Boolean): Boolean = false

    /** [MatchState.trainingEpisode] must be set on every scenario match. */
    protected fun requireTrainingEpisode(state: MatchState): TrainingEpisodeConfig =
        state.trainingEpisode ?: error("${scenario.name}: trainingEpisode required")

    protected fun trainerSide(state: MatchState): TeamSide = requireTrainingEpisode(state).trainerSide
}
