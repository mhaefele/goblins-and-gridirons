package com.mhaefele.gridiron.model.jackson

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.mhaefele.gridiron.model.CardState
import com.mhaefele.gridiron.model.board.BallId
import com.mhaefele.gridiron.model.catalog.ChallengeCardCatalog
import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.deser.std.StdDeserializer
import tools.jackson.databind.ser.std.StdSerializer

/**
 * Persist [CardState] card piles as catalog [ChallengeCardDefinition.deckIndex] ints
 * (1–26), reinflated via [ChallengeCardCatalog.card]. Slot holes stay JSON `null`.
 */
class CardStatePersistenceSerializer : StdSerializer<CardState>(CardState::class.java) {
    override fun serialize(value: CardState, gen: JsonGenerator, ctxt: SerializationContext) {
        ctxt.writeValue(gen, value.toPersisted())
    }
}

class CardStatePersistenceDeserializer : StdDeserializer<CardState>(CardState::class.java) {
    override fun deserialize(p: JsonParser, ctxt: DeserializationContext): CardState =
        ctxt.readValue(p, PersistedCardState::class.java).toCardState()
}

@JsonIgnoreProperties(ignoreUnknown = true)
internal data class PersistedCardState(
    val activeSlots: List<Int?>,
    val deck: List<Int>,
    val discard: List<Int> = emptyList(),
    val homeHand: List<Int> = emptyList(),
    val awayHand: List<Int> = emptyList(),
    val claimsThisTurn: Int = 0,
    val ballsPossessedAtTurnStart: Set<BallId> = emptySet(),
)

private fun CardState.toPersisted(): PersistedCardState =
    PersistedCardState(
        activeSlots = activeSlots.map { it?.deckIndex },
        deck = deck.map { it.deckIndex },
        discard = discard.map { it.deckIndex },
        homeHand = homeHand.map { it.deckIndex },
        awayHand = awayHand.map { it.deckIndex },
        claimsThisTurn = claimsThisTurn,
        ballsPossessedAtTurnStart = ballsPossessedAtTurnStart,
    )

private fun PersistedCardState.toCardState(): CardState =
    CardState(
        activeSlots = activeSlots.map { it?.let(ChallengeCardCatalog::card) },
        deck = deck.map(ChallengeCardCatalog::card),
        discard = discard.map(ChallengeCardCatalog::card),
        homeHand = homeHand.map(ChallengeCardCatalog::card),
        awayHand = awayHand.map(ChallengeCardCatalog::card),
        claimsThisTurn = claimsThisTurn,
        ballsPossessedAtTurnStart = ballsPossessedAtTurnStart,
    )
