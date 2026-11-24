package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.model.catalog.ChallengeCardCatalog
import com.mhaefele.gridiron.integration.support.BaseApiTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ChallengeCardSetupApiTest : BaseApiTest() {

    @Test
    fun `create match deals three actives and a visible deck top`() {
        val created = api.createMatch(api.defaultCreateMatchRequest())
        val challenges = created.snapshot.gameState.challenges
        val catalog = ChallengeCardCatalog.allCards().map { it.challenge }.toSet()

        // Create-time shuffle is live RandomDiceRoller (scripts do not own deck entropy) — assert shape.
        assertThat(challenges.activeSlots).hasSize(3)
        assertThat(challenges.activeSlots).allMatch { it != null }
        assertThat(challenges.activeSlots.map { it!!.challengeCondition }).allMatch { it in catalog }
        assertThat(challenges.deckTop).isNotNull
        assertThat(challenges.deckTop!!.challengeCondition).isIn(catalog)
        assertThat(challenges.deckRemaining).isEqualTo(23)
        assertThat(challenges.discardCount).isZero()
        assertThat(challenges.activeSlots.map { it!!.title }).doesNotContain("Stick Close", "Do-Over")
    }
}
