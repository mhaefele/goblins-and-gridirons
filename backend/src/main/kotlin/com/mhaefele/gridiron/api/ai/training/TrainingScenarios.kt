package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotEpisodeBank
import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.ClaimEpisodeOpener
import com.mhaefele.gridiron.api.ai.training.claim.ClaimFillerSelector
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.legalmoves.LegalMovesGenerator
import com.mhaefele.gridiron.game.turn.MatchActionRunner
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.TurnState
import com.mhaefele.gridiron.model.catalog.TeamCard
import com.mhaefele.gridiron.model.catalog.TeamCatalogId
import com.mhaefele.gridiron.model.pending.RegularPlayerAction
import com.mhaefele.gridiron.model.pending.ReplaceChallenge
import com.mhaefele.gridiron.model.persistence.PersistentMatchStates
import com.mhaefele.gridiron.shared.LegalActionId
import com.mhaefele.gridiron.shared.PlayerActionStep
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import com.mhaefele.gridiron.shared.TurnPhase
import org.springframework.stereotype.Component

/**
 * Curriculum façade for **match coordinators** — create the episode, then update sticky
 * stamps as legals / submits land. Almost exclusively [com.mhaefele.gridiron.api.MatchGame]
 * (+ [MatchActionRunner] afterPlay) and catalog / open callers (expert, scenario bank,
 * [TrainingScenarioController]).
 *
 * **Not** a clock / terminal oracle for waiters, AI step mappers, or HTTP controllers.
 * Read finished / PASS / in-progress / episode-over from [MatchState] / [TrainingEpisodeConfig]
 * (the stamp this bean writes). Do not inject this bean just to ask “is the lesson done?”.
 *
 * Mutate: [afterPlay], [afterLegalMenu], [openScenario]. Wire stamps: [isPassingLegal] /
 * [isSoftMaskLegal] (menu packing). Catalog: [acceptsTrainerTeam], [pickTrainerTeamId],
 * [catalogEntries], [MAX_PLACEMENT_ATTEMPTS]. Expert: [lookaheadSolveEval].
 * Relative US/THEM wire labels are mapped in [com.mhaefele.gridiron.api.ai.mapping.AiStepMapper].
 * Scripts / grader / builders / bank are `internal`; script lookup is private.
 * Integration tests that need path/budget/proxy facts use the test-only helpers below —
 * do **not** widen the HTTP catalog for those.
 *
 * [openScenario] builds a match ready for the trainer's first learner decision — entry body is
 * the place/hydrate → configure → open surface → clear → park claim → finish outline.
 * Callers persist via [com.mhaefele.gridiron.api.MatchGame.createScenarioMatch]
 * — scenarios never go through [com.mhaefele.gridiron.api.MatchGame.startMatch].
 */
