package com.mhaefele.gridiron.game.action.pending.mark

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.pending.PendingDecisionLegalMovesGenerator
import com.mhaefele.gridiron.game.action.pending.block.BlockLegalMovesGenerator
import com.mhaefele.gridiron.game.action.pending.sidestep.SidestepLegalMovesGenerator
import com.mhaefele.gridiron.game.legalmoves.ActionAttachedBonuses
import com.mhaefele.gridiron.game.legalmoves.followUpMoves
import com.mhaefele.gridiron.game.legalmoves.freeBlockMoves
import com.mhaefele.gridiron.game.legalmoves.freeSidestepMoves
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.catalog.BonusPlay
import com.mhaefele.gridiron.model.pending.MarkContinuation
import org.springframework.context.annotation.Lazy
import org.springframework.stereotype.Component

/**
 * Legal moves for [MarkContinuation].
 * Mirrors [MarkResolver] child delegation into Sidestep / Block.
 */
@Component
class MarkLegalMovesGenerator(
    @Lazy private val sidestepLegalMovesGenerator: SidestepLegalMovesGenerator,
    @Lazy private val blockLegalMovesGenerator: BlockLegalMovesGenerator,
) : PendingDecisionLegalMovesGenerator<MarkContinuation>() {
    override fun generate(
        state: MatchState,
        pending: MarkContinuation,
    ): List<LegalAction> {
        val ongoing = pending.ongoingMark
        val board = state.board
        val turn = state.currentTurnState
        val cards = state.cards
        return when (ongoing.stage) {
            OngoingMark.MarkStage.HANDLE_SLIP_AWAY               -> {
                // Dance-Step shape: Sidestep rows spend Slip Away on take; DeclineBonus = don’t.
                val coach = checkNotNull(ongoing.respondingCoach) { "HANDLE_SLIP_AWAY missing respondingCoach" }
                val marker = board.player(ongoing.playerId)
                val marked = board.players.values.filter { ally ->
                    ally.team == coach && ally.status == com.mhaefele.gridiron.model.board.PlayerStatus.STANDING && com.mhaefele.gridiron.game.action.utils.playerMarksOpponent(marker, ally, board)
                }
                val steps = marked
                    .flatMap { ally -> freeSidestepMoves(ally, board) }
                    .filterIsInstance<LegalAction.Sidestep>()
                    .map { it.copy(requiredBonusCard = BonusPlay.`Slip Away`) }
                steps + LegalAction.DeclineBonus
            }
            OngoingMark.MarkStage.DELEGATE_INTERRUPT_SIDESTEP    -> {
                val nested = checkNotNull(ongoing.nestedSidestep) { "DELEGATE_INTERRUPT_SIDESTEP missing nestedSidestep" }
                sidestepLegalMovesGenerator.generate(state, nested)
            }
            OngoingMark.MarkStage.HANDLE_ABILITY_FOLLOW_UP       -> {
                val ability = checkNotNull(ongoing.offeredAbility) { "HANDLE_ABILITY_FOLLOW_UP missing ability" }
                val playerId = ongoing.offeredAbilityPlayerId ?: ongoing.playerId
                ability.followUpMoves(board.player(playerId), board) + LegalAction.Skip(playerId)
            }
            OngoingMark.MarkStage.DELEGATE_ABILITY_FREE_ACTION   -> {
                val nested = checkNotNull(ongoing.nestedBlock) { "DELEGATE_ABILITY_FREE_ACTION missing nestedBlock" }
                blockLegalMovesGenerator.generate(state, nested)
            }
            OngoingMark.MarkStage.HANDLE_MARK_BONUS_CARDS        -> {
                // Dance-Step shape: Block rows tagged with Momentum / All-In; DeclineBonus = don’t.
                val coach = checkNotNull(ongoing.respondingCoach) { "HANDLE_MARK_BONUS_CARDS missing respondingCoach" }
                val blocks = freeBlockMoves(board.player(ongoing.playerId), board).filterIsInstance<LegalAction.Block>()
                val used = turn.bonusPlaysUsedThisTurn
                val tagged = buildList {
                    if (ActionAttachedBonuses.hasHandCard(cards, coach, BonusPlay.Momentum, used)) {
                        addAll(blocks.map { it.copy(requiredBonusCard = BonusPlay.Momentum) })
                    }
                    if (ActionAttachedBonuses.hasHandCard(cards, coach, BonusPlay.`All-In Tackle`, used)) {
                        addAll(blocks.map { it.copy(requiredBonusCard = BonusPlay.`All-In Tackle`) })
                    }
                }
                tagged + LegalAction.DeclineBonus
            }
            OngoingMark.MarkStage.DELEGATE_MARK_BONUS_FREE_BLOCK -> {
                val nested = checkNotNull(ongoing.nestedBlock) { "DELEGATE_MARK_BONUS_FREE_BLOCK missing nestedBlock" }
                blockLegalMovesGenerator.generate(state, nested)
            }
            else                                                 -> error("MarkContinuation legal moves unexpected stage ${ongoing.stage}")
        }
    }
}
