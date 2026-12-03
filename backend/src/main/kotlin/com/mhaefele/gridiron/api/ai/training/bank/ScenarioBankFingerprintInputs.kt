package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.api.mapping.toPieceSnapshotDto
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.board.PlayerStatus
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.shared.ActionType
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.PhaseStep
import com.mhaefele.gridiron.shared.PlayerId
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TurnPhase
import java.security.MessageDigest
import tools.jackson.databind.json.JsonMapper

/**
 * Explicit allow-list of [MatchState] fields hashed into [ScenarioBankFingerprint] for merge.
 *
 * Why not hash [MatchState] wholesale? The aggregate mixes lesson identity with volatile /
 * irrelevant noise:
 * - [MatchState.id] / [MatchState.lastEventId] — unique per blank match
 * - [MatchState.config] — team picks / coach control differ across openings
 * - [MatchState.dice] — remaining tape is keyed separately for reachability (bank lines store
 *   [ScenarioBankDiceSeed], not live queues)
 * - deck / discard order — does not change the coach-facing [LegalAction] set
 *
 * Two path orders that land the same pitch / turn log / pending / tableau / hand / drill grade
 * must share a fingerprint so deltas merge.
 */
internal data class ScenarioBankFingerprintInputs(
    val drillStatus: TrainingDrillStatus,
    val turnNumber: Int,
    val phase: TurnPhase,
    val step: PhaseStep?,
    val activeCoach: TeamSide,
    val regularActionSlotsRemaining: Int,
    /** Sealed pending type name, or null when the crank owns the next step. */
    val pendingDecisionType: String?,
    /** Open basic-action type name, or null between actions. */
    val openPlayerActionType: String?,
    val actionsThisTurn: List<LoggedTurnAction>,
    val players: List<BoardPlayer>,
    val looseBalls: List<Coordinate>,
    val activeSlotChallenges: List<ChallengeClaimCondition?>,
    val trainerHandChallenges: List<ChallengeClaimCondition>,
) {
    fun toFingerprint(jsonMapper: JsonMapper): ScenarioBankFingerprint {
        val digest = MessageDigest.getInstance("SHA-256").digest(jsonMapper.writeValueAsBytes(this))
        return ScenarioBankFingerprint(digest.joinToString("") { byte -> "%02x".format(byte) })
    }

    data class LoggedTurnAction(
        val playerId: PlayerId,
        val actionType: ActionType,
        val isFree: Boolean,
    )

    data class BoardPlayer(
        val id: PlayerId,
        val team: TeamSide,
        val status: PlayerStatus,
        val at: Coordinate?,
        val holdsBall: Boolean,
    )

    companion object {
        fun from(state: MatchState): ScenarioBankFingerprintInputs {
            val episode = requireNotNull(state.trainingEpisode) { "ScenarioBankFingerprintInputs requires trainingEpisode" }
            val turn = state.currentTurnState
            val pieces = toPieceSnapshotDto(state.board)
            return ScenarioBankFingerprintInputs(
                drillStatus = episode.drillStatus,
                turnNumber = state.progress.turnNumber,
                phase = turn.phase,
                step = turn.step,
                activeCoach = turn.activeCoach,
                regularActionSlotsRemaining = turn.regularActionSlotsRemaining,
                pendingDecisionType = turn.pendingDecision?.let { it::class.simpleName },
                openPlayerActionType = turn.currentPlayerAction?.let { it::class.simpleName },
                actionsThisTurn = turn.actionsThisTurn.map { LoggedTurnAction(it.playerId, it.actionType, it.isFree) },
                players = pieces.players
                    .sortedBy { it.id.value }
                    .map { BoardPlayer(it.id, it.team, it.status, it.at, it.holdsBall) },
                looseBalls = pieces.looseBallLocations.sortedWith(compareBy({ it.x }, { it.y })),
                activeSlotChallenges = state.cards.activeSlots.map { it?.challenge },
                trainerHandChallenges = state.cards.handCards(episode.trainerSide).map { it.challenge }.sortedBy { it.name },
            )
        }
    }
}

/** Hex digest of [ScenarioBankFingerprintInputs] — wire / map key, not a catalog id. */
@JvmInline
internal value class ScenarioBankFingerprint(val hex: String) {
    init {
        require(hex.isNotBlank()) { "ScenarioBankFingerprint hex must not be blank" }
    }
}
