package com.mhaefele.gridiron.api.ai.training.claim

import com.mhaefele.gridiron.api.ai.training.PlacedPlayer
import com.mhaefele.gridiron.api.ai.training.TrainingBoardBuilder
import com.mhaefele.gridiron.game.dice.DiceRoller
import com.mhaefele.gridiron.game.legalmoves.LegalMovesGenerator
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TurnState
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.pending.ReplaceChallenge
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.PreTurnStep
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TurnPhase
import org.springframework.stereotype.Component
import kotlin.math.abs

/**
 * Claim-drill setup: probe the player-action menu, assemble the forced replace keep-set, then
 * park Pre-Turn [ReplaceChallenge] for the learner's first decision.
 *
 * Why not inline in [com.mhaefele.gridiron.api.ai.training.TrainingScenarios]: claim inject is a
 * whole phase (ball → probe → assemble → geometry → park) that only claim scripts need — keep
 * the shared opener free of `is AbstractChallengeClaimTrainingScenario` awareness.
 *
 * TODO(placement-pipeline): alternate unsnarl — drop forced-replace-as-first-click for curriculum
 * opens and teach replace in its own drill, so claim opens land on the player-action lesson menu
 * without probe→rewind. Until then tests must tolerate replace *or* mid-claim after suffix.
 */
@Component
internal class ClaimEpisodeOpener(
    private val legalMovesGenerator: LegalMovesGenerator,
    private val dice: DiceRoller,
) {
    /**
     * Claim drills open on Pre-Turn [ReplaceChallenge], but keep-set / bait selection and
     * "focus claims / fillers don't leak" checks need the *player-action* menu for this board.
     * Tableau titles do not change paths/marks/blocks — only claim annotations — so we probe once
     * here, then rewind pending to replace for the real episode start.
     *
     * 1) Ensure a ball is in play (no NEW_BALL trapdoor) while still on PLAYER_ACTION.
     * 2) Probe PLAYER_ACTION legals for keep-set / bait assembly.
     * 3) Re-stamp claim hints onto the *same* rows with the new tableau; [validateClaimGeometry]
     *    asserts the lesson card is annotated and baits are not. If we waited until after
     *    [parkForcedReplace], forActingCoach would return ReplaceChallenge discards — wrong menu
     *    for claim-geometry checks.
     * 4) Rewind to Pre-Turn replace (the menu the agent actually sees first, unless suffix
     *    play-out clears it next). ER thresholds raised so free Reserves never arms.
     */
    fun parkForcedReplaceIfNeeded(
        state: MatchState,
        script: AbstractChallengeClaimTrainingScenario,
        trainerSide: TeamSide,
    ): MatchState {
        var next = state
        // Ball-in-play before the probe so keep-set / fillers see pickup geometry
        // (one forActingCoach — do not probe, place ball, then probe again).
        if (next.board.balls.isEmpty()) next = ensureBallInPlayForClaimEpisode(next)
        val probeMoves = legalMovesGenerator.forActingCoach(next)
        require(probeMoves.isNotEmpty()) { "${script.scenario.name}: trainer has no legal moves on the probe" }
        next = script.assembleReplaceKeepSet(next, dice, probeMoves)
        script.validateClaimGeometry(next, trainerSide, ClaimFillerSelector.attachClaimHints(next, probeMoves))
        return parkForcedReplace(next, trainerSide)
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
     * toward a “far” loose ball both invent pickup→TD lines that grade BAD_TD
     * (Keep Running / Huddle Up eval draws).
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

    companion object {
        /**
         * Above any roster dugout size so claim Pre-Turn `dugout < emergencyReserves` with
         * this value never arms. See [parkForcedReplace] TODO.
         */
        private const val CLAIM_EPISODE_ER_NEVER = 99
    }
}
