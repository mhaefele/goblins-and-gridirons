package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.model.MatchState
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper

/** Builds [ScenarioBankFingerprint] from [ScenarioBankFingerprintInputs]. */
@Component
internal class ScenarioBankFingerprints(
    private val jsonMapper: JsonMapper,
) {
    fun of(state: MatchState): ScenarioBankFingerprint =
        ScenarioBankFingerprintInputs.from(state).toFingerprint(jsonMapper)
}
