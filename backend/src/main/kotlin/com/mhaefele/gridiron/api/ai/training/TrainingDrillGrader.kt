package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.model.MatchState
import org.springframework.stereotype.Component

/**
 * After every training [com.mhaefele.gridiron.game.turn.MatchActionRunner.play], update
 * [com.mhaefele.gridiron.model.TrainingDrillStatus] so it stays complete:
 *
 * 1. Submit path-track + PASS / DISTRACTED ([TrainingScenarios.updatedTrainingEpisode], including
 *    budget-doom DISTRACTED while ON_PATH)
 * 2. [TrainingEpisodeEnd.finalizeIfLessonClosed] — if the opening turn / match is over and status
 *    is still live → [com.mhaefele.gridiron.model.TrainingDrillStatus.CLOSED]
 *
 * Callers must not grade again. Experience turns after [CLOSED] / [PASS] / [DISTRACTED] see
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
