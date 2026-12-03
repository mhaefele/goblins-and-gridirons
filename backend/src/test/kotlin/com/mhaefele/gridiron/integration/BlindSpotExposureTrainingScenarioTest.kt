package com.mhaefele.gridiron.integration

import com.mhaefele.gridiron.api.MatchGame
import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotExportMeta
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotExportRecord
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotTag
import com.mhaefele.gridiron.game.legalmoves.LegalMovesGenerator
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.persistence.PersistentMatchStates
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import tools.jackson.databind.json.JsonMapper

/** BlindSpot SCORE / EXPOSURE open + soft-mask from classpath bank partitions. */
class BlindSpotExposureTrainingScenarioTest : BaseApiTest() {
    @Autowired
    private lateinit var matchGame: MatchGame

    @Autowired
    private lateinit var trainingScenarios: TrainingScenarios

    @Autowired
    private lateinit var legalMovesGenerator: LegalMovesGenerator

    @Autowired
    private lateinit var jsonMapper: JsonMapper

    @Test
    fun `BLINDSPOT_SCORE opens with score-gain target and soft-mask`() {
        val opened = matchGame.createScenarioMatch(
            scenario = TrainingScenarioEnum.BLINDSPOT_SCORE,
            difficulty = 0,
            episodeMode = TrainingEpisodeMode.EVAL,
            awayControlledBy = CoachControl.HUMAN,
            trainerSide = TeamSide.HOME,
        )
        val episode = opened.trainingEpisode!!
        assertThat(episode.scenario).isEqualTo(TrainingScenarioEnum.BLINDSPOT_SCORE)
        assertThat(episode.drillStatus.isInProgress).isTrue()
        assertThat(episode.softMaskActionIds).isNotEmpty()
        assertThat(episode.openingTurnScoreGainTarget).isNotNull().isGreaterThan(0)
        assertThat(opened.actingSeat()).isEqualTo(TeamSide.HOME)

        val legals = legalMovesGenerator.forActingCoach(opened)
        val soft = legals.filter { trainingScenarios.isSoftMaskScenarioMove(it, opened) }
        assertThat(soft).hasSize(1)
        assertThat(soft.single().id).isEqualTo(episode.currentSoftMaskActionId())
        assertThat(legals.none { trainingScenarios.isPassingScenarioMove(it, opened) }).isTrue()
    }

    @Test
    fun `BLINDSPOT_EXPOSURE opens soft-mask-only with null score target`() {
        val opened = matchGame.createScenarioMatch(
            scenario = TrainingScenarioEnum.BLINDSPOT_EXPOSURE,
            difficulty = 0,
            episodeMode = TrainingEpisodeMode.EVAL,
            awayControlledBy = CoachControl.HUMAN,
            trainerSide = TeamSide.HOME,
        )
        val episode = opened.trainingEpisode!!
        assertThat(episode.scenario).isEqualTo(TrainingScenarioEnum.BLINDSPOT_EXPOSURE)
        assertThat(episode.drillStatus.isInProgress).isTrue()
        assertThat(episode.softMaskActionIds).isNotEmpty()
        assertThat(episode.openingTurnScoreGainTarget).isNull()
        assertThat(opened.actingSeat()).isEqualTo(TeamSide.HOME)

        val legals = legalMovesGenerator.forActingCoach(opened)
        val soft = legals.filter { trainingScenarios.isSoftMaskScenarioMove(it, opened) }
        assertThat(soft).hasSize(1)
        assertThat(soft.single().id).isEqualTo(episode.currentSoftMaskActionId())
        assertThat(legals.none { trainingScenarios.isPassingScenarioMove(it, opened) }).isTrue()
    }

    @Test
    fun `BlindSpotExportRecord with pending round-trips through PersistentMatchState`() {
        val seeded = matchGame.createScenarioMatch(
            scenario = TrainingScenarioEnum.TD_RUN,
            difficulty = 0,
            episodeMode = TrainingEpisodeMode.EVAL,
            awayControlledBy = CoachControl.HUMAN,
            trainerSide = TeamSide.HOME,
        )
        val softIds = legalMovesGenerator.forActingCoach(seeded)
            .filter { trainingScenarios.isSoftMaskScenarioMove(it, seeded) }
            .map { it.id }
        assertThat(softIds).isNotEmpty()
        val record = BlindSpotExportRecord(
            state = PersistentMatchStates.fromDomain(
                seeded.copy(dice = null, trainingEpisode = null),
            ),
            diceSeed = 42L,
            softMaskActionIds = softIds,
            meta = BlindSpotExportMeta(
                tags = listOf(BlindSpotTag.MISSED_CLAIM),
                gameIndex = 0,
                disagreementOrdinalInTurn = 1,
                modelActionId = softIds.first(),
                advisorPointsOwnTurn = 4,
            ),
        )
        val json = jsonMapper.writeValueAsString(record)
        val back = jsonMapper.readValue(json, BlindSpotExportRecord::class.java)
        assertThat(back.softMaskActionIds).isEqualTo(record.softMaskActionIds)
        assertThat(back.state.currentTurnState.pendingDecision).isNotNull()
        assertThat(PersistentMatchStates.toDomain(back.state).actingSeat()).isEqualTo(TeamSide.HOME)
    }
}
