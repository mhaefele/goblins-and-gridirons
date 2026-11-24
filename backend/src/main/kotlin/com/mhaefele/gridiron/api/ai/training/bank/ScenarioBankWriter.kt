package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.model.TrainingScenarioEnum
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * Append-only **JSON Lines** writer — one file per scenario/difficulty.
 * Each line is a full JSON object ([ScenarioBankOpeningRecord]); the file is not one JSON array.
 */
@Component
class ScenarioBankWriter(
    private val jsonMapper: JsonMapper,
) {
    fun append(outDir: Path, record: ScenarioBankOpeningRecord): Path {
        val episode = requireNotNull(record.state.trainingEpisode) { "ScenarioBankWriter requires trainingEpisode on state" }
        Files.createDirectories(outDir)
        val file = fileFor(outDir, episode.scenario, episode.difficulty)
        val line = jsonMapper.writeValueAsString(record) + "\n"
        Files.writeString(file, line, StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        return file
    }

    fun fileFor(outDir: Path, scenario: TrainingScenarioEnum, difficulty: Int): Path =
        outDir.resolve("${scenario.name}_d$difficulty.jsonl")
}
