package com.mhaefele.gridiron.api.ai.export

import com.mhaefele.gridiron.api.ai.dto.packed.ExpertStepRecord
import com.mhaefele.gridiron.api.ai.mapping.AiPackedMapper
import com.mhaefele.gridiron.api.ai.mapping.AiStepMapper
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.dto.StoredDomainEvent
import com.mhaefele.gridiron.model.MatchState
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
        // [legal] is already the AI pick-one menu ([ExpertGameExporter]); chosen is on that list.
        val step = steps.toAiStepDto(state, legal, perspectiveSeat = acting)
        val rows = step.harness.legalRows
        val chosenRow = rows.firstOrNull { it.action.id == chosen.id } ?: error("chosen ${chosen.id.value} missing from AI legalRows (export must pick from pick-one menu)")
        return ExpertStepRecord(
            policy = packed.pack(step).policy,
            chosenLegalActionId = chosen.id,
            chosenCatalogIndex = chosenRow.catalogIndex,
            legalCatalogIndex = rows.map { it.catalogIndex },
            legalPitchActorLin = rows.map { it.pitchActorLin },
            legalPitchDestLin = rows.map { it.pitchDestLin },
            episodeFamily = episodeFamily.get(),
        )
    }
}
