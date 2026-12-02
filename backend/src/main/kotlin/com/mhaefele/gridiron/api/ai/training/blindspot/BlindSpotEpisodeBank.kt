package com.mhaefele.gridiron.api.ai.training.blindspot

import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * In-memory BlindSpot JSONL bank for [com.mhaefele.gridiron.model.TrainingScenarioEnum.BLINDSPOT_EXPOSURE].
 *
 * Load once from classpath `blindspots/exposure.jsonl`, partition into **HOME** and **AWAY**
 * queues (coachA == acting seat), shuffle each, then [next] round-robins that seat's queue —
 * covers every line for that seat before repeats; never skips past the other seat's dumps.
 */
@Component
class BlindSpotEpisodeBank(
    private val jsonMapper: JsonMapper,
    private val resourceLoader: ResourceLoader,
) {
    private val bySeat: Map<TeamSide, SeatQueue> by lazy { loadBySeat() }

    fun size(): Int = TeamSide.entries.sumOf { size(it) }

    fun size(side: TeamSide): Int = bySeat.getValue(side).records.size

    fun next(side: TeamSide): BlindSpotExportRecord {
        val queue = bySeat.getValue(side)
        require(queue.records.isNotEmpty()) {
            "BlindSpot bank has no $side lines — ship classpath:blindspots/exposure.jsonl with both seats"
        }
        val i = Math.floorMod(queue.cursor.getAndIncrement(), queue.records.size)
        return queue.records[i]
    }

    private fun loadBySeat(): Map<TeamSide, SeatQueue> {
        val resource = resourceLoader.getResource("classpath:blindspots/exposure.jsonl")
        require(resource.exists()) { "classpath:blindspots/exposure.jsonl missing" }
        val loaded = resource.inputStream.bufferedReader().readLines()
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { jsonMapper.readValue(it, BlindSpotExportRecord::class.java) }
            .toList()
        val home = ArrayList<BlindSpotExportRecord>()
        val away = ArrayList<BlindSpotExportRecord>()
        var orphans = 0
        for (record in loaded) {
            when (trainerSeatOrNull(record)) {
                TeamSide.HOME -> home.add(record)
                TeamSide.AWAY -> away.add(record)
                null -> orphans++
            }
        }
        require(orphans == 0) {
            "BlindSpot bank: $orphans line(s) have acting seat != coachA (unusable for either queue)"
        }
        require(home.isNotEmpty() && away.isNotEmpty()) {
            "BlindSpot bank needs both seats (home=${home.size}, away=${away.size})"
        }
        val rng = Random.Default
        return mapOf(
            TeamSide.HOME to SeatQueue(home.shuffled(rng)),
            TeamSide.AWAY to SeatQueue(away.shuffled(rng)),
        )
    }

    private data class SeatQueue(
        val records: List<BlindSpotExportRecord>,
        val cursor: AtomicInteger = AtomicInteger(0),
    )

    companion object {
        /** Dump is openable for [state.config.coachA] only when that seat is also acting. */
        fun trainerSeatOrNull(record: BlindSpotExportRecord): TeamSide? {
            val turn = record.state.currentTurnState
            val acting = turn.pendingDecision?.respondingCoach ?: turn.activeCoach
            val coachA = record.state.config.coachA
            return if (acting == coachA) coachA else null
        }
    }
}
