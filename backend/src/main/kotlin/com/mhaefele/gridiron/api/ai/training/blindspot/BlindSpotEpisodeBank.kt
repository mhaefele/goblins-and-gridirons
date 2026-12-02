package com.mhaefele.gridiron.api.ai.training.blindspot

import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * In-memory BlindSpot JSONL bank for [com.mhaefele.gridiron.model.TrainingScenarioEnum.BLINDSPOT_EXPOSURE].
 *
 * Load once from classpath `blindspots/exposure.jsonl`, shuffle, then [next] round-robins —
 * covers every line before repeats; not pure random.
 */
@Component
class BlindSpotEpisodeBank(
    private val jsonMapper: JsonMapper,
    private val resourceLoader: ResourceLoader,
) {
    private val records: List<BlindSpotExportRecord> by lazy { loadShuffled() }
    private val cursor = AtomicInteger(0)

    fun size(): Int = records.size

    fun next(): BlindSpotExportRecord {
        val list = records
        require(list.isNotEmpty()) { "BlindSpot bank is empty — ship classpath:blindspots/exposure.jsonl" }
        val i = Math.floorMod(cursor.getAndIncrement(), list.size)
        return list[i]
    }

    private fun loadShuffled(): List<BlindSpotExportRecord> {
        val resource = resourceLoader.getResource("classpath:blindspots/exposure.jsonl")
        require(resource.exists()) { "classpath:blindspots/exposure.jsonl missing" }
        return resource.inputStream.bufferedReader().readLines()
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { jsonMapper.readValue(it, BlindSpotExportRecord::class.java) }
            .toList()
            .shuffled(Random.Default)
    }
}