@Component
class TrainingScenarios internal constructor(
    implementations: List<AbstractTrainingScenario>,
    private val matchActionRunner: MatchActionRunner,
    private val legalMovesGenerator: LegalMovesGenerator,
    private val blindSpotEpisodeBank: BlindSpotEpisodeBank,
    private val claimEpisodeOpener: ClaimEpisodeOpener,
) {
    private val byKind: Map<TrainingScenarioEnum, AbstractTrainingScenario> =
        implementations.associateBy { it.scenario }.also { map ->
            require(map.size == TrainingScenarioEnum.entries.size) { "Expected one AbstractTrainingScenario bean per TrainingScenarioEnum " + "(got ${map.size} for keys ${map.keys}; beans=${implementations.map { it::class.simpleName }})" }
            implementations.forEach { impl ->
                if (impl.difficultyProxy != null) {
                    require(!impl.gatesProgress) { "${impl.scenario}: difficultyProxy drills must set gatesProgress=false" }
                }
                // Gated ⇒ LA must be able to PASS, except the explicit soft-mask-only allowlist.
                if (impl.gatesProgress && !impl.lookaheadSolveEval) {
                    require(impl.scenario in GATED_WITHOUT_LOOKAHEAD_SOLVE) { "${impl.scenario}: gatesProgress=true requires lookaheadSolveEval=true " + "(or add to GATED_WITHOUT_LOOKAHEAD_SOLVE with a written why)" }
                }
            }
        }

    private fun script(kind: TrainingScenarioEnum): AbstractTrainingScenario = byKind.getValue(kind)

    /**
     * Expert-export seat filter: may this [team] open [scenario]?
     * Outside must not read [AbstractTrainingScenario.trainerTeamFilter] — this is the façade.
     */
    internal fun acceptsTrainerTeam(scenario: TrainingScenarioEnum, team: TeamCard): Boolean =
        script(scenario).trainerTeamFilter(team)

    /** [MatchGame.createScenarioMatch] trainer seat pick — catalog id that [acceptsTrainerTeam]. */
    internal fun pickTrainerTeamId(scenario: TrainingScenarioEnum): TeamCatalogId =
        TrainingScenarioTeamPicker.pickTrainerTeamId(script(scenario).trainerTeamFilter)

    /** Catalog for the Python harness — enum order, family, optional difficulty proxy. */
    internal fun catalogEntries(): List<TrainingScenarioCatalogEntry> =
        TrainingScenarioEnum.entries.map { kind ->
            val impl = script(kind)
            TrainingScenarioCatalogEntry(
                name = kind,
                family = impl.family,
                difficultyProxy = impl.difficultyProxy,
                gatesProgress = impl.gatesProgress,
            )
        }

    /**
     * Expert export / LookaheadTest: require lesson PASS for [scenario]?
     * Not a catalog wire field — harness curriculum does not consume it.
     */
    internal fun lookaheadSolveEval(scenario: TrainingScenarioEnum): Boolean =
        script(scenario).lookaheadSolveEval

    // --- test-only script facts (same-module integration tests; not HTTP catalog) -------------

    /** Test-only — [AbstractTrainingScenario.hasPassingLessonPath]. */
    internal fun hasPassingLessonPath(scenario: TrainingScenarioEnum): Boolean =
        script(scenario).hasPassingLessonPath

    /** Test-only — [AbstractTrainingScenario.expectedBudgetedActions]. */
    internal fun expectedBudgetedActions(scenario: TrainingScenarioEnum): Int =
        script(scenario).expectedBudgetedActions

    /** Test-only — [AbstractTrainingScenario.difficultyProxy]. */
    internal fun difficultyProxy(scenario: TrainingScenarioEnum): TrainingScenarioEnum? =
        script(scenario).difficultyProxy

    /**
     * Wire ``softMaskLegal`` — lesson path ∪ [AbstractTrainingScenario.isAdditionalSoftMaskMove].
     * Non-scenario matches: false. Outside callers stamp the flag; they do not own the predicate.
     */
    internal fun isSoftMaskLegal(action: LegalAction, state: MatchState): Boolean {
        if (isPassingLegal(action, state)) return true
        else {
            val episode = state.trainingEpisode ?: return false
            if (!state.isTrainingLessonInProgress()) return false
            else {
                val script = script(episode.scenario)
                return script.isAdditionalSoftMaskMove(action, state, episode.trainerSide, isOpeningPlayerPick(state))
            }
        }
    }

    /**
     * Wire ``passingLegal`` — episode gates + one-shot frozen-id follow-up, then
     * [AbstractTrainingScenario.isPassingScenarioMove]. Once `!isInProgress`, false
     * (grader already stuck a final — do not re-check budget doom here).
     */
    internal fun isPassingLegal(action: LegalAction, state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (!state.isTrainingLessonInProgress()) return false
        else {
            val script = script(episode.scenario)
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
     * After a legal menu was built for an acting seat — freeze opening path ids if needed,
     * live-menu terminates (budget-doom / path-empty), lesson-close finalize.
     *
     * No-op when there is no training episode. Order matters: sticky terminate **before**
     * callers stamp ``passingLegal`` (`!isInProgress` blanks path). Rebuild the menu if the
     * episode changed.
     *
     * TODO(training-episode-on-read): still invoked from GET step via [MatchGame.afterLegalMenu]
     * — mutates persisted episode on a read path. Prefer sticking terminates on play; this remains
     * the belt for observe-only.
     */
    internal fun afterLegalMenu(state: MatchState, legals: List<LegalAction>): MatchState {
        if (state.trainingEpisode == null) return state
        var next = state
        val episode0 = next.trainingEpisode ?: return next
        val script = script(episode0.scenario)
        // Writer-only seat check: freeze / path-empty probe the trainer menu. Opponent nests still
        // run grader.afterLegalMenu so opening-turn-over can stick a final (readers use the stamp).
        val trainerMenu = state.actingSeat() == episode0.trainerSide
        if (state.isTrainingLessonInProgress() && trainerMenu) {
            next = freezeOpeningPassingIdsIfNeeded(state, legals)
        }
        val episode = next.trainingEpisode ?: return next
        // Non-trainer menus: do not treat "no passingLegal" as PATH_EMPTY.
        val hasPassingLegalOnMenu = if (!trainerMenu) true else legals.any { isPassingLegal(it, next) }
        val graded = TrainingDrillGrader.afterLegalMenu(script, next, hasPassingLegalOnMenu)
        if (graded === episode) return next
        return next.copy(trainingEpisode = graded)
    }

    /**
     * After takeAction+advance on a training match — call from [MatchActionRunner.play] only.
     * Soft-mask head drop, then **one** [TrainingDrillGrader.afterSubmit]. No second grade path.
     */
    internal fun afterPlay(session: MatchMutator, before: MatchState, action: LegalAction) {
        if (session.trainingEpisode == null) return
        val after = session.toMatchState()
        val episode = requireNotNull(after.trainingEpisode)
        val script = script(episode.scenario)
        val afterSoftMask = after.copy(trainingEpisode = dropSoftMaskHeadIfPlayed(episode, action))
        // Writer-only: sticky submit grades while in-progress on the trainer's submit. Seat is not
        // a MatchState clock — afterPlay decides whether this crank updates the lesson stamp.
        val gradeSubmit = before.isTrainingLessonInProgress() && before.actingSeat() == episode.trainerSide
        val graded = TrainingDrillGrader.afterSubmit(
            script = script,
            before = before,
            after = afterSoftMask,
            action = action,
            wasPassing = isPassingLegal(action, before),
            lessonGradeOpen = gradeSubmit,
        )
        session.replaceTrainingEpisode(graded)
    }

    /** True when no budgeted action has started — [AbstractTrainingScenario.isPassingScenarioMove] ``isOpeningMove``. */
    private fun isOpeningPlayerPick(state: MatchState): Boolean =
        state.currentTurnState.actionsThisTurn.isEmpty() && state.currentTurnState.currentPlayerAction == null

    /**
     * Freeze opening lesson-path ids on the first opening player-action menu.
     * Private — owned by [afterLegalMenu] / open finish, not an outside hook.
     */
    private fun freezeOpeningPassingIdsIfNeeded(state: MatchState, legals: List<LegalAction>): MatchState {
        val episode = state.trainingEpisode ?: return state
        if (episode.openingPassingActionIds != null) return state
        if (episode.scenario !in FROZEN_OPENING_PASSING_ID_FOLLOW_UP) return state
        if (!state.isTrainingLessonInProgress()) return state
        if (state.actingSeat() != episode.trainerSide) return state
        if (state.currentTurnState.currentPlayerAction != null) return state
        if (state.currentTurnState.pendingDecision is ReplaceChallenge) return state
        if (state.currentTurnState.actionsThisTurn.isNotEmpty()) return state
        val script = script(episode.scenario)
        val ids = legals
            .filter { script.isPassingScenarioMove(it, state, episode.trainerSide, isOpeningMove = true) }
            .map { it.id.value }
            .toSet()
        return state.copy(trainingEpisode = episode.copy(openingPassingActionIds = ids))
    }

    /** Drop BlindSpot soft-mask head when that id was played; otherwise leave the episode alone. */
    private fun dropSoftMaskHeadIfPlayed(episode: TrainingEpisodeConfig, action: LegalAction): TrainingEpisodeConfig {
        val current = episode.currentSoftMaskActionId() ?: return episode
        if (action.id != current) return episode
        return episode.copy(softMaskActionIds = episode.softMaskActionIds.drop(1))
    }

    /**
     * Build a scenario match ready for the trainer's first learner decision.
     *
     * [difficulty] (0–5) caps extra scattered reserves after scripted pieces (BlindSpot stamps
     * it for catalog shape only).
     *
     * TODO(placement-pipeline) still open after ClaimEpisodeOpener + English outline extract:
     * - One SetupAdvance / shared pick for held-prime vs suffix ([openTrainerDecisionSurfaceIfNeeded]
     *   and [advancePassingPrefixIfNeeded] both [advanceByPicking] with different pickers).
     * - Or: suffix shortens the *board* / scripted log instead of live path play-out at create.
     * - Or: drop forced-replace-as-first-click; teach replace in its own drill ([ClaimEpisodeOpener]).
     * - [validateOpeningMenu] should describe the *learner* seat only; probe checks stay on the
     *   claim opener (today validate runs pre-suffix; learner seat after suffix is not re-validated).
     * - Undo frozen-id follow-up ([FROZEN_OPENING_PASSING_ID_FOLLOW_UP]) once mid-turn path is honest.
     * - Optional: HeldCheckOpener so open-surface is not dice-aware on TrainingScenarios.
     */
    internal fun openScenario(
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
        val script = script(scenario)
        return withPlacementRetries(script, scenario, trainerSide, maxPlacementAttempts) {
            var state = placeBoardOrHydrateBlindSpot(blank, script, trainerSide, scenario, difficulty, episodeMode)
            state = configureEpisodeIfNeeded(state, script, trainerSide)
            state = openTrainerDecisionSurfaceIfNeeded(state, script, trainerSide)
            state = clearPlacementScaffoldingIfNeeded(state, script, trainerSide)
            state = parkClaimReplaceIfNeeded(state, script, trainerSide)
            finishLearnerOpening(state, script, trainerSide, difficulty)
        }
    }

    /** Placement scatter can fail later validates — retry the whole outline for board/claim opens. */
    private inline fun withPlacementRetries(
        script: AbstractTrainingScenario,
        scenario: TrainingScenarioEnum,
        trainerSide: TeamSide,
        maxPlacementAttempts: Int,
        openOnce: () -> MatchState,
    ): MatchState {
        if (script.setupKind == TrainingSetupKind.BLINDSPOT_HYDRATE) return openOnce()
        var lastFailure: Exception? = null
        repeat(maxPlacementAttempts) {
            try {
                return openOnce()
            } catch (e: Exception) {
                lastFailure = e
            }
        }
        throw IllegalStateException(
            "Failed to build valid ${scenario.name} for $trainerSide after $maxPlacementAttempts placement attempts" +
                (lastFailure?.let { " (${it.message})" } ?: ""),
            lastFailure,
        )
    }

    private fun placeBoardOrHydrateBlindSpot(
        blank: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        scenario: TrainingScenarioEnum,
        difficulty: Int,
        episodeMode: TrainingEpisodeMode,
    ): MatchState = when (script.setupKind) {
        TrainingSetupKind.BLINDSPOT_HYDRATE -> hydrateBlindSpotBoard(blank, script as AbstractBlindSpotTrainingScenario, trainerSide, difficulty, episodeMode)
        TrainingSetupKind.BOARD_PLACE,
        TrainingSetupKind.CLAIM_REPLACE_PARK,
        -> placeBoardAndStampEpisode(blank, script, trainerSide, scenario, difficulty, episodeMode)
    }

    /**
     * BlindSpot hydrate: pull bank partition (score vs exposure × seat), hydrate
     * [PersistentMatchState], reseed dice, stamp soft-mask + optional score target.
     *
     * Why not buildBoard: the honest board is the arena dump at the model≠advisor split —
     * placement scatter cannot recreate that fork.
     */
    private fun hydrateBlindSpotBoard(
        blank: MatchState,
        script: AbstractBlindSpotTrainingScenario,
        trainerSide: TeamSide,
        difficulty: Int,
        episodeMode: TrainingEpisodeMode,
    ): MatchState {
        val record = blindSpotEpisodeBank.next(trainerSide, script.requiresOpeningTurnScoreTarget)
        val hydrated = PersistentMatchStates.toDomain(record.state)
        // Dump owns teams / coachA / pitch; blank is only match id + create-time controlledBy.
        // Seat queues already keep coachA == acting == trainerSide — no discard loop.
        require(hydrated.config.coachA == trainerSide) { "${script.scenario.name}: $trainerSide queue coachA ${hydrated.config.coachA}" }
        require(hydrated.actingSeat() == trainerSide) { "${script.scenario.name}: $trainerSide queue acting ${hydrated.actingSeat()}" }
        val softMaskIds = record.softMaskActionIds
        require(softMaskIds.isNotEmpty()) { "${script.scenario.name}: bank line has empty softMaskActionIds" }
        val startScore = when (trainerSide) {
            TeamSide.HOME -> hydrated.progress.homeScore.points
            TeamSide.AWAY -> hydrated.progress.awayScore.points
        }
        val scoreGainTarget = if (script.requiresOpeningTurnScoreTarget) {
            val advisorPts = requireNotNull(record.meta.advisorPointsOwnTurn) { "${script.scenario.name}: score partition line missing advisorPointsOwnTurn" }
            val gain = advisorPts - startScore
            require(gain > 0) { "${script.scenario.name}: advisorPointsOwnTurn $advisorPts must exceed start score $startScore" }
            gain
        } else {
            require(record.meta.advisorPointsOwnTurn == null) { "${script.scenario.name}: exposure partition line has advisorPointsOwnTurn=${record.meta.advisorPointsOwnTurn}" }
            null
        }
        return hydrated.copy(
            id = blank.id,
            config = hydrated.config.copy(
                homeControlledBy = blank.config.homeControlledBy,
                awayControlledBy = blank.config.awayControlledBy,
            ),
            dice = MatchDiceScript.fromSeed(record.diceSeed),
            trainingEpisode = TrainingEpisodeConfig(
                scenario = script.scenario,
                difficulty = difficulty,
                trainerSide = trainerSide,
                episodeMode = episodeMode,
                openingTurnNumber = hydrated.progress.turnNumber,
                drillStatus = TrainingDrillStatus.EXPOSURE,
                openingTurnStartScoreUs = startScore,
                softMaskActionIds = softMaskIds,
                openingTurnScoreGainTarget = scoreGainTarget,
            ),
        )
    }

    private fun placeBoardAndStampEpisode(
        blank: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        scenario: TrainingScenarioEnum,
        difficulty: Int,
        episodeMode: TrainingEpisodeMode,
    ): MatchState {
        val setup = TrainingBoardBuilder(blank.board)
        script.buildBoard(setup, trainerSide, difficulty)
        return blank.copy(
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
    }

    private fun configureEpisodeIfNeeded(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
    ): MatchState = script.configureEpisode(state, trainerSide)

    /**
     * SEED → first decision, then held-check primes under placement dice.
     * BlindSpot already sits on the learner menu from the dump — skip.
     * Claim stays on PLAYER_ACTION for the later claim-park probe.
     *
     * TODO(placement-pipeline): optional HeldCheckOpener so this step owns placement dice outside
     * TrainingScenarios; also the dual [advanceByPicking] with suffix (see [openScenario] TODO).
     */
    private fun openTrainerDecisionSurfaceIfNeeded(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
    ): MatchState {
        if (script.setupKind == TrainingSetupKind.BLINDSPOT_HYDRATE) return state
        var next = state
        script.placementDiceScript()?.let { next = next.copy(dice = it) }
        val atDecision = crankToFirstTrainerDecision(next, script, trainerSide)
        return advanceByPicking(atDecision, script, trainerSide, maxSteps = 16) { current ->
            script.pickPlacementAdvanceMove(current, trainerSide, annotatedLegals(current))
        }
    }

    /**
     * Drop placement dice tape and reset OFF_PATH left by held-check primes so the learner
     * seat starts ON_PATH. BlindSpot has no placement tape — skip.
     *
     * Held-check primes play a budgeted Block/Throw through MatchActionRunner → grader stamps
     * OFF_PATH (prime is not `passingLegal`). That scaffolding is not the learner path — reset
     * so the held window opens ON_PATH (same as a fresh episode).
     */
    private fun clearPlacementScaffoldingIfNeeded(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
    ): MatchState {
        if (script.setupKind == TrainingSetupKind.BLINDSPOT_HYDRATE) return state
        var next = resetPathAfterPlacementPrimes(state, script)
        // Placement tape (QUEUED / awesome / terrible) must not survive onto the saved match —
        // leftover QUEUED with empty D8 crashes live New Ball bounce / computer play.
        next = next.copy(dice = null)
        require(next.currentTurnState.activeCoach == trainerSide) { "${script.scenario.name}: trainer $trainerSide must act first, was ${next.currentTurnState.activeCoach}" }
        return next
    }

    /** Claims only — probe PLAYER_ACTION then park Pre-Turn replace ([ClaimEpisodeOpener]). */
    private fun parkClaimReplaceIfNeeded(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
    ): MatchState {
        if (script !is AbstractChallengeClaimTrainingScenario) return state
        return claimEpisodeOpener.parkForcedReplaceIfNeeded(state, script, trainerSide)
    }

    /**
     * Shared learner-opening tail for placed and BlindSpot opens: validate → optional suffix →
     * freeze opening PASS ids. One [annotatedLegals] when suffix is a no-op.
     *
     * BlindSpot: opening soft-mask head must be legal — asked from [TrainingEpisodeConfig] on
     * [state], not passed in as a parallel id.
     *
     * TODO(placement-pipeline): [validateOpeningMenu] / [validateBoard] run on the *pre-suffix*
     * surface (replace bait or full lesson open). Mid-lesson menus break probe invariants, so we
     * do not re-validate the learner seat after suffix — only require a passingLegal row. Prefer
     * validating the learner seat once suffix is board/scripted setup (no live play-out), or split
     * "probe valid" (claim opener) vs "learner seat valid" APIs.
     */
    private fun finishLearnerOpening(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        difficulty: Int,
    ): MatchState {
        // Validate the pre-suffix surface (replace bait, or full lesson open), then play the prefix.
        // Do not re-run validateBoard after suffix — mid-lesson menus fail probe invariants
        // (e.g. Keep Running “≥3 runners with Runs” after two Runs already spent).
        val openingLegals = annotatedLegals(state)
        validateOpeningMenu(state, script, trainerSide, openingLegals)
        if (script.setupKind == TrainingSetupKind.BLINDSPOT_HYDRATE) {
            val softMaskHead = requireNotNull(state.trainingEpisode?.currentSoftMaskActionId()) { "${script.scenario.name}: BlindSpot open missing softMaskActionIds head" }
            require(openingLegals.any { it.id == softMaskHead }) { "${script.scenario.name}: softMaskActionIds[0]=${softMaskHead.value} not legal on the opening menu " + "(kinds=${openingLegals.map { it::class.simpleName }})" }
        }
        val beforePrefix = state
        val afterPrefix = advancePassingPrefixIfNeeded(state, script, trainerSide, difficulty)
        // Learner seat must still have a lesson path — empty after suffix fails placement (retry).
        // Reuse openingLegals when suffix was a no-op (same menu; avoid a second forActingCoach).
        val learnerLegals = if (afterPrefix === beforePrefix) {
            openingLegals
        } else {
            annotatedLegals(afterPrefix)
        }
        if (script.hasPassingLessonPath) {
            require(learnerLegals.any { isPassingLegal(it, afterPrefix) }) { "${script.scenario.name}: no passingLegal on the learner menu after suffix " + "(prefixLen=${script.scriptedPrefixLength(difficulty)}, " + "kinds=${learnerLegals.map { it::class.simpleName }})" }
        }
        return freezeOpeningPassingIdsIfNeeded(afterPrefix, learnerLegals)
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
            require(legals.any { isPassingLegal(it, state) }) { "${script.scenario.name}: no passingLegal on the opening menu" }
        }
        script.validateBoard(state, trainerSide, legals)
    }

    private fun assertTrainerInput(state: MatchState, script: AbstractTrainingScenario, trainerSide: TeamSide, label: String) {
        val pending = state.currentTurnState.pendingDecision
        check(!state.isGameEnded() && pending != null && pending.awaitsCoachInput()) { "${script.scenario.name}: $label lost trainer input" }
        check(state.currentTurnState.activeCoach == trainerSide) { "${script.scenario.name}: trainer lost the turn during $label" }
    }

    /** SEED → first trainer decision. */
    private fun crankToFirstTrainerDecision(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
    ): MatchState {
        val next = matchActionRunner.advance(state)
        assertTrainerInput(next, script, trainerSide, label = "first crank")
        return next
    }

    /** [state] is already on a trainer decision — play [pick] until null. */
    private fun advanceByPicking(
        state: MatchState,
        script: AbstractTrainingScenario,
        trainerSide: TeamSide,
        maxSteps: Int,
        pick: (MatchState) -> LegalAction?,
    ): MatchState {
        var current = state
        var guard = 0
        while (true) {
            check(++guard <= maxSteps) { "${script.scenario.name}: setup advance exceeded $maxSteps steps" }
            assertTrainerInput(current, script, trainerSide, label = "setup advance")
            val next = pick(current) ?: break
            current = matchActionRunner.play(current, next)
        }
        return current
    }

    /**
     * Clear OFF_PATH left by held-check placement primes so the learner seat starts ON_PATH.
     * See [clearPlacementScaffoldingIfNeeded] for why the prime is not the learner path.
     */
    private fun resetPathAfterPlacementPrimes(state: MatchState, script: AbstractTrainingScenario): MatchState {
        val episode = state.trainingEpisode ?: return state
        if (!script.hasPassingLessonPath) return state
        if (!episode.drillStatus.isInProgress) return state
        return state.copy(trainingEpisode = episode.copy(drillStatus = TrainingDrillStatus.ON_PATH))
    }

    /**
     * After [validateOpeningMenu]: random ``passingLegal`` until [scriptedPrefixLength] is done
     * (incl. mid-action path drains). Dead path fails this placement.
     *
     * TODO(placement-pipeline): live path play-out at create time means dice can kill a solvable
     * board, create opens mid-claim (tests must tolerate replace *or* RPA), and we cannot
     * validateBoard the learner seat. Prefer shortening the scripted board / turn log, or accept
     * that path dead-ends are curriculum bugs and keep failing loud (current). Same loop as
     * held-check primes ([advanceByPicking]) with a different picker — merge into one SetupAdvance
     * or stop playing live path at create (see [openScenario] TODO).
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
                val path = annotatedLegals(current).filter { isPassingLegal(it, current) }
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
         * [gatesProgress] true but [AbstractTrainingScenario.lookaheadSolveEval] false — written
         * exceptions only. Soft-mask still trains; fat LA is not yet a reliable PASS oracle every
         * difficulty. Do not add BlindSpot SCORE here (gated ⇒ must solve).
         */
        private val GATED_WITHOUT_LOOKAHEAD_SOLVE = setOf(
            TrainingScenarioEnum.CLAIM_KEEP_RUNNING,
            TrainingScenarioEnum.CLAIM_ALL_HANDS,
        )
    }
}
