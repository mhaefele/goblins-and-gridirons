package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.utils.neighbors
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.board.Board
import com.mhaefele.gridiron.model.board.BoardSquare
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.model.catalog.TeamCard
import com.mhaefele.gridiron.model.pending.ClaimChallenge
import com.mhaefele.gridiron.model.pending.ReplaceChallenge
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.TeamSide

/** Board setup and post-crank validation for one [TrainingScenarioEnum] curriculum episode. */
abstract class AbstractTrainingScenario {
    abstract val scenario: TrainingScenarioEnum

    /** Catalog taxonomy for the Python harness (board vs claim unlock gates). */
    open val family: TrainingScenarioFamily = TrainingScenarioFamily.BOARD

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
     * Use when we want exposure in the training mix but do not yet trust the drill for gating:
     * either the expert/lookahead oracle is incomplete (we do not know the right moves), or
     * placement scatter still produces boards we cannot guarantee are solvable under eval.
     *
     * Required (always false) when [difficultyProxy] is set.
     */
    open val gatesProgress: Boolean = true

    /**
     * When false, [com.mhaefele.gridiron.integration.TrainingScenarioLookaheadTest] and expert
     * export still run lookahead choose→submit but do **not** require [TrainingDrillStatus.PASS]
     * (no trusted oracle yet). Default on unless [difficultyProxy] is set (proxy drills are
     * omitted from the lookahead solve test entirely).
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
     * that is [scenarioCoachTurnWindow].
     */
    open val expectedBudgetedActions: Int = 1

    /**
     * Coach-budgeted actions still required before PASS is reachable this turn.
     * [TrainingScenarios.isPassingScenarioMove] blanks path when
     * ``actionsRemaining <`` this (coach-select menus only). One-shots stay at 1 while live;
     * multi-step drills override via [lessonBudgetedActionsCompleted].
     */
    open fun budgetedActionsStillNeededForPass(state: MatchState): Int {
        if (!hasPassingLessonPath) return 0
        else if (expectedBudgetedActions <= 1) return 1
        else return (expectedBudgetedActions - lessonBudgetedActionsCompleted(state)).coerceAtLeast(0)
    }

