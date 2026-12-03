package com.mhaefele.gridiron.api.ai.training.blindspot

import com.mhaefele.gridiron.shared.TeamSide
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/**
 * In-memory BlindSpot JSONL bank for hydrate drills.
 *
 * Load once from classpath `blindspots/exposure.jsonl`, partition into
 * **HOME/AWAY × score/exposure** queues (coachA == acting; score = has
 * `advisorPointsOwnTurn`), shuffle each, then [next] round-robins that queue —
 * covers every line for that seat+grade before repeats; never skips past the
 * other seat's dumps or the other grade's lines.
 */
@Component
internal class BlindSpotEpisodeBank(
    private val jsonMapper: JsonMapper,
    private val resourceLoader: ResourceLoader,
) {
    private val bySeatAndGrade: Map<QueueKey, SeatQueue> by lazy { loadQueues() }

    fun size(): Int = bySeatAndGrade.values.sumOf { it.records.size }

    fun size(side: TeamSide, requiresScoreTarget: Boolean): Int =
        bySeatAndGrade.getValue(QueueKey(side, requiresScoreTarget)).records.size

    fun next(side: TeamSide, requiresScoreTarget: Boolean): BlindSpotExportRecord {
        val key = QueueKey(side, requiresScoreTarget)
        val queue = bySeatAndGrade.getValue(key)
        val gradeLabel = if (requiresScoreTarget) "score" else "exposure"
        require(queue.records.isNotEmpty()) {
            "BlindSpot bank has no $side $gradeLabel lines — ship classpath:blindspots/exposure.jsonl with both seats and both grades"
        }
        val i = Math.floorMod(queue.cursor.getAndIncrement(), queue.records.size)
        return queue.records[i]
    }

    private fun loadQueues(): Map<QueueKey, SeatQueue> {
        val resource = resourceLoader.getResource("classpath:blindspots/exposure.jsonl")
        require(resource.exists()) { "classpath:blindspots/exposure.jsonl missing" }
        val loaded = resource.inputStream.bufferedReader().readLines()
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { jsonMapper.readValue(it, BlindSpotExportRecord::class.java) }
            .toList()
        val buckets = TeamSide.entries.flatMap { side ->
            listOf(true, false).map { requiresScore -> QueueKey(side, requiresScore) to ArrayList<BlindSpotExportRecord>() }
        }.toMap()
        var orphans = 0
        for (record in loaded) {
            val seat = trainerSeatOrNull(record)
            if (seat == null) {
                orphans++
                continue
            }
            val requiresScore = record.meta.advisorPointsOwnTurn != null
            buckets.getValue(QueueKey(seat, requiresScore)).add(record)
        }
        require(orphans == 0) {
            "BlindSpot bank: $orphans line(s) have acting seat != coachA (unusable for either queue)"
        }
        for ((key, records) in buckets) {
            val gradeLabel = if (key.requiresScoreTarget) "score" else "exposure"
            require(records.isNotEmpty()) {
                "BlindSpot bank needs ${key.side} $gradeLabel lines (got 0)"
            }
        }
        val rng = Random.Default
        return buckets.mapValues { (_, records) -> SeatQueue(records.shuffled(rng)) }
    }

    private data class QueueKey(val side: TeamSide, val requiresScoreTarget: Boolean)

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
