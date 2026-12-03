package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.model.MatchState
import org.springframework.stereotype.Component

/**
 * After every training [com.mhaefele.gridiron.game.turn.MatchActionRunner.play], apply curriculum
 * status via the single writer ([TrainingScenarioGrading]):
 *
 * 1. Soft-mask head drop ([TrainingScenarios.updatedTrainingEpisode]) then
 *    [TrainingScenarioGrading.applyAfterOpeningSubmit] (path-track / PASS / DISTRACTED / score)
 * 2. [TrainingEpisodeEnd.finalizeIfLessonClosed] → [TrainingScenarioGrading.closeIncompleteDrill]
 *
 * Callers must not grade again. Experience turns after a final status see
 * [com.mhaefele.gridiron.model.TrainingDrillStatus.isFinal].
 */
@Component
class TrainingDrillGrader(
    private val trainingScenarios: TrainingScenarios,
) {
    fun applyAfterPlay(session: MatchMutator, before: MatchState, action: LegalAction) {
        if (session.trainingEpisode == null) return
        val after = session.toMatchState()
        var episode = trainingScenarios.updatedTrainingEpisode(before, after, action)
        episode = TrainingEpisodeEnd.finalizeIfLessonClosed(after.copy(trainingEpisode = episode))
        session.replaceTrainingEpisode(episode)
    }
}
