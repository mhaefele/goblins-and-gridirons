package com.mhaefele.gridiron.game.opponent.onnx

import com.mhaefele.gridiron.api.ai.dto.AiObsLayout
import com.mhaefele.gridiron.api.ai.mapping.AiGameStateMapper
import com.mhaefele.gridiron.api.ai.mapping.AiStepMapper
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.dice.dto.bestEnforcerOrder
import com.mhaefele.gridiron.game.opponent.OpponentStrategy
import com.mhaefele.gridiron.game.opponent.onnx.schema15.ConditionalFactorPicker
import com.mhaefele.gridiron.game.opponent.onnx.schema15.Schema15Layout
import com.mhaefele.gridiron.game.opponent.onnx.schema15.Schema15LegalChoiceMapper
import com.mhaefele.gridiron.game.opponent.onnx.schema15.Schema15LegalPacker
import com.mhaefele.gridiron.game.opponent.onnx.schema15.Schema15ObsPacker
import com.mhaefele.gridiron.game.opponent.onnx.schema15.Schema15OnnxSession
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.shared.OnnxOpponentProfile
import org.springframework.stereotype.Component

/**
 * Builds per-profile [OpponentStrategy] instances over classpath ``ai-opponent/{profile}/``.
 *
 * Dispatches by manifest `schemaVersion`: 15 → factor-logit side package.
 * Join-score schema-16..25 artifacts are obsolete after multi-head (schema 26) —
 * TODO(multi-head ONNX): export MultiDiscrete heads and seat them here.
 *
 * SCHEMA15_DELETE: drop schema15 ctor deps, imports, [Schema15ProfileStrategy], and the
 * `Schema15Layout.SCHEMA_VERSION` arm — keep multi-head only. Grep SCHEMA15_DELETE.
 */
@Component
class OnnxOpponentFactory(
    private val steps: AiStepMapper,
    private val gameState: AiGameStateMapper, // SCHEMA15_DELETE: only used by Schema15ProfileStrategy
    private val policy: OnnxPolicySession,
    private val schema15: Schema15OnnxSession, // SCHEMA15_DELETE
    private val schema15Choices: Schema15LegalChoiceMapper, // SCHEMA15_DELETE
    private val factorPicker: ConditionalFactorPicker, // SCHEMA15_DELETE
) {
    fun forProfile(profile: OnnxOpponentProfile): OpponentStrategy {
        val version = policy.manifestSchemaVersion(profile)
            ?: error("ONNX profile '${profile.id}' artifacts missing")
        return when (version) {
            // SCHEMA15_DELETE: remove this arm
            Schema15Layout.SCHEMA_VERSION -> {
                schema15.ensureLoaded(profile)
                Schema15ProfileStrategy(profile)
            }
            AiObsLayout.SCHEMA_VERSION ->
                error(
                    "ONNX opponent '${profile.id}' is schema ${AiObsLayout.SCHEMA_VERSION} multi-head — " +
                        "export not implemented yet (join-score Discrete row index is gone)",
                )
            else ->
                error(
                    "ONNX opponent '${profile.id}' file is an old or unsupported version " +
                        "(schemaVersion=$version; join-score 16–25 retired with multi-head). " +
                        "Re-export for schema ${AiObsLayout.SCHEMA_VERSION} when ready.",
                )
        }
    }

    /** Wire / request id → enum; unknown ids fail fast. */
    fun forProfile(profileId: String): OpponentStrategy {
        val profile = OnnxOpponentProfile.fromId(profileId) ?: error("Unknown onnx profile '$profileId'")
        return forProfile(profile)
    }

    /** SCHEMA15_DELETE: remove this strategy class. */
    private inner class Schema15ProfileStrategy(
        private val profile: OnnxOpponentProfile,
    ) : OpponentStrategy {
        override fun chooseAction(state: MatchState, legal: List<LegalAction>): LegalAction {
            require(legal.isNotEmpty()) { "No legal actions to choose from" }
            settleEnforcerOrder(legal)?.let { return it }
            val perspective = state.actingSeat()
            steps.checkLiveAiLegals(state, legal)
            val choices = schema15Choices.toLegalChoices(legal, perspective)
            check(choices.isNotEmpty()) { "schema-15 AI legal choices empty after filter (gui legal=${legal.size})" }
            val packedMoves = Schema15LegalPacker.legalMoves(choices)
            // Live AiObsPacker is schema 27 (2825); classpath ONNX needs frozen schema-15 (3922).
            val obs = Schema15ObsPacker.pack(gameState.toAiNestedObsDto(state, perspective, legal))
            val logits = schema15.factorLogits(profile, obs)
            val factors = factorPicker.pickDeterministic(packedMoves, logits)
            val row = factorPicker.resolveRowIndex(packedMoves, factors)
            val chosenId = choices[row].legalActionId
            return legal.firstOrNull { it.id == chosenId } ?: error("Chosen legalActionId=$chosenId not in GUI legal set")
        }
    }

    /** Pre-settle Enforcer order (schema 15 has no face-order kind). */
    private fun settleEnforcerOrder(legal: List<LegalAction>): LegalAction? {
        val orders = legal.filterIsInstance<LegalAction.ChooseBlockFaceOrder>()
        if (orders.isEmpty()) return null
        val preferred = bestEnforcerOrder(orders.first().orderedFaces)
        return orders.firstOrNull { it.orderedFaces == preferred } ?: orders.first()
    }
}
