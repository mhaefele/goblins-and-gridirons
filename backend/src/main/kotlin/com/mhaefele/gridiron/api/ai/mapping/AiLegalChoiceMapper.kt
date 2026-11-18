package com.mhaefele.gridiron.api.ai.mapping

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiPitchSquare
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHead
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes
import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.api.ai.training.TrainingSolvableMoveSearch
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.dice.dto.distinctFaceOrders
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.shared.AtomicAction
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component

/**
 * Harness legal rows for multi-head policy: typed [LegalAction] + head resolve keys.
 *
 * No packed int-row matrix — Python masks/resolves from these fields.
 * Catalog collisions are collapsed here ([AiCatalogPickOne]) so the model sees one
 * row per complete-move cell (BACKLOG S4b).
 */
@Component
class AiLegalChoiceMapper(
    private val trainingScenarios: TrainingScenarios,
    private val solvableSoftMask: TrainingSolvableMoveSearch,
    private val gameState: AiGameStateMapper,
) {
    fun toLegalChoices(
        actions: List<LegalAction>,
        perspectiveSeat: TeamSide,
        state: MatchState,
    ): List<AiLegalChoiceDto> {
        val choices = mapAll(actions, perspectiveSeat, state)
        return AiCatalogPickOne.collapse(choices)
    }

    /**
     * Pre-collapse rows (same head keys). Expert export / tests when a chosen twin
     * may have been dropped by [AiCatalogPickOne].
     */
    fun toLegalChoicesUncollapsed(
        actions: List<LegalAction>,
        perspectiveSeat: TeamSide,
        state: MatchState,
    ): List<AiLegalChoiceDto> = mapAll(actions, perspectiveSeat, state)

    private fun mapAll(
        actions: List<LegalAction>,
        perspectiveSeat: TeamSide,
        state: MatchState,
    ): List<AiLegalChoiceDto> {
        val scenarioSoftIds = trainingScenarios.softMaskLegalIds(state, actions)
        val solvableIds = if (scenarioSoftIds == null) solvableSoftMask.softMaskIds(state, actions) else null
        val head = AiPolicyHeadAssigner.assign(actions)
        val choices = actions.map { action ->
            val keys = resolveKeys(action, head, state, perspectiveSeat)
            AiLegalChoiceDto(
                action = action,
                policyHead = head,
                atomicAction = action.actionType.atomicAction,
                actorIndex = keys.actorIndex,
                dest = keys.dest,
                escape = keys.escape,
                challengeType = keys.challengeType,
                binaryChoice = keys.binaryChoice,
                faceOrderIndex = keys.faceOrderIndex,
                playBonusIndex = keys.playBonusIndex,
                passingLegal = trainingScenarios.isPassingScenarioMove(action, state),
                softMaskLegal = when {
                    scenarioSoftIds != null  -> action.id in scenarioSoftIds
                    solvableIds == null      -> trainingScenarios.isSoftMaskScenarioMove(action, state)
                    solvableIds.isNotEmpty() -> action.id in solvableIds
                    else                     -> trainingScenarios.isSoftMaskScenarioMove(action, state)
                },
            )
        }
        checkHeadKeys(choices, head)
        return choices
    }

    private data class Keys(
        val actorIndex: Int? = null,
        val dest: AiPitchSquare? = null,
        val escape: Boolean? = null,
        val challengeType: Int? = null,
        val binaryChoice: Int? = null,
        val faceOrderIndex: Int? = null,
        val playBonusIndex: Int? = null,
    )

    private fun resolveKeys(
        action: LegalAction,
        head: AiPolicyHead,
        state: MatchState,
        perspectiveSeat: TeamSide,
    ): Keys {
        val atom = action.actionType.atomicAction
        val actorId = AiLegalActorDest.actorPlayerId(action)
        val actorIndex = actorId?.let { gameState.aiPlayerIndex(it) }
        val destAbs = AiLegalActorDest.destCoordinate(action)
        val dest = destAbs?.let { gameState.perspectivePitchXy0(it, perspectiveSeat) }
        return when (head) {
            AiPolicyHead.REGULAR_PLAYER_ACTION,
            AiPolicyHead.BALL_GUARD         -> Keys(actorIndex = actorIndex, dest = dest)
            AiPolicyHead.GEOMETRY_OR_ESCAPE -> Keys(
                actorIndex = actorIndex,
                dest = if (atom == AtomicAction.Decline) null else dest,
                escape = atom == AtomicAction.Decline,
            )
            AiPolicyHead.CLAIM_CHALLENGE -> Keys(
                challengeType = (action as LegalAction.ClaimChallenge).claimCondition.ordinal,
            )
            AiPolicyHead.REPLACE_CHALLENGE -> Keys(
                challengeType = (action as LegalAction.ReplaceChallenge).claimCondition.ordinal,
            )
            AiPolicyHead.KEEP_OR_REROLL -> Keys(
                binaryChoice = when (atom) {
                    AtomicAction.Decline -> 0
                    AtomicAction.Reroll  -> 1
                    // Co-list with Do-Over on the same menu (width-3 binary).
                    AtomicAction.DoOver -> 2
                    else                -> error("KEEP_OR_REROLL unexpected atom=$atom")
                },
            )
            AiPolicyHead.DO_OVER_OR_DECLINE -> Keys(
                binaryChoice = when (atom) {
                    AtomicAction.DoOver  -> 0
                    AtomicAction.Decline -> 1
                    else                 -> error("DO_OVER_OR_DECLINE unexpected atom=$atom")
                },
            )
            AiPolicyHead.BLOCK_FACE_ORDER      -> {
                val order = (action as LegalAction.ChooseBlockFaceOrder).orderedFaces
                val index = distinctFaceOrders(order).indexOf(order)
                check(index >= 0) { "face order $order not in distinctFaceOrders" }
                Keys(faceOrderIndex = index)
            }
            AiPolicyHead.PLAY_BONUS_OR_DECLINE -> Keys(
                playBonusIndex = when (atom) {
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
        }
    }

    private fun checkHeadKeys(choices: List<AiLegalChoiceDto>, head: AiPolicyHead) {
        for (choice in choices) {
            check(choice.policyHead == head) { "mixed policyHead in one menu" }
            when (head) {
                AiPolicyHead.REGULAR_PLAYER_ACTION,
                AiPolicyHead.BALL_GUARD         -> {
                    check(choice.actorIndex != null) { "$head row missing actorIndex id=${choice.action.id}" }
                    check(choice.dest != null) { "$head row missing dest id=${choice.action.id}" }
                }
                AiPolicyHead.GEOMETRY_OR_ESCAPE -> {
                    check(choice.escape != null) { "H1e row missing escape id=${choice.action.id}" }
                    if (choice.escape == false) {
                        check(choice.actorIndex != null && choice.dest != null) { "H1e take missing actor/dest id=${choice.action.id}" }
                    }
                }
                AiPolicyHead.CLAIM_CHALLENGE,
                AiPolicyHead.REPLACE_CHALLENGE -> check(choice.challengeType != null) { "$head missing challengeType" }
                AiPolicyHead.KEEP_OR_REROLL,
                AiPolicyHead.DO_OVER_OR_DECLINE    -> check(choice.binaryChoice != null) { "$head missing binaryChoice" }
                AiPolicyHead.BLOCK_FACE_ORDER      -> check(choice.faceOrderIndex != null) { "H6 missing faceOrderIndex" }
                AiPolicyHead.PLAY_BONUS_OR_DECLINE -> check(choice.playBonusIndex != null) { "H7 missing playBonusIndex" }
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
