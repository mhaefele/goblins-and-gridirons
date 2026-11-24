package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.api.MatchGame
import com.mhaefele.gridiron.api.ai.training.TrainingScenarioTeamPicker
import com.mhaefele.gridiron.api.ai.training.TrainingScenarios
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.model.catalog.TeamCatalog
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.shared.TrainingEpisodeMode
import com.mhaefele.gridiron.spring.InMemoryDomainEventRepository
import com.mhaefele.gridiron.spring.InMemoryMatchRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.nio.file.Files

/**
 * Headless bank builder for the hard multi-step claim drills.
 *
 * Opens via [MatchGame.createMatch] + [TrainingScenarios.openScenario] (opened [MatchState] stays
 * in-memory — not saved). Expands with [ScenarioBankExpander], appends JSONL, deletes the blank.
 *
 * Each successful opening is appended + fsynced before the next starts — Ctrl-C keeps finished lines.
 * [ScenarioBankRequest.openingsPerSlot] `0` = round-robin forever until the process is killed.
 */
@Component
class ScenarioBankExporter(
    private val matchGame: MatchGame,
    private val trainingScenarios: TrainingScenarios,
    private val repository: InMemoryMatchRepository,
    private val eventRepository: InMemoryDomainEventRepository,
    private val expander: ScenarioBankExpander,
    private val writer: ScenarioBankWriter,
) {
    fun export(request: ScenarioBankRequest) {
        require(request.openingsPerSlot >= 0) { "openingsPerSlot must be >= 0 (0 = forever)" }
        require(request.difficulties.first >= 0 && request.difficulties.last <= 5) { "difficulties must be within 0..5" }
        val forever = request.openingsPerSlot == 0
        log.info(
            "scenario-bank openingsPerSlot={} forever={} scenarios={} difficulties={} out={}",
            request.openingsPerSlot,
            forever,
            request.scenarios.map { it.name },
            "${request.difficulties.first}..${request.difficulties.last}",
            request.outDir.toAbsolutePath(),
        )
        var wrote = 0
        var failed = 0
        var round = 0
        while (true) {
            round++
            for (scenario in request.scenarios) {
                for (difficulty in request.difficulties) {
                    val slotLabel = if (forever) "round=$round" else "$round/${request.openingsPerSlot}"
                    try {
                        val record = generateOne(scenario, difficulty)
                        val file = writer.append(request.outDir, record)
                        wrote++
                        val disagree = record.stats.disagree
                        val disagreeLastStep = record.stats.disagreeLastStep
                        log.info(
                            "scenario-bank ok {} d{} {} classifications={} reachesPassFanout={} expansions={} " +
                                "disagree={}/{} (heurOnly={} reachesPassOnly={}) lastStep={}/{} " +
                                "(heurOnly={} reachesPassOnly={}) deltaDepths={} fileBytes={} seed={} file={}",
                            scenario.name,
                            difficulty,
                            slotLabel,
                            record.stats.classificationCount,
                            record.stats.maxReachesPassFanout,
                            record.stats.expansions,
                            disagree.agree,
                            disagree.legals,
                            disagree.heuristicOnly,
                            disagree.reachesPassOnly,
                            disagreeLastStep.agree,
                            disagreeLastStep.legals,
                            disagreeLastStep.heuristicOnly,
                            disagreeLastStep.reachesPassOnly,
                            record.deltas.size,
                            Files.size(file),
                            record.diceSeed.value,
                            file.fileName,
                        )
                    } catch (ex: Exception) {
                        failed++
                        log.error("scenario-bank failed {} d{} {}", scenario.name, difficulty, slotLabel, ex)
                    }
                }
            }
            if (!forever && round >= request.openingsPerSlot) break
        }
        log.info("scenario-bank done wrote={} failed={} out={}", wrote, failed, request.outDir.toAbsolutePath())
        if (!forever) {
            check(failed == 0) { "scenario-bank: $failed openings failed (wrote $wrote)" }
        }
    }

    private fun generateOne(scenario: TrainingScenarioEnum, difficulty: Int): ScenarioBankOpeningRecord {
        var lastFailure: Exception? = null
        repeat(CREATE_ATTEMPTS) {
            try {
                return openAndExpand(scenario, difficulty)
            } catch (ex: Exception) {
                lastFailure = ex
            }
        }
        throw IllegalStateException("scenario-bank: failed to bank $scenario d$difficulty after $CREATE_ATTEMPTS attempts", lastFailure)
    }

    /**
     * Blank is persisted only so [MatchGame.createMatch] stays on the normal path; the opened
     * curriculum [MatchState] is never saved — expand is fully ephemeral on that object graph.
     */
    private fun openAndExpand(scenario: TrainingScenarioEnum, difficulty: Int): ScenarioBankOpeningRecord {
        val filter = trainingScenarios.implementation(scenario).trainerTeamFilter
        val blank = matchGame.createMatch(
            homeTeamId = TrainingScenarioTeamPicker.pickTrainerTeamId(filter),
            awayTeamId = TeamCatalog.allTeams().random().id,
            homeControlledBy = CoachControl.HARNESS,
            awayControlledBy = CoachControl.HUMAN,
            coachA = TeamSide.HOME,
            announceStart = false,
        )
        try {
            val opened = trainingScenarios.openScenario(
                blank = blank,
                trainerSide = TeamSide.HOME,
                scenario = scenario,
                difficulty = difficulty,
                episodeMode = TrainingEpisodeMode.EVAL,
            )
            return expander.expand(opened)
        } finally {
            repository.delete(blank.id)
            eventRepository.delete(blank.id)
        }
    }

    companion object {
        val DEFAULT_SCENARIOS = listOf(
            TrainingScenarioEnum.CLAIM_STAR_TURN,
            TrainingScenarioEnum.CLAIM_CLEAN_SWEEP,
            TrainingScenarioEnum.CLAIM_KEEP_RUNNING,
            TrainingScenarioEnum.CLAIM_ALL_HANDS,
        )

        private const val CREATE_ATTEMPTS = 8

        private val log = LoggerFactory.getLogger(ScenarioBankExporter::class.java)
    }
}
