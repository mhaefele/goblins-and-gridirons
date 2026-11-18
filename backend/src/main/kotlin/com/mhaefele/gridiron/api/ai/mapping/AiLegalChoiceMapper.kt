package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes
import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.dice.dto.distinctFaceOrders
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.shared.AtomicAction
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * Harness legal menu: GUI [LegalAction] rows + [AiLegalChoiceDto.catalogIndex] + train stamps.
 *
 * Band encode is server-owned (one `when` per row). Soft-mask / PASS flags come from
 * [TrainingScenarios] — this mapper only stamps membership.
 * Catalog collisions collapse via [AiCatalogPickOne] (BACKLOG S4b).
 */
@Component
class AiLegalChoiceMapper(
    private val trainingScenarios: TrainingScenarios,
    private val gameState: AiGameStateMapper,
) {
    /**
     * Live non-empty menu only — terminal empty legals are assembled in [AiStepMapper]
     * (`policyHead = null`, empty rows) without calling here.
     */
    fun toLegalMenu(
        actions: List<LegalAction>,
        perspectiveSeat: TeamSide,
        state: MatchState,
    ): AiLegalMenu {
        require(actions.isNotEmpty()) { "toLegalMenu requires a live non-empty legal menu" }
        val head = AiPolicyHeadAssigner.assign(actions, state)
        val softIds = trainingScenarios.softMaskLegalIdsForMenu(state, actions)
        val choices = actions.map { action ->
            val catalogIndex = catalogIndex(action, head, perspectiveSeat)
            check(catalogIndex in 0 until AiPolicyHeadAxes.GYM_CATALOG_N) { "catalogIndex=$catalogIndex out of 0..${AiPolicyHeadAxes.GYM_CATALOG_N - 1} id=${action.id}" }
            val actorId = AiLegalActorDest.actorPlayerId(action)
            val destAbs = AiLegalActorDest.destCoordinate(action)
            val pitchActorLin = actorId?.let { id ->
                val idx = gameState.perspectiveBoardIndexOf(state.board, id, perspectiveSeat)
                if (idx in 0 until AiPolicyHeadAxes.DEST) idx else -1
            } ?: -1
            val pitchDestLin = destAbs?.let { AiPolicyHeadAxes.destLinearIndex(gameState.perspectivePitchXy0(it, perspectiveSeat)) } ?: -1
            AiLegalChoiceDto(
                action = action,
                catalogIndex = catalogIndex,
                pitchActorLin = pitchActorLin,
                pitchDestLin = pitchDestLin,
                passingLegal = trainingScenarios.isPassingScenarioMove(action, state),
                softMaskLegal = action.id in softIds,
            )
        }
        return AiLegalMenu(policyHead = head, rows = AiCatalogPickOne.collapse(choices))
    }

    /** Gym Discrete index for one engine action under [head] (single head `when`). */
    private fun catalogIndex(
        action: LegalAction,
        head: AiPolicyHead,
        perspectiveSeat: TeamSide,
    ): Int {
        val atom = action.actionType.atomicAction
        val actorId = AiLegalActorDest.actorPlayerId(action)
        val actorIndex = actorId?.let { gameState.aiPlayerIndex(it) }
        val destAbs = AiLegalActorDest.destCoordinate(action)
        val dest = destAbs?.let { gameState.perspectivePitchXy0(it, perspectiveSeat) }
        return when (head) {
            AiPolicyHead.REGULAR_PLAYER_ACTION -> {
                val actor = checkNotNull(actorIndex) { "H1 missing actorIndex id=${action.id}" }
                val d = checkNotNull(dest) { "H1 missing dest id=${action.id}" }
                AiPolicyHeadAxes.h1CatalogIndex(AiPolicyHeadAxes.actorAxisIndex(actor), AiPolicyHeadAxes.destLinearIndex(d))
            }
            AiPolicyHead.GEOMETRY_OR_ESCAPE    -> if (atom == AtomicAction.Decline) {
                AiPolicyHeadAxes.H1E_ESCAPE_INDEX
            } else {
                val actor = checkNotNull(actorIndex) { "H1e take missing actorIndex id=${action.id}" }
                val d = checkNotNull(dest) { "H1e take missing dest id=${action.id}" }
                AiPolicyHeadAxes.h1eTakeCatalogIndex(AiPolicyHeadAxes.actorAxisIndex(actor), AiPolicyHeadAxes.destLinearIndex(d))
            }
            AiPolicyHead.CLAIM_CHALLENGE -> AiPolicyHeadAxes.claimCatalogIndex(
                (action as LegalAction.ClaimChallenge).claimCondition.ordinal,
            )
            AiPolicyHead.REPLACE_CHALLENGE -> AiPolicyHeadAxes.replaceCatalogIndex(
                (action as LegalAction.ReplaceChallenge).claimCondition.ordinal,
            )
            AiPolicyHead.KEEP_OR_REROLL -> AiPolicyHeadAxes.h4CatalogIndex(
                when (atom) {
                    AtomicAction.Decline -> 0
                    AtomicAction.Reroll  -> 1
                    AtomicAction.DoOver  -> 2 // co-list with Do-Over (width-3)
                    else                 -> error("KEEP_OR_REROLL unexpected atom=$atom")
                },
            )
            AiPolicyHead.DO_OVER_OR_DECLINE -> AiPolicyHeadAxes.h5CatalogIndex(
                when (atom) {
                    AtomicAction.DoOver  -> 0
                    AtomicAction.Decline -> 1
                    else                 -> error("DO_OVER_OR_DECLINE unexpected atom=$atom")
                },
            )
            AiPolicyHead.BLOCK_FACE_ORDER      -> {
                val order = (action as LegalAction.ChooseBlockFaceOrder).orderedFaces
                val index = distinctFaceOrders(order).indexOf(order)
                check(index >= 0) { "face order $order not in distinctFaceOrders" }
                AiPolicyHeadAxes.h6CatalogIndex(index)
            }
            AiPolicyHead.PLAY_BONUS_OR_DECLINE -> AiPolicyHeadAxes.h7CatalogIndex(
                when (atom) {
                    AtomicAction.Decline   -> AiPolicyHeadAxes.H7_DECLINE_INDEX
                    AtomicAction.PlayBonus -> {
                        val play = checkNotNull(action.requiredBonusCard) { "PlayBonus row missing requiredBonusCard kind=${action::class.simpleName}" }
                        val index = AiPolicyHeadAxes.H7_LEFTOVER_PLAYS.indexOf(play)
                        check(index >= 0) { "PlayBonus $play not in H7 leftover catalog" }
                        index
                    }
                    else                   -> error("PLAY_BONUS_OR_DECLINE unexpected atom=$atom")
                },
            )
            AiPolicyHead.BALL_GUARD -> {
                val d = checkNotNull(dest) { "H8 missing dest id=${action.id}" }
                AiPolicyHeadAxes.h8CatalogIndex(d)
            }
        }
    }
}

