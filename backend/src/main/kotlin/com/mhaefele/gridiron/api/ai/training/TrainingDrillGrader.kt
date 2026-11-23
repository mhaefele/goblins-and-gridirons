package com.mhaefele.gridiron.api.ai.training

import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.turn.MatchMutator
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingDrillStatus
import com.mhaefele.gridiron.model.TrainingEpisodeConfig
import org.springframework.stereotype.Component

/**
 * Path-track + final drill grade after one action when [MatchState.trainingEpisode] is set.
 *
 * Also sticky-[TrainingDrillStatus.DISTRACTED] when still [TrainingDrillStatus.ON_PATH] but
 * [AbstractTrainingScenario.isLessonBudgetDoomed] — same draw live menus got from path-dry
 * refresh, without regenerating legals inside `play`.
 *
 * Owned here so [com.mhaefele.gridiron.game.turn.MatchActionRunner.play] always updates the
 * episode after crank (submit, bank, placement) and callers do not grade again.
 */
@Component
class TrainingDrillGrader(
    private val trainingScenarios: TrainingScenarios,
) {
    fun applyAfterPlay(session: MatchMutator, before: MatchState, action: LegalAction) {
        if (session.trainingEpisode == null) return
        val after = session.toMatchState()
        var episode = trainingScenarios.updatedTrainingEpisode(before, after, action)
        episode = distractIfLessonBudgetDoomed(after.copy(trainingEpisode = episode), episode)
        session.replaceTrainingEpisode(episode)
    }

    private fun distractIfLessonBudgetDoomed(after: MatchState, episode: TrainingEpisodeConfig): TrainingEpisodeConfig {
        if (episode.drillStatus != TrainingDrillStatus.ON_PATH) return episode
        if (!trainingScenarios.implementation(episode.scenario).isLessonBudgetDoomed(after)) return episode
        return episode.copy(drillStatus = TrainingDrillStatus.DISTRACTED)
    }
}
