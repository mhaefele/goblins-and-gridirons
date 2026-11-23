package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.model.MatchState
import org.springframework.stereotype.Component

/**
 * Path-track + final drill grade after one action when [MatchState.trainingEpisode] is set.
 *
 * Owned here (not on [com.mhaefele.gridiron.game.turn.MatchActionRunner]’s type graph alone) so the
 * runner can always apply grade after crank without depending on the full [TrainingScenarios]
 * placement façade — and so ephemeral play (bank, lookahead) cannot forget grading.
 */
@Component
class TrainingDrillGrader(
    private val trainingScenarios: TrainingScenarios,
) {
    fun applyAfterPlay(session: MatchMutator, before: MatchState, action: LegalAction) {
        if (session.trainingEpisode == null) return
        session.replaceTrainingEpisode(
            trainingScenarios.updatedTrainingEpisode(before, session.toMatchState(), action),
        )
    }
}
