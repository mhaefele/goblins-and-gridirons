package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotEpisodeBank
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotExportRecord
import com.mhaefele.gridiron.api.ai.training.claim.AbstractChallengeClaimTrainingScenario
import com.mhaefele.gridiron.api.ai.training.claim.ClaimFillerSelector
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.dice.DiceRoller
import com.mhaefele.gridiron.game.legalmoves.LegalMovesGenerator
import com.mhaefele.gridiron.game.turn.MatchActionRunner
import com.mhaefele.gridiron.model.MatchDiceScript
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.TurnState
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.pending.RegularPlayerAction
import com.mhaefele.gridiron.model.pending.ReplaceChallenge
import com.mhaefele.gridiron.model.persistence.PersistentMatchStates
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.LegalActionId
import com.mhaefele.gridiron.shared.PlayerActionStep
import com.mhaefele.gridiron.shared.PreTurnStep
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import com.mhaefele.gridiron.shared.TurnPhase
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
    private val matchActionRunner: MatchActionRunner,
    private val dice: DiceRoller,
    private val legalMovesGenerator: LegalMovesGenerator,
    private val blindSpotEpisodeBank: BlindSpotEpisodeBank,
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

    /** Episode opening coach turn — soft-mask / PASS only while [TrainingEpisodeEnd.isLessonGradeOpen]. */
    fun isTrainerOpeningTurn(state: MatchState): Boolean = TrainingEpisodeEnd.isLessonGradeOpen(state)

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
     * True when no budgeted action has started (empty ``actionsThisTurn``, no open player-action).
     * Passed into [AbstractTrainingScenario.isPassingScenarioMove] as ``isOpeningMove``.
     */
    fun isOpeningPlayerPick(state: MatchState): Boolean =
        state.currentTurnState.actionsThisTurn.isEmpty() && state.currentTurnState.currentPlayerAction == null

    /**
     * Lesson-path (``passingLegal``): episode gates + one-shot frozen-id follow-up, then
     * [AbstractTrainingScenario.isPassingScenarioMove]. Coach-select menus also refuse when
     * [AbstractTrainingScenario.isLessonBudgetDoomed] so leftovers are not stamped path.
     */
    fun isPassingScenarioMove(action: LegalAction, state: MatchState): Boolean {
        val episode = state.trainingEpisode ?: return false
        if (!episode.drillStatus.isInProgress) return false
        else if (!isTrainerOpeningTurn(state)) return false
        else {
            val script = implementation(episode.scenario)
            // Mid-action Skip / ClaimChallenge bridges keep path without a budget check.
            if (action !is LegalAction.ReplaceChallenge && action !is LegalAction.ClaimChallenge && script.isLessonBudgetDoomed(state)) {
                return false
            }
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
     * Freeze opening path ids, refresh path track ([ON_PATH]→[DISTRACTED] when dry), and
     * [TrainingEpisodeEnd.finalizeIfLessonClosed] if status is somehow still live on a read.
     *
     * TODO(training-episode-on-read): still invoked from GET step via MatchGame.ensureOpeningPassingIdsFrozen
     * — mutates persisted episode on a read path. CLOSED / budget-doom DISTRACTED stick in
     * TrainingDrillGrader after play; remaining read writes are freeze ids + path-dry for
     * non-budget empties + belt finalize. Move those onto play / explicit mutate APIs.
     */
    fun applyLessonPathMenuInvariants(state: MatchState, legals: List<LegalAction>): MatchState {
        if (state.trainingEpisode == null) return state
        var next = freezeOpeningPassingIdsIfNeeded(state, legals)
        next = refreshPathTrackForMenu(next, legals)
        val finalized = TrainingEpisodeEnd.finalizeIfLessonClosed(next)
        if (finalized === next.trainingEpisode) return next
        return next.copy(trainingEpisode = finalized)
    }

    /**
     * Apply path-track + scenario final grade after one submit, then budget-doom DISTRACTED.
     * Caller must only invoke when [MatchState.trainingEpisode] is set.
     * [TrainingDrillGrader] then runs [TrainingEpisodeEnd.finalizeIfLessonClosed] on the after state.
     */
    fun updatedTrainingEpisode(before: MatchState, after: MatchState, action: LegalAction): TrainingEpisodeConfig {
        val episode = requireNotNull(after.trainingEpisode) { "updatedTrainingEpisode requires trainingEpisode" }
        val script = implementation(episode.scenario)
        // Grade only on opening-turn submits; experience turns should already be isFinal (CLOSED/…).
        if (!episode.drillStatus.isInProgress || !isTrainerOpeningTurn(before)) {
            return TrainingScenarioGrading.afterDrillStatusUpdate(script, after, episode)
        }
        val wasPassing = isPassingScenarioMove(action, before)
        val afterTrack = episode.copy(
            drillStatus = trackAfterSubmit(episode.drillStatus, wasPassing, script.hasPassingLessonPath),
            softMaskActionIds = dropSoftMaskHeadIfPlayed(episode, action),
        )
        val afterForGrade = after.copy(trainingEpisode = afterTrack)
        val finalGrade = TrainingScenarioGrading.finalDrillStatus(script, before, afterForGrade, action, pathPassing = wasPassing)
        val graded = when (finalGrade) {
            TrainingDrillStatus.PASS,
            TrainingDrillStatus.DISTRACTED,
                 -> afterTrack.copy(drillStatus = finalGrade)
            else -> afterTrack
        }
        val withScore = TrainingScenarioGrading.afterDrillStatusUpdate(script, after, graded)
        return distractIfLessonBudgetDoomed(after.copy(trainingEpisode = withScore), withScore)
    }

    private fun distractIfLessonBudgetDoomed(after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.drillStatus != TrainingDrillStatus.ON_PATH) return episode
        if (!implementation(episode.scenario).isLessonBudgetDoomed(after)) return episode
        return episode.copy(drillStatus = TrainingDrillStatus.DISTRACTED)
    }

    /** Drop BlindSpot soft-mask head when that id was played; otherwise leave the chain alone. */
    private fun dropSoftMaskHeadIfPlayed(episode: TrainingEpisodeConfig, action: LegalAction): List<LegalActionId> {
        val current = episode.currentSoftMaskActionId() ?: return episode.softMaskActionIds
        return if (action.id == current) episode.softMaskActionIds.drop(1) else episode.softMaskActionIds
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
        if (script is BlindSpotExposureTrainingScenario) {
            return openBlindSpotExposure(blank, script, trainerSide, difficulty, episodeMode)
        } else {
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
    }

    /**
     * BlindSpot exposures skip [tryPlacement]: hydrate [PersistentMatchState] from the bank,
     * reseed dice, stamp soft-mask ids. Difficulty is kept for API/catalog shape only.
     *
     * Why not buildBoard: the honest board is the arena dump at the model≠advisor split —
     * placement scatter cannot recreate that fork.
     */
    private fun openBlindSpotExposure(
        blank: MatchState,
        script: BlindSpotExposureTrainingScenario,
        trainerSide: TeamSide,
        difficulty: Int,
        episodeMode: TrainingEpisodeMode,
    ): MatchState {
        // Cycle until coachA + acting seat match the trainer (bank mixes HOME/AWAY forks).
        var record: BlindSpotExportRecord? = null
        var hydrated: MatchState? = null
        repeat(blindSpotEpisodeBank.size().coerceAtLeast(1)) {
            val candidate = blindSpotEpisodeBank.next()
            val domain = PersistentMatchStates.toDomain(candidate.state)
            if (domain.config.coachA == trainerSide && domain.actingSeat() == trainerSide) {
                record = candidate
                hydrated = domain
                return@repeat
            }
        }
        require(record != null && hydrated != null) {
            "${script.scenario.name}: no bank line with coachA=acting=$trainerSide (bank size=${blindSpotEpisodeBank.size()})"
        }
        val matchedRecord = record!!
        val matchedState = hydrated!!
        // Dump owns teams / coachA / pitch; blank is only match id + create-time controlledBy.
        val softMaskIds = matchedRecord.softMaskActionIds
        require(softMaskIds.isNotEmpty()) { "${script.scenario.name}: bank line has empty softMaskActionIds" }
        val startScore = when (trainerSide) {
            TeamSide.HOME -> matchedState.progress.homeScore.points
            TeamSide.AWAY -> matchedState.progress.awayScore.points
        }
        val scoreGainTarget = matchedRecord.meta.advisorPointsOwnTurn?.let { advisorPts ->
            val gain = advisorPts - startScore
            require(gain > 0) { "${script.scenario.name}: advisorPointsOwnTurn $advisorPts must exceed start score $startScore" }
            gain
        }
        val opened = matchedState.copy(
            id = blank.id,
            config = matchedState.config.copy(
                homeControlledBy = blank.config.homeControlledBy,
                awayControlledBy = blank.config.awayControlledBy,
            ),
            dice = MatchDiceScript.fromSeed(matchedRecord.diceSeed),
            trainingEpisode = TrainingEpisodeConfig(
                scenario = script.scenario,
                difficulty = difficulty,
                trainerSide = trainerSide,
                episodeMode = episodeMode,
                openingTurnNumber = matchedState.progress.turnNumber,
                drillStatus = TrainingDrillStatus.EXPOSURE,
                openingTurnStartScoreUs = startScore,
                softMaskActionIds = softMaskIds,
                openingTurnScoreGainTarget = scoreGainTarget,
            ),
        )
        val legals = annotatedLegals(opened)
        validateOpeningMenu(opened, script, trainerSide, legals)
        val openingSoft = softMaskIds.first()
        require(legals.any { it.id == openingSoft }) { "${script.scenario.name}: softMaskActionIds[0]=${openingSoft.value} not legal on the opening menu " + "(kinds=${legals.map { it::class.simpleName }})" }
        return opened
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
        script.placementDiceScript()?.let { state = state.copy(dice = it) }
        state = run {
            val atDecision = crankToFirstTrainerDecision(state, script, trainerSide)
            advanceByPicking(atDecision, script, trainerSide, maxSteps = 16) { current ->
                script.pickPlacementAdvanceMove(current, trainerSide, annotatedLegals(current))
            }
        }
        // Held-check primes play a budgeted Block/Throw through MatchActionRunner → grader stamps
        // OFF_PATH (prime is not `passingLegal`). That scaffolding is not the learner path — reset
        // so the held window opens ON_PATH (same as a fresh episode).
        state = resetPathAfterPlacementPrimes(state, script)
        // Placement tape (QUEUED / awesome / terrible) must not survive onto the saved match —
        // leftover QUEUED with empty D8 crashes live New Ball bounce / computer play.
        state = state.copy(dice = null)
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
     * No-ball claim lessons still open mid-game: put a ball in play before Pre-Turn so NEW_BALL
     * does not emerge a trapdoor ball into the teaching lane.
     *
     * Always park the ball on an **opposition** holder (on-pitch if any, else one far reserve).
     * Never place a trainer-pickupable loose ball — reachable fallbacks and suffix Runs that walk
     * toward a “far” loose ball both invent pickup→TD lines that grade
     * [TrainingDrillStatus.DISTRACTED] (Keep Running / Huddle Up eval draws).
     */
    private fun ensureBallInPlayForClaimEpisode(state: MatchState): MatchState {
        val trainer = requireNotNull(state.trainingEpisode) { "ensureBallInPlayForClaimEpisode requires trainingEpisode" }.trainerSide
        val setup = TrainingBoardBuilder(state.board)
        val trainerCoords = state.board.players.values
            .filter { it.team == trainer && it.status != PlayerStatus.RESERVES }
            .map { state.board.findSquare(it.id).coordinate }
        fun farthestFromTrainers(coord: Coordinate): Int =
            if (trainerCoords.isEmpty()) 0
            else trainerCoords.minOf { t -> abs(coord.x - t.x) + abs(coord.y - t.y) }
        // Standing only — prone "holders" (e.g. Send Them Off Foul's sole opp) break foul injury
        // unless the resolver drops first; prefer a standing carrier or deploy one below.
        val oppositionHolders = state.board.players.values.filter { it.team == trainer.opposite() && it.status == PlayerStatus.STANDING && setup.canHoldBall(it) && it.heldBallId == null }
        if (oppositionHolders.isNotEmpty()) {
            val carrier = oppositionHolders.maxBy { farthestFromTrainers(state.board.findSquare(it.id).coordinate) }
            setup.giveBallTo(PlacedPlayer(carrier, setup))
            return state.copy(board = setup.build())
        }
        // d0 sparse boards: deploy one far opposition holder with the ball (not a loose ball).
        setup.placeRandomPlayerWithBall(
            trainer.opposite(),
            playerFilter = setup::canHoldBall,
            squareFilter = { _ ->
                { square ->
                    setup.emptyPlayable(square) && !square.isEndZone(TeamSide.HOME) && !square.isEndZone(TeamSide.AWAY)
                }
            },
        )
        return state.copy(board = setup.build())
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

    /** Clear OFF_PATH left by held-check placement primes so the learner seat starts ON_PATH. */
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