/**
 * Actor / dest extraction from typed [LegalAction] — shared with any future sidecar packer.
 * TODO(move sidecars): per-row bonus / throw% / block dice / ball encounter without growing head width.
 */
object AiLegalActorDest {
    fun actorPlayerId(action: LegalAction) = when (action) {
        is LegalAction.PathMovement,
        is LegalAction.DeclareRun,
        is LegalAction.Throw,
        is LegalAction.ThrowTeammate,
        is LegalAction.ThrowTeammateSelect,
        is LegalAction.Block,
        is LegalAction.Foul,
        is LegalAction.StandUp,
        is LegalAction.Reserves,
        is LegalAction.CancelThrowTeammate,
        is LegalAction.Skip,
        is LegalAction.PlaceLooseBall,
        is LegalAction.ChooseBlockReroll,
        is LegalAction.ChooseThrowReroll,
        is LegalAction.ChooseBlockFaceOrder,
        is LegalAction.AdjustThrowByDoOver,
        is LegalAction.AdjustBlockByDoOver,
                                            -> (action as LegalAction.PlayerLegalAction).playerId
        is LegalAction.AdjustArmourByDoOver -> action.targetId
        else                                -> null
    }

    fun destCoordinate(action: LegalAction) = when (action) {
        is LegalAction.BoardTargetedLegalAction -> action.targetCoordinate
        is LegalAction.AdjustThrowByDoOver      -> action.destination
        is LegalAction.AdjustBlockByDoOver      -> action.destination
        else                                    -> null
    }
}
