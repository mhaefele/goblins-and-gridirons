package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.ClaimFillerSelector
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.PlayerActionExecutor
import com.mhaefele.gridiron.game.dice.DiceRoller
import com.mhaefele.gridiron.game.dice.DiceRollerContext
import com.mhaefele.gridiron.game.dice.ScriptedDiceRoller
import com.mhaefele.gridiron.game.legalmoves.LegalMovesGenerator
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.game.turn.TurnEngine
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.TurnState
import com.mhaefele.gridiron.model.board.BoardSquare
import com.mhaefele.gridiron.model.board.Player
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.catalog.MoveValue
import com.mhaefele.gridiron.model.pending.RegularPlayerAction
import com.mhaefele.gridiron.model.pending.ReplaceChallenge
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.LegalActionId
import com.mhaefele.gridiron.shared.PlayerActionStep
import com.mhaefele.gridiron.shared.PreTurnStep
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import com.mhaefele.gridiron.shared.TurnPhase
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Component
import kotlin.math.abs

/**
 * Curriculum scenario scripts + placement. Injects every [AbstractTrainingScenario] bean and
 * looks them up by [TrainingScenarioEnum].
 *
 * [openScenario] builds a match ready for the trainer's first decision (see steps in [tryPlacement]).
 * Callers persist via [com.mhaefele.gridiron.api.MatchGame.createScenarioMatch] — scenarios
 * never go through [com.mhaefele.gridiron.api.MatchGame.startMatch].
 */
