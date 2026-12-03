package com.mhaefele.gridiron.game.opponent.onnx

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes
import com.mhaefele.gridiron.api.ai.mapping.AiObsPacker
import com.mhaefele.gridiron.api.ai.mapping.AiStepMapper
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.opponent.OpponentStrategy
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.shared.OnnxOpponentProfile
import org.springframework.stereotype.Component

/**
 * Builds per-profile [OpponentStrategy] instances over classpath ``ai-opponent/{profile}/``.
 *
 * Pack live step → catalog logits → masked-argmax over [AiLegalChoiceDto.catalogIndex].
 */
@Component
class OnnxOpponentFactory(
    private val steps: AiStepMapper,
    private val obsPacker: AiObsPacker,
    private val policy: OnnxPolicySession,
) {
    fun forProfile(profile: OnnxOpponentProfile): OpponentStrategy {
        policy.ensureLoaded(profile)
        return ProfileStrategy(profile)
    }

    /** Wire / request id → enum; unknown ids fail fast. */
    fun forProfile(profileId: String): OpponentStrategy {
        val profile = OnnxOpponentProfile.fromId(profileId) ?: error("Unknown onnx profile '$profileId'")
        return forProfile(profile)
    }

    private inner class ProfileStrategy(
        private val profile: OnnxOpponentProfile,
    ) : OpponentStrategy {
        override fun chooseAction(state: MatchState, legal: List<LegalAction>): LegalAction {
            require(legal.isNotEmpty()) { "No legal actions to choose from" }
            val step = steps.toAiStepDto(state, legal, state.actingSeat())
            val rows = step.harness.legalRows
            check(rows.isNotEmpty()) { "AI legal menu empty after filter (gui legal=${legal.size})" }
            val logits = policy.catalogLogits(profile, obsPacker.pack(step.policy.obs), rows)
            val chosenId = argmaxLegal(rows, logits).action.id
            return legal.firstOrNull { it.id == chosenId } ?: error("Chosen legalActionId=$chosenId not in GUI legal set")
        }
    }

    private fun argmaxLegal(rows: List<AiLegalChoiceDto>, logits: FloatArray): AiLegalChoiceDto {
        require(logits.size == AiPolicyHeadAxes.GYM_CATALOG_N) { "logits width ${logits.size} != ${AiPolicyHeadAxes.GYM_CATALOG_N}" }
        var best = rows.first()
        var bestScore = logits[best.catalogIndex]
        for (i in 1 until rows.size) {
            val row = rows[i]
            val score = logits[row.catalogIndex]
            if (score > bestScore) {
                best = row
                bestScore = score
            }
        }
        return best
    }
}
