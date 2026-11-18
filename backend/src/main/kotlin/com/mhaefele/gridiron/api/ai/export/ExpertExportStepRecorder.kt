package com.mhaefele.gridiron.api.ai.export

import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.packed.ExpertStepRecord
import com.mhaefele.gridiron.api.ai.mapping.AiCatalogPickOne
import com.mhaefele.gridiron.api.ai.mapping.AiLegalChoiceMapper
import com.mhaefele.gridiron.api.ai.mapping.AiPackedMapper
import com.mhaefele.gridiron.api.ai.mapping.AiStepMapper
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.dto.StoredDomainEvent
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.shared.LegalActionId
import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.stereotype.Component
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.zip.GZIPOutputStream

@Component
class ExpertExportStepRecorder(
    private val steps: AiStepMapper,
    private val packed: AiPackedMapper,
    private val legalChoices: AiLegalChoiceMapper,
) : ExportStepRecorder<ExpertStepRecord> {
    /**
     * # DEVIATION: episode family is dump-stats only; [ExportStepRecorder] is shared with
     * integration export which has no tags. ThreadLocal matches the exporter's per-game worker.
     */
    private val episodeFamily = ThreadLocal.withInitial { ExpertStepRecord.EPISODE_FAMILY_REGULAR }

    override fun beginEpisode(family: String) {
        require(family == ExpertStepRecord.EPISODE_FAMILY_SCENARIO || family == ExpertStepRecord.EPISODE_FAMILY_REGULAR) { "episodeFamily must be scenario|regular, got $family" }
        episodeFamily.set(family)
    }

    override fun endEpisode() {
        episodeFamily.set(ExpertStepRecord.EPISODE_FAMILY_REGULAR)
    }

    override fun openWriter(request: ExpertExportRequest): BufferedWriter {
        val gzip = GZIPOutputStream(Files.newOutputStream(request.out))
        return BufferedWriter(OutputStreamWriter(gzip, StandardCharsets.UTF_8), 256 * 1024)
    }

    override fun recordStep(state: MatchState, legal: List<LegalAction>, chosen: LegalAction, acting: TeamSide, events: List<StoredDomainEvent>): ExpertStepRecord {
        val step = steps.toAiStepDto(state, legal, perspectiveSeat = acting)
        val rows = step.harness.legalRows
        // Pick-one may drop twins; BC labels the surviving catalog cell (same complete-move key).
        val labelId = remappedChosenId(chosen, legal, acting, state, rows)
        // TODO(multi-head clone): also dump head-axis sample for BC labels.
        return ExpertStepRecord(
            policy = packed.pack(step).policy,
            chosenLegalActionId = labelId,
            episodeFamily = episodeFamily.get(),
        )
    }

    private fun remappedChosenId(
        chosen: LegalAction,
        legal: List<LegalAction>,
        acting: TeamSide,
        state: MatchState,
        collapsed: List<AiLegalChoiceDto>,
    ): LegalActionId {
        if (collapsed.any { it.action.id == chosen.id }) return chosen.id
        val raw = legalChoices.toLegalChoicesUncollapsed(legal, acting, state)
        val chosenRow = raw.firstOrNull { it.action.id == chosen.id } ?: error("chosen ${chosen.id.value} missing from engine legal menu")
        val key = AiCatalogPickOne.catalogKey(chosenRow)
        val survivor = collapsed.firstOrNull { AiCatalogPickOne.catalogKey(it) == key } ?: error("chosen ${chosen.id.value} collapsed with no survivor key=$key")
        return survivor.action.id
    }
}