    /**
     * PASS unreachable this turn: coach-select and ``needed > actionsRemaining``.
     * Mid-action / Replace / Claim bridges stay live (finish the nest first).
     * Blanks `passingLegal`; [TrainingDrillGrader] sticky-[TrainingDrillStatus.DISTRACTED]
     * when still ON_PATH after play.
     */
    fun isLessonBudgetDoomed(state: MatchState): Boolean {
        val turn = state.currentTurnState
        if (turn.currentPlayerAction != null) return false
        if (turn.pendingDecision is ReplaceChallenge || turn.pendingDecision is ClaimChallenge) return false
        val needed = budgetedActionsStillNeededForPass(state)
        return needed > 0 && needed > turn.actionsRemaining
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
     * still flag rows for sampling; empty path does **not** grade DISTRACTED.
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
     * How a trainer TD on the opening turn grades. [TrainingScenarioGrading] applies this —
     * drills only pick the policy (run-to-score → [TouchdownPassPolicy.RUN_ONLY], claims → NEVER).
     */
    open val touchdownPassPolicy: TouchdownPassPolicy = TouchdownPassPolicy.ANY

    /**
     * When true, a lesson-path submit ([TrainingScenarios.isPassingScenarioMove]) grades PASS.
     * Default: one-shot drills ([expectedBudgetedActions] == 1). Claims turn this off (card/`isPass`).
     */
    open val passOnLessonPathSubmit: Boolean get() = expectedBudgetedActions == 1

    /**
     * Opening-turn score **gain** target (end − [TrainingEpisodeConfig.openingTurnStartScoreUs]).
     * When non-null and the gain is met while the drill is still live,
     * [TrainingScenarioGrading] sticks [TrainingDrillStatus.DISTRACTED] by default (claim
     * wrong-lesson draw), or [TrainingDrillStatus.PASS] when [openingTurnScoreGainGradesPass].
     * Null = no score-threshold grade.
     */
    open fun expectedOpeningTurnPoints(state: MatchState): Int? = null

    /**
     * When true, meeting [expectedOpeningTurnPoints] grades [TrainingDrillStatus.PASS]
     * instead of [TrainingDrillStatus.DISTRACTED]. BlindSpot score oracle.
     */
    open val openingTurnScoreGainGradesPass: Boolean = false

    /**
     * Optional match-level tweaks after the board is placed (challenge tableau, turn number, …).
     * Default leaves [state] unchanged.
     */
    open fun configureEpisode(state: MatchState, trainerSide: TeamSide): MatchState = state

    /**
     * When true, [TrainingScenarios] shuffles claim fillers into empty challenge tableau slots
     * after placement (see [com.mhaefele.gridiron.api.ai.training.claim.ClaimFillerSelector]).
     */
    open val assignsRandomClaimFillers: Boolean = false

    /**
     * Extra opening-menu checks beyond [TrainingScenarios]' default (≥1 legal; ≥1 ``passingLegal``
     * when [hasPassingLessonPath]). Override only for geometry/card invariants the path predicate
     * does not already cover.
     */
    open fun validateBoard(state: MatchState, trainerSide: TeamSide, legals: List<LegalAction>) {}

    /**
     * Placement probe: each [openingActions] landing must still pathfind a scoring Run
     * ([TrainingBoardBuilder.runPathsAfterRelocating] — no dice / no live submit).
     */
    protected fun requireGoalRunFromEachLanding(
        state: MatchState,
        trainerSide: TeamSide,
        openingActions: List<LegalAction>,
        playerAndLanding: (LegalAction) -> Pair<Player, BoardSquare>,
    ) {
        require(openingActions.isNotEmpty()) {
            "${scenario.name}: no opening path rows to probe for a follow-up goal run"
        }
        val setup = TrainingBoardBuilder(state.board)
        val scoringEndZone = trainerSide.opposite()
        for (action in openingActions) {
            val (player, land) = playerAndLanding(action)
            val paths = setup.runPathsAfterRelocating(player, land, setup.runPathEndsInEndZone(scoringEndZone))
            require(paths.isNotEmpty()) {
                "${scenario.name}: after ${action::class.simpleName} (${action.id.value}) " +
                    "no Run into the $scoringEndZone end zone from ${land.coordinate}"
            }
        }
    }

    /**
     * Lesson-path move (``passingLegal``): on the way to drill PASS, including intermediates.
     * Does **not** grade by itself — [TrainingScenarioGrading.finalDrillStatus] owns PASS.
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
     * soft-masked by [TrainingScenarios.isSoftMaskScenarioMove]. Default none.
     */
    open fun isAdditionalSoftMaskMove(action: LegalAction, state: MatchState, trainerSide: TeamSide, isOpeningMove: Boolean): Boolean = false

    /**
     * Scenario-specific PASS (card banked, succeeds-on-attempt focus click, Clean Sweep trio, …).
     * TD / lesson-path PASS are owned by [TrainingScenarioGrading] via [touchdownPassPolicy] /
     * [passOnLessonPathSubmit] — do not re-encode those here.
     */
    open fun isPass(before: MatchState, after: MatchState, action: LegalAction): Boolean = false

    /**
     * Sticky [TrainingDrillStatus.DISTRACTED] on this submit (draw) — e.g. early Clean Sweep
     * dice miss that pollutes the trio. Default none; [isPass] wins when both could apply.
     */
    open fun isLessonPathDistracted(before: MatchState, after: MatchState, action: LegalAction, pathPassing: Boolean): Boolean = false

    /** [MatchState.trainingEpisode] must be set on every scenario match. */
    protected fun requireTrainingEpisode(state: MatchState): TrainingEpisodeConfig =
        state.trainingEpisode ?: error("${scenario.name}: trainingEpisode required")

    protected fun trainerSide(state: MatchState): TeamSide = requireTrainingEpisode(state).trainerSide

    /**
     * Board-family difficulty scatter (opponent first, then trainer).
     * Claim drills use a different order in [com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario.buildBoard]
     * (trainer first + throw-range / isolate guards) — keep those policies separate on purpose.
     */
    protected fun scatterDifficultyExtras(
        setup: TrainingBoardBuilder,
        trainerSide: TeamSide,
        difficulty: Int,
        opponentAvoid: Collection<BoardSquare> = emptyList(),
        trainerAvoid: Collection<BoardSquare> = emptyList(),
    ) {
        setup.scatterRemainingReserves(trainerSide.opposite(), maxPlayers = difficulty, avoid = opponentAvoid)
        setup.scatterRemainingReserves(trainerSide, maxPlayers = difficulty, avoid = trainerAvoid)
    }

    /**
     * Opponent carrier within 0..2 rows of [carrierNearEndZone] + trainer adjacent; clear around
     * for difficulty scatter. Used by [StripAndScoreTrainingScenario] and deny-carrier drills.
     */
    protected fun buildAdjacentCarrierBlockBoard(
        setup: TrainingBoardBuilder,
        trainerSide: TeamSide,
        carrierNearEndZone: TeamSide,
        difficulty: Int,
    ) {
        val ballHolder = setup.placeRandomPlayerWithBall(
            trainerSide.opposite(),
            setup.withinRowsOf(carrierNearEndZone, 0..2, excludeEndZone = true),
        )
        setup.placeRandomReserve(trainerSide, setup.emptyAdjacentSquares(ballHolder.square))
        val clearAround = ballHolder.adjacentSquares()
        scatterDifficultyExtras(setup, trainerSide, difficulty, opponentAvoid = clearAround, trainerAvoid = clearAround)
    }

    /** Lesson-path / soft-mask: Block the adjacent opponent ball carrier. */
    protected fun isAdjacentCarrierBlock(
        action: LegalAction,
        state: MatchState,
        trainerSide: TeamSide,
    ): Boolean {
        val carrier = opponentBallCarrierOrNull(state, trainerSide) ?: return false
        val carrierCoord = state.board.findSquare(carrier.id).coordinate
        return action is LegalAction.Block && action.destination == carrierCoord
    }

    protected fun runsIntoEndZone(legals: List<LegalAction>, board: Board, endZone: TeamSide): Boolean =
        legals.filterIsInstance<LegalAction.Run>().any { run ->
            board.squareAt(run.path.squares.last()).isEndZone(endZone)
        }

    /** Trainer's on-pitch ball carrier, or null when the ball has already left (follow-up menus). */
    protected fun trainerBallCarrierOrNull(state: MatchState, trainerSide: TeamSide): Player? =
        state.board.players.values.singleOrNull { it.team == trainerSide && it.heldBallId != null }

    /**
     * Trainer's on-pitch ball carrier. Throws when absent — missing carrier is a broken drill
     * setup. Soft-mask / PASS predicates use [trainerBallCarrierOrNull] instead.
     */
    protected fun trainerBallCarrier(state: MatchState, trainerSide: TeamSide): Player =
        trainerBallCarrierOrNull(state, trainerSide) ?: error("${scenario.name}: no trainer ball carrier on board")

    protected fun opponentBallCarrierOrNull(state: MatchState, trainerSide: TeamSide): Player? =
        state.board.players.values.singleOrNull { it.team == trainerSide.opposite() && it.heldBallId != null }

    protected fun opponentBallCarrier(state: MatchState, trainerSide: TeamSide): Player =
        opponentBallCarrierOrNull(state, trainerSide) ?: error("${scenario.name}: no opponent ball carrier on board")

    protected fun isBlockOnThemBallCarrier(action: LegalAction, board: Board, trainerSide: TeamSide): Boolean {
        if (action !is LegalAction.Block) return false
        else {
            val targetId = board.squareAt(action.destination).playerId ?: return false
            val target = board.players[targetId] ?: return false
            return target.team == trainerSide.opposite() && target.holdsBall()
        }
    }

    protected fun isRunOntoLooseBall(action: LegalAction, board: Board, trainerSide: TeamSide): Boolean {
        if (board.players.values.any { it.team == trainerSide && it.holdsBall() }) return false
        else {
            val dest = movementDestination(action) ?: return false
            val square = board.squareAt(dest)
            return square.looseBallId != null && square.playerId == null
        }
    }

    /** Any [LegalAction.Throw] by the trainer's on-pitch ball carrier. */
    protected fun isTrainerBallCarrierThrow(action: LegalAction, state: MatchState, trainerSide: TeamSide): Boolean {
        if (action !is LegalAction.Throw) return false
        else {
            val carrier = trainerBallCarrierOrNull(state, trainerSide) ?: return false
            return action.playerId == carrier.id
        }
    }

    protected fun isThrowToScoringEndZone(action: LegalAction, board: Board, trainerSide: TeamSide): Boolean {
        val dest = when (action) {
            is LegalAction.Throw -> action.targetCoordinate
            else                 -> return false
        }
        return isOpponentEndZone(board, dest, trainerSide)
    }

    /** Scoring end zone for [trainerSide] (the opposition's end zone). */
    protected fun isOpponentEndZone(board: Board, coordinate: Coordinate, trainerSide: TeamSide): Boolean =
        board.squareAt(coordinate).isEndZone(trainerSide.opposite())

    protected fun movementDestination(action: LegalAction): Coordinate? =
        when (action) {
            is LegalAction.Run        -> action.path.squares.last()
            is LegalAction.DeclareRun -> action.targetCoordinate
            is LegalAction.Sidestep   -> action.path.squares.last()
            else                      -> null
        }

    protected fun looseBallGuardSquares(board: Board, trainerSide: TeamSide): Set<Coordinate> {
        val ballSquare = board.allSquares().firstOrNull { it.looseBallId != null && it.playerId == null }
            ?: return emptySet()
        val opp = trainerSide.opposite()
        return neighbors(ballSquare, board)
            .filter { square ->
                val id = square.playerId ?: return@filter false
                board.players[id]?.team == opp
            }
            .map { it.coordinate }
            .toSet()
    }
}