@Component
class TrainingScenarios(
    implementations: List<AbstractTrainingScenario>,
    private val turnEngine: TurnEngine,
    private val playerActionExecutor: PlayerActionExecutor,
    private val diceRollerContext: DiceRollerContext,
    private val dice: DiceRoller,
    private val legalMovesGenerator: LegalMovesGenerator,
    /** @Lazy — [TrainingSolvableMoveSearch] already depends on this facade. */
    @Lazy private val solvableSoftMask: TrainingSolvableMoveSearch,
) {
    private val byKind: Map<TrainingScenarioEnum, AbstractTrainingScenario> =
        implementations.associateBy { it.scenario }.also { map ->
            require(map.size == TrainingScenarioEnum.entries.size) { "Expected one AbstractTrainingScenario bean per TrainingScenarioEnum " + "(got ${map.size} for keys ${map.keys}; beans=${implementations.map { it::class.simpleName }})" }
            implementations.forEach { impl ->
                if (impl.difficultyProxy != null) {
                    require(!impl.gatesProgress) { "${impl.scenario}: difficultyProxy drills must set gatesProgress=false" }
                }
            }
        }

    fun implementation(kind: TrainingScenarioEnum): AbstractTrainingScenario = byKind.getValue(kind)

    /** Catalog for the Python harness — enum order, family, optional difficulty proxy. */
    fun catalogEntries(): List<TrainingScenarioCatalogEntry> =
        TrainingScenarioEnum.entries.map { kind ->
            val impl = byKind.getValue(kind)
            TrainingScenarioCatalogEntry(
                name = kind,
                family = impl.family,
                difficultyProxy = impl.difficultyProxy,
                gatesProgress = impl.gatesProgress,
            )
        }

    /**
     * Episode opening coach turn — training soft-mask / PASS / search gates live here, not inside
     * [com.mhaefele.gridiron.game.opponent.search.DeterministicActionSearch].
     */
    fun isTrainerOpeningTurn(state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        return state.progress.turnNumber == episode.openingTurnNumber && state.currentTurnState.activeCoach == episode.trainerSide
    }

    /**
     * Soft-mask (``softMaskLegal``): lesson path ∪ [AbstractTrainingScenario.isAdditionalSoftMaskMove].
     * Non-scenario matches have no episode — flags stay false.
     */
    fun isSoftMaskScenarioMove(action: LegalAction, state: MatchState): Boolean {
        if (isPassingScenarioMove(action, state)) return true
        else {
            val episode = state.trainingEpisode ?: return false
            if (!episode.drillStatus.isInProgress) return false
            else if (!isTrainerOpeningTurn(state)) return false
            else {
                val script = implementation(episode.scenario)
                return script.isAdditionalSoftMaskMove(action, state, episode.trainerSide, isOpeningPlayerPick(state))
            }
        }
    }

    /**
     * Soft-mask id set for this legal menu (AI mapper). Solvable-search ids when they own the
     * menu; else heuristic [isSoftMaskScenarioMove] over [actions].
     */
    fun softMaskLegalIdsForMenu(state: MatchState, actions: List<LegalAction>): Set<LegalActionId> {
        if (actions.isEmpty()) return emptySet()
        else {
            val solvableIds = solvableSoftMask.softMaskIds(state, actions)
            if (solvableIds != null && solvableIds.isNotEmpty()) return solvableIds
            else return actions.filter { isSoftMaskScenarioMove(it, state) }.map { it.id }.toSet()
        }
    }

    /**
     * True when no budgeted action has started (empty ``actionsThisTurn``, no open player-action).
     * Passed into [AbstractTrainingScenario.isPassingScenarioMove] as ``isOpeningMove``.
     */
    fun isOpeningPlayerPick(state: MatchState): Boolean =
        state.currentTurnState.actionsThisTurn.isEmpty() && state.currentTurnState.currentPlayerAction == null

    /**
     * Lesson-path (``passingLegal``): episode gates + one-shot frozen-id follow-up, then
     * [AbstractTrainingScenario.isPassingScenarioMove].
     */
    fun isPassingScenarioMove(action: LegalAction, state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (!episode.drillStatus.isInProgress) return false
        else if (!isTrainerOpeningTurn(state)) return false
        else {
            val script = implementation(episode.scenario)
            val isOpeningMove = isOpeningPlayerPick(state)
            // TODO: undo frozen-id follow-up. Lying isOpeningMove=true + id membership is a smell;
            // prefer a real mid-turn path predicate (or drop freeze). Allowlist =
            // [FROZEN_OPENING_PASSING_ID_FOLLOW_UP] (board one-shots that freeze on a true first pick).
            if (!isOpeningMove && state.currentTurnState.currentPlayerAction == null && episode.scenario in FROZEN_OPENING_PASSING_ID_FOLLOW_UP) {
                val ids = episode.openingPassingActionIds
                if (ids != null) {
                    if (action.id.value !in ids) return false
                    else return script.isPassingScenarioMove(action, state, episode.trainerSide, isOpeningMove = true)
                } else {
                    return script.isPassingScenarioMove(action, state, episode.trainerSide, isOpeningMove = false)
                }
            } else {
                return script.isPassingScenarioMove(action, state, episode.trainerSide, isOpeningMove)
            }
        }
    }

    /**
     * Freeze opening lesson-path ids ([TrainingEpisodeConfig.openingPassingActionIds]) on the
     * first opening player-action menu (skips replace / mid-player-action / already frozen).
     * Idempotent. Used so one-shot follow-ups can still recognize the path after distractors.
     */
    fun freezeOpeningPassingIdsIfNeeded(state: MatchState, legals: List<LegalAction>): MatchState {
        val episode = state.trainingEpisode ?: return state
        if (episode.openingPassingActionIds != null) return state
        if (episode.scenario !in FROZEN_OPENING_PASSING_ID_FOLLOW_UP) return state
        if (!episode.drillStatus.isInProgress) return state
        if (!isTrainerOpeningTurn(state)) return state
        if (state.currentTurnState.currentPlayerAction != null) return state
        if (state.currentTurnState.pendingDecision is ReplaceChallenge) return state
        if (state.currentTurnState.actionsThisTurn.isNotEmpty()) return state
        val script = implementation(episode.scenario)
        val ids = legals
            .filter { script.isPassingScenarioMove(it, state, episode.trainerSide, isOpeningMove = true) }
            .map { it.id.value }
            .toSet()
        return state.copy(trainingEpisode = episode.copy(openingPassingActionIds = ids))
    }

    /**
     * Path-track refresh on a live menu: [ON_PATH] → sticky [DISTRACTED] (draw) when
     * ``passingLegal`` hits 0 after only path clicks. Exposure boards unchanged.
     */
    fun refreshPathTrackForMenu(state: MatchState, legals: List<LegalAction>): MatchState {
        val episode = state.trainingEpisode ?: return state
        if (episode.drillStatus != TrainingDrillStatus.ON_PATH) return state
        if (!isTrainerOpeningTurn(state)) return state
        if (!implementation(episode.scenario).hasPassingLessonPath) return state
        if (legals.isEmpty()) return state
        if (legals.any { isPassingScenarioMove(it, state) }) return state
        return state.copy(trainingEpisode = episode.copy(drillStatus = TrainingDrillStatus.DISTRACTED))
    }

    /**
     * Freeze opening path ids, refresh path track ([ON_PATH]→[DISTRACTED] when dry), and at
     * play-end sticky-finalize unfinished live grades ([TrainingEpisodeEnd.finalizeDrillStatusAtPlayEnd]).
     */
    fun applyLessonPathMenuInvariants(state: MatchState, legals: List<LegalAction>): MatchState {
        var next = freezeOpeningPassingIdsIfNeeded(state, legals)
        next = refreshPathTrackForMenu(next, legals)
        val episode = next.trainingEpisode ?: return next
        if (episode.drillStatus.isFinal) return next
        if (!TrainingEpisodeEnd.trainingEpisodeEnded(next) && !next.isGameEnded()) return next
        val finalized = TrainingEpisodeEnd.finalizeDrillStatusAtPlayEnd(episode)
        if (finalized === episode) return next
        return next.copy(trainingEpisode = finalized)
    }

    /**
     * Apply path-track + scenario final grade after one submit.
     * Caller must only invoke when [MatchState.trainingEpisode] is set.
     */
    fun updatedTrainingEpisode(before: MatchState, after: MatchState, action: LegalAction): TrainingEpisodeConfig {
        val episode = requireNotNull(after.trainingEpisode) { "updatedTrainingEpisode requires trainingEpisode" }
        val script = implementation(episode.scenario)
        if (!episode.drillStatus.isInProgress || !isTrainerOpeningTurn(before)) {
            return TrainingScenarioGrading.afterDrillStatusUpdate(script, after, episode)
        } else {
            val wasPassing = isPassingScenarioMove(action, before)
            val afterTrack = episode.copy(drillStatus = trackAfterSubmit(episode.drillStatus, wasPassing, script.hasPassingLessonPath))
            val afterForGrade = after.copy(trainingEpisode = afterTrack)
            val finalGrade = TrainingScenarioGrading.finalDrillStatus(script, before, afterForGrade, action, pathPassing = wasPassing)
            val graded = when (finalGrade) {
                TrainingDrillStatus.PASS,
                TrainingDrillStatus.DISTRACTED,
                TrainingDrillStatus.FAIL,
                     -> afterTrack.copy(drillStatus = finalGrade)
                else -> afterTrack
            }
            return TrainingScenarioGrading.afterDrillStatusUpdate(script, after, graded)
        }
    }

    /**
     * Submit transition for path drills: non-`passingLegal` → [OFF_PATH]; otherwise keep
     * [ON_PATH] / [PATH_DRIED] / [OFF_PATH]. Exposure stays [EXPOSURE].
     */
    internal fun trackAfterSubmit(
        current: TrainingDrillStatus,
        wasPassing: Boolean,
        hasPassingLessonPath: Boolean,
    ): TrainingDrillStatus {
        if (!hasPassingLessonPath) return TrainingDrillStatus.EXPOSURE
        else if (!current.isInProgress) return current
        else if (current == TrainingDrillStatus.OFF_PATH) return TrainingDrillStatus.OFF_PATH
        else return if (wasPassing) {
            when (current) {
                TrainingDrillStatus.PATH_DRIED -> TrainingDrillStatus.PATH_DRIED
                else                           -> TrainingDrillStatus.ON_PATH
            }
        } else {
            TrainingDrillStatus.OFF_PATH
        }
    }

    /**
     * Build a scenario match and retry until [validateOpeningMenu] passes.
     * [difficulty] (0–5) caps extra scattered reserves after scripted pieces.
     */
    fun openScenario(
        blank: MatchState,
        trainerSide: TeamSide,
        scenario: TrainingScenarioEnum,
        difficulty: Int = 0,
        episodeMode: TrainingEpisodeMode = TrainingEpisodeMode.TRAIN,
        maxPlacementAttempts: Int = MAX_PLACEMENT_ATTEMPTS,
    ): MatchState {
        require(difficulty in 0..5) { "difficulty must be 0–5, was $difficulty" }
        require(maxPlacementAttempts in 1..MAX_PLACEMENT_ATTEMPTS) { "maxPlacementAttempts must be 1–$MAX_PLACEMENT_ATTEMPTS, was $maxPlacementAttempts" }
        require(blank.config.coachA == trainerSide) { "coachA must be $trainerSide before openScenario(pass coachA to createMatch), was ${blank.config.coachA}" }
        val script = implementation(scenario)
        var lastFailure: Exception? = null
        repeat(maxPlacementAttempts) {
            try {
                return tryPlacement(blank, script, trainerSide, scenario, difficulty, episodeMode)
            } catch (e: Exception) {
                lastFailure = e
            }
        }
        throw IllegalStateException("Failed to build valid ${scenario.name} for $trainerSide after $maxPlacementAttempts placement attempts${lastFailure?.let { " (${it.message})" } ?: ""}", lastFailure)
    }

    /**
     * TODO(placement-pipeline): [tryPlacement] is still a multi-phase frankenstein. Today it:
     *   (1) builds board + episode on SEED,
     *   (2) cranks + held-check primes under placement dice,
     *   (3) claim-only: ball → RPA probe → assemble keep-set → validateClaimGeometry → rewind to replace,
     *   (4) validateOpeningMenu on that surface,
     *   (5) second advanceByPicking along ``passingLegal`` (suffix curriculum),
     *   (6) freeze opening PASS ids for the learner menu.
     * Why it hurts: two advance loops with different pickers; claim rewind between them; validateBoard
     * is only honest *before* suffix (mid-lesson menus break probe invariants); tests need
     * ensurePlayerActionSelect because create may open on replace *or* mid-claim.
     *
     * Suggested unsnarl (pick one owner at a time — do not boil the ocean):
     * - Extract ClaimEpisodeOpener (probe → park replace) so TrainingScenarios is not claim-aware.
     * - One SetupAdvance with a single pick: placement prime first, else suffix path row — claim
     *   park still has to interrupt, or claims open without a forced-replace lesson.
     * - Or: suffix shortens the *board* / scripted log instead of playing live legals at create time.
     * - Or: drop forced-replace-as-first-click for curriculum opens; teach replace in its own drill.
     * - validateOpeningMenu should describe the *learner* seat only; probe checks stay on the claim opener.
     * - Undo frozen-id follow-up ([FROZEN_OPENING_PASSING_ID_FOLLOW_UP]) once mid-turn path is honest.
     */
    private fun tryPlacement(
        blank: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        scenario: TrainingScenarioEnum,
        difficulty: Int,
        episodeMode: TrainingEpisodeMode,
    ): MatchState {
        val setup = TrainingBoardBuilder(blank.board)
        script.buildBoard(setup, trainerSide, difficulty)
        val placed = blank.copy(
            board = setup.build(),
            trainingEpisode = TrainingEpisodeConfig(
                scenario = scenario,
                difficulty = difficulty,
                trainerSide = trainerSide,
                episodeMode = episodeMode,
                openingTurnNumber = blank.progress.turnNumber,
                starTurnStarId = setup.starTurnStarId,
                drillStatus = if (script.hasPassingLessonPath) {
                    TrainingDrillStatus.ON_PATH
                } else {
                    TrainingDrillStatus.EXPOSURE
                },
            ),
            currentTurnState = TurnState(
                phase = TurnPhase.PLAYER_ACTION,
                step = PlayerActionStep.SEED,
                activeCoach = trainerSide,
            ),
        )
        var state = script.configureEpisode(placed, trainerSide)

        // TODO(placement-pipeline): crank + held prime as one "open decision surface" step owned
        // outside tryPlacement (HeldCheckOpener?), so this method is not dice-aware.
        // SEED → first decision, then held-check primes. Claim stays on PLAYER_ACTION for the probe.
        state = withPlacementDice(script) {
            val atDecision = crankToFirstTrainerDecision(state, script, trainerSide)
            advanceByPicking(atDecision, script, trainerSide, maxSteps = 16) { current ->
                script.pickPlacementAdvanceMove(current, trainerSide, annotatedLegals(current))
            }
        }
        require(state.currentTurnState.activeCoach == trainerSide) { "${script.scenario.name}: trainer $trainerSide must act first, was ${state.currentTurnState.activeCoach}" }

        if (script is AbstractChallengeClaimTrainingScenario) {
            // TODO(placement-pipeline): lift this whole branch into ClaimEpisodeOpener — TrainingScenarios
            // should not special-case CLAIM for probe/rewind. See method KDoc suggestions above.
            //
            // Claim drills open on Pre-Turn ReplaceChallenge, but keep-set / bait selection and
            // "focus claims / fillers don't leak" checks need the *player-action* menu for this
            // board. Tableau titles do not change paths/marks/blocks — only claim annotations —
            // so we probe once here, then rewind pending to replace for the real episode start.
            //
            // 1) Probe while still on PLAYER_ACTION (probeMoves below).
            // 2) Assemble keep-set + baits from that probe (non-leaking = not claimable on these rows).
            // 3) Re-stamp claim hints onto the *same* rows with the new tableau; validateClaimGeometry
            //    asserts the lesson card is annotated and baits are not. If we waited until after
            //    parkForcedReplace, forActingCoach would return ReplaceChallenge discards — wrong
            //    menu for claim-geometry checks.
            // 4) parkForcedReplace rolls the decision surface back to Pre-Turn replace (the menu
            //    the agent actually sees first, unless suffix play-out clears it next).
            // Ball-in-play before the probe so keep-set / fillers see pickup geometry
            // (one forActingCoach — do not probe, place ball, then probe again).
            if (state.board.balls.isEmpty()) state = ensureBallInPlayForClaimEpisode(state)
            val probeMoves = legalMovesGenerator.forActingCoach(state)
            require(probeMoves.isNotEmpty()) { "${script.scenario.name}: trainer has no legal moves on the probe" }
            state = script.assembleReplaceKeepSet(state, dice, probeMoves)
            script.validateClaimGeometry(state, trainerSide, ClaimFillerSelector.attachClaimHints(state, probeMoves))
            state = parkForcedReplace(state, trainerSide)
        }

        // Validate the pre-suffix surface (replace bait, or full lesson open), then play the prefix.
        // Do not re-run validateBoard after suffix — mid-lesson menus fail probe invariants
        // (e.g. Keep Running “≥3 runners with Runs” after two Runs already spent).
        validateOpeningMenu(state, script, trainerSide, annotatedLegals(state))
        // TODO(placement-pipeline): second advanceByPicking (suffix) — same loop as held-check primes
        // with a different picker. Merge pickers or stop playing live path at create time (see method KDoc).
        state = advancePassingPrefixIfNeeded(state, script, trainerSide, difficulty)
        // Learner seat must still have a lesson path — empty after suffix fails placement (retry).
        val learnerLegals = annotatedLegals(state)
        if (script.hasPassingLessonPath) {
            require(learnerLegals.any { isPassingScenarioMove(it, state) }) { "${script.scenario.name}: no passingLegal on the learner menu after suffix " + "(prefixLen=${script.scriptedPrefixLength(difficulty)}, " + "kinds=${learnerLegals.map { it::class.simpleName }})" }
        }
        return freezeOpeningPassingIdsIfNeeded(state, learnerLegals)
    }

    private fun annotatedLegals(state: MatchState): List<LegalAction> =
        ClaimFillerSelector.attachClaimHints(state, legalMovesGenerator.forActingCoach(state))

    /**
     * Opening decision checks: non-empty menu, ≥1 ``passingLegal`` when the drill has a lesson
     * path, then scenario [AbstractTrainingScenario.validateBoard] extras.
     */
    private fun validateOpeningMenu(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        legals: List<LegalAction>,
    ) {
        require(legals.isNotEmpty()) { "${script.scenario.name}: trainer has no legal moves on the opening decision" }
        if (script.hasPassingLessonPath) {
            require(legals.any { isPassingScenarioMove(it, state) }) { "${script.scenario.name}: no passingLegal on the opening menu" }
        }
        script.validateBoard(state, trainerSide, legals)
    }

    /**
     * Rewind claim setup from the player-action probe onto Pre-Turn [ReplaceChallenge].
     *
     * The episode must open on replace (forced keep-set lesson), but setup already probed the
     * PLAYER_ACTION menu to assemble baits and validate claim annotations. This copies that board /
     * tableau into a Pre-Turn pending so the first real decision is discard-a-bait.
     *
     * Sparse claim boards leave dugout ≥ real team ER, so the next Pre-Turn step would queue a free
     * Reserves that is not the lesson. Raise both ER thresholds above any roster dugout size so the
     * engine's `dugout < threshold` check never arms ER — scenario setup only, not a TurnEngine fork.
     *
     * TODO: retire [CLAIM_EPISODE_ER_NEVER] once claim boards keep dugout below real team ER
     * (see TRAINING_SCENARIOS.md). Ball-in-play for no-ball lessons is ordinary scenario geometry
     * ([ensureBallInPlayForClaimEpisode]), not part of this TODO.
     */
    private fun parkForcedReplace(state: MatchState, trainerSide: TeamSide): MatchState =
        state.copy(
            config = state.config.copy(
                homeEmergencyReserves = CLAIM_EPISODE_ER_NEVER,
                awayEmergencyReserves = CLAIM_EPISODE_ER_NEVER,
            ),
            currentTurnState = TurnState(
                phase = TurnPhase.PRE_TURN,
                step = PreTurnStep.REPLACE_CHALLENGE,
                activeCoach = trainerSide,
                pendingDecision = ReplaceChallenge(),
            ),
        )

    /**
     * No-ball claim lessons still open mid-game: put a loose ball on the pitch before Pre-Turn so
     * NEW_BALL does not emerge a trapdoor ball into the teaching lane. Prefer empty non-end-zone
     * squares **out of Run reach** of every on-pitch trainer who can hold the ball — otherwise
     * difficulty scatter + a far ball invents a pickup→TD line that outscores the lesson claim.
     */
    private fun ensureBallInPlayForClaimEpisode(state: MatchState): MatchState {
        val trainer = requireNotNull(state.trainingEpisode) { "ensureBallInPlayForClaimEpisode requires trainingEpisode" }.trainerSide
        val setup = TrainingBoardBuilder(state.board)
        val trainerCoords = state.board.players.values
            .filter { it.team == trainer && it.status != PlayerStatus.RESERVES }
            .map { state.board.findSquare(it.id).coordinate }
        val hunters = state.board.players.values.filter { it.team == trainer && it.status != PlayerStatus.RESERVES && setup.canHoldBall(it) }
        fun chebyshev(a: Coordinate, b: Coordinate): Int = maxOf(abs(a.x - b.x), abs(a.y - b.y))
        fun reachSquares(player: Player): Int =
            when (val move = player.profile.stats.move) {
                is MoveValue.Fixed -> move.squares
                MoveValue.RandomD6 -> 6
            }
        fun outOfTrainerPickupReach(sq: BoardSquare): Boolean =
            hunters.all { hunter ->
                chebyshev(state.board.findSquare(hunter.id).coordinate, sq.coordinate) > reachSquares(hunter)
            }
        val playable = state.board.allSquares()
            .filter { setup.emptyPlayable(it) && !it.isEndZone(TeamSide.HOME) && !it.isEndZone(TeamSide.AWAY) }
        val unreachable = playable.filter(::outOfTrainerPickupReach)
        val pool = unreachable.ifEmpty { playable }
        val square = pool.maxByOrNull { sq ->
            if (trainerCoords.isEmpty()) 0
            else trainerCoords.minOf { t -> abs(sq.coordinate.x - t.x) + abs(sq.coordinate.y - t.y) }
        } ?: return state
        setup.placeLooseBallAt(square)
        return state.copy(board = setup.build())
    }

    /** [PlayerActionExecutor.takeAction] + [TurnEngine.advance]. */
    private fun playLegal(session: MatchMutator, action: LegalAction) {
        playerActionExecutor.takeAction(session, action)
        turnEngine.advance(session)
    }

    private fun assertTrainerInput(session: MatchMutator, script: AbstractTrainingScenario, trainerSide: TeamSide, label: String) {
        check(!session.matchOver && session.needsPlayerInput()) { "${script.scenario.name}: $label lost trainer input" }
        check(session.activeCoach == trainerSide) { "${script.scenario.name}: trainer lost the turn during $label" }
    }

    /** SEED → first trainer decision. */
    private fun crankToFirstTrainerDecision(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
    ): MatchState {
        val session = MatchMutator(state)
        turnEngine.advance(session)
        assertTrainerInput(session, script, trainerSide, label = "first crank")
        return session.toMatchState()
    }

    /** Bind [AbstractTrainingScenario.placementDiceScript] for crank + held-check primes when set. */
    private fun <T> withPlacementDice(script: AbstractTrainingScenario, block: () -> T): T {
        val placementDice = script.placementDiceScript() ?: return block()
        val roller = ScriptedDiceRoller(fallbackToDefaultPattern = false)
        placementDice(roller)
        return diceRollerContext.withRoller(roller, block)
    }

    /** [state] is already on a trainer decision — play [pick] until null. */
    private fun advanceByPicking(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        maxSteps: Int,
        pick: (MatchState) -> LegalAction?,
    ): MatchState {
        val session = MatchMutator(state)
        var guard = 0
        while (true) {
            check(++guard <= maxSteps) { "${script.scenario.name}: setup advance exceeded $maxSteps steps" }
            assertTrainerInput(session, script, trainerSide, label = "setup advance")
            val next = pick(session.toMatchState()) ?: break
            playLegal(session, next)
        }
        return session.toMatchState()
    }

    /**
     * After [validateOpeningMenu]: random ``passingLegal`` until [scriptedPrefixLength] is done
     * (incl. mid-action path drains). Dead path fails this placement.
     *
     * TODO(placement-pipeline): live path play-out at create time means dice can kill a solvable
     * board, create opens mid-claim (tests must tolerate replace *or* RPA), and we cannot
     * validateBoard the learner seat. Prefer shortening the scripted board / turn log, or accept
     * that path dead-ends are curriculum bugs and keep failing loud (current).
     */
    private fun advancePassingPrefixIfNeeded(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        difficulty: Int,
    ): MatchState {
        val prefixLen = script.scriptedPrefixLength(difficulty)
        if (prefixLen <= 0) return state
        else return advanceByPicking(state, script, trainerSide, maxSteps = 32) { current ->
            if (!needsPassingPrefixAdvance(current, prefixLen) && onOpenTrainerSelect(current)) {
                null
            } else {
                val path = annotatedLegals(current).filter { isPassingScenarioMove(it, current) }
                require(path.isNotEmpty()) { "${script.scenario.name}: passingLegal path dead-ended during suffix " + "(actions=${current.currentTurnState.actionsThisTurn.size}, prefixLen=$prefixLen, " + "pending=${current.currentTurnState.pendingDecision?.javaClass?.simpleName})" }
                path.random()
            }
        }
    }

    /** Replace still pending, or fewer than [prefixLen] budgeted actions played. */
    private fun needsPassingPrefixAdvance(state: MatchState, prefixLen: Int): Boolean {
        if (prefixLen <= 0) return false
        else if (state.currentTurnState.pendingDecision is ReplaceChallenge) return true
        else return state.currentTurnState.actionsThisTurn.size < prefixLen
    }

    private fun onOpenTrainerSelect(state: MatchState): Boolean {
        val pending = state.currentTurnState.pendingDecision
        return state.currentTurnState.phase == TurnPhase.PLAYER_ACTION && pending is RegularPlayerAction && pending.delegate == null && state.currentTurnState.currentPlayerAction == null
    }

    companion object {
        const val MAX_PLACEMENT_ATTEMPTS = 64

        /**
         * One-shot board drills whose lesson id is chosen on the **first** player-action menu.
         *
         * After a distractor, ``actionsThisTurn`` is non-empty so ``isOpeningMove`` is false — but
         * the correct follow-up is still that same opening id (if still legal). Membership here:
         * (1) snapshot those ids into [TrainingEpisodeConfig.openingPassingActionIds] at open;
         * (2) on later menus, only those ids can be ``passingLegal``, re-checked with
         * ``isOpeningMove=true`` (lie — scenario predicates that gate on opening still fire).
         *
         * Out: multi-step paths (LBR/Marked — mid-turn predicate owns the next id), claims
         * (live ``claimsFocus``), held-check (prime already spent), ThrowCloser/Open (fake prior Run).
         */
        private val FROZEN_OPENING_PASSING_ID_FOLLOW_UP = setOf(
            // Geometry ignores isOpeningMove; freeze still clamps post-distractor path to opening Run ids.
            TrainingScenarioEnum.TD_RUN,
            TrainingScenarioEnum.THROW_TO_ENDZONE,
            TrainingScenarioEnum.STRIP_AND_SCORE,
            TrainingScenarioEnum.DENY_TD,
            TrainingScenarioEnum.DENY_LOCK_THEM_DOWN,
            TrainingScenarioEnum.DENY_PICKUP,
            TrainingScenarioEnum.DENY_STRIP_IT,
            TrainingScenarioEnum.DENY_DROP_THEM,
            TrainingScenarioEnum.CHALLENGE_REPLACE,
            TrainingScenarioEnum.ASSISTED_BLOCK,
        )

        /**
         * Above any team roster dugout size. Engine queues ER only when dugout ≥ threshold —
         * this value never arms. See [parkForcedReplace] TODO.
         */
        private const val CLAIM_EPISODE_ER_NEVER = 99
    }
}
