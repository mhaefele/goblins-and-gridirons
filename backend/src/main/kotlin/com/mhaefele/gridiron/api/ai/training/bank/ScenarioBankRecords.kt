package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.TrainingScenarioEnum
import com.mhaefele.gridiron.shared.LegalActionId
import java.nio.file.Path

/**
 * One JSONL line: opened curriculum [MatchState] + `passingLegal` corrections under a seeded dice tape.
 *
 * Load: deserialize [state], then
 * `state.copy(dice = MatchDiceScript.fromSeed(diceSeed.value))`.
 * Effective passing: `(heuristicPassing − removePassing) ∪ addPassing`.
 */
internal data class ScenarioBankOpeningRecord(
    /**
     * Opened curriculum [MatchState] — board, config (incl. teams), turn, cards, trainingEpisode.
     * Dice queues are rebuilt from [diceSeed] (not persisted on the line).
     */
    val state: MatchState,
    /** Seed for [com.mhaefele.gridiron.model.MatchDiceScript.fromSeed] — same queues for expand search and later play. */
    val diceSeed: ScenarioBankDiceSeed,
    /** How expand decided which legals still reach PASS. */
    val expandKind: ScenarioBankExpandKind = ScenarioBankExpandKind.SEEDED_DICE_REACHABILITY,
    /** Path depths where live `passingLegal` and expand disagree (empty depths omitted). */
    val deltas: List<ScenarioBankDepthDeltas>,
    /** Expand / disagreement counters for this opening. */
    val stats: ScenarioBankOpeningStats,
)

/** Seeded tape identity for one bank line (rebuild with [com.mhaefele.gridiron.model.MatchDiceScript.fromSeed]). */
@JvmInline
internal value class ScenarioBankDiceSeed(val value: Long)

/** All fingerprinted deltas at one path depth (0 = learner opening). */
internal data class ScenarioBankDepthDeltas(
    /** On-path submits from the learner opening to this [MatchState]. */
    val moveIndex: Int,
    /** Only non-empty deltas at this depth. */
    val nodes: List<ScenarioBankFingerprintedDelta>,
)

/** One fingerprint’s disagreement with the live heuristic (`passingLegal`). */
internal data class ScenarioBankFingerprintedDelta(
    /** [ScenarioBankFingerprint] (lesson fields — not match id / lastEventId). */
    val fingerprint: ScenarioBankFingerprint,
    /** Expand reaches PASS, heuristic did not — add to `passingLegal`. */
    val addPassing: List<LegalActionId> = emptyList(),
    /** Heuristic yes, expand cannot reach PASS — remove from `passingLegal`. */
    val removePassing: List<LegalActionId> = emptyList(),
)

/**
 * Counts for live `passingLegal` vs expand “child reaches PASS” over classified legals.
 * (`reachesPassOnly` ≡ [ScenarioBankFingerprintedDelta.addPassing] size at one node.)
 */
internal data class ScenarioBankDisagreeBucket(
    /** Legals examined. */
    val legals: Int = 0,
    /** Live `passingLegal` marked yes. */
    val heuristicYes: Int = 0,
    /** Expand: playing this legal can still reach PASS. */
    val reachesPassYes: Int = 0,
    /** Heuristic and expand agreed. */
    val agree: Int = 0,
    /** Heuristic yes, expand no. */
    val heuristicOnly: Int = 0,
    /** Heuristic no, expand yes (= addPassing). */
    val reachesPassOnly: Int = 0,
) {
    fun plus(other: ScenarioBankDisagreeBucket) = ScenarioBankDisagreeBucket(
        legals = legals + other.legals,
        heuristicYes = heuristicYes + other.heuristicYes,
        reachesPassYes = reachesPassYes + other.reachesPassYes,
        agree = agree + other.agree,
        heuristicOnly = heuristicOnly + other.heuristicOnly,
        reachesPassOnly = reachesPassOnly + other.reachesPassOnly,
    )
}

/** Per-opening expand summary. */
internal data class ScenarioBankOpeningStats(
    /** Distinct (moveIndex, fingerprint) classifications stamped. */
    val classificationCount: Int,
    /** Largest “reaches PASS” legal count seen on one Active menu. */
    val maxReachesPassFanout: Int,
    /** [com.mhaefele.gridiron.game.turn.MatchActionRunner.play] calls during expand. */
    val expansions: Int,
    /** Aggregated heuristic↔expand counts over Active (winning) classifications only. */
    val disagree: ScenarioBankDisagreeBucket = ScenarioBankDisagreeBucket(),
    /**
     * Same counts when
     * [com.mhaefele.gridiron.api.ai.training.AbstractTrainingScenario.budgetedActionsStillNeededForPass] == 1.
     */
    val disagreeLastStep: ScenarioBankDisagreeBucket = ScenarioBankDisagreeBucket(),
    /** Per moveIndex disagreement. */
    val disagreeByMoveIndex: Map<Int, ScenarioBankDisagreeBucket> = emptyMap(),
)

/** CLI / exporter request. */
internal data class ScenarioBankRequest(
    /** Openings to append per (scenario, difficulty). `0` = forever (round-robin until Ctrl-C). */
    val openingsPerSlot: Int,
    /** Directory for `{SCENARIO}_d{N}.jsonl` (JSON Lines — one object per line). */
    val outDir: Path,
    /** Drills to bank. */
    val scenarios: List<TrainingScenarioEnum>,
    /** Difficulty range inclusive (within 0..5). */
    val difficulties: IntRange,
)
