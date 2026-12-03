package com.mhaefele.gridiron.model

/**
 * Win / loss / draw for a sticky [TrainingDrillStatus] final — harness
 * [com.mhaefele.gridiron.api.ai.dto.AiTrainingOutcome] is the relative label (US/THEM/DRAW).
 */
enum class TrainingDrillResult {
    WIN,
    LOSS,
    DRAW,
}

/**
 * Curriculum drill grade — single sticky source of truth for “can this lesson still PASS?”
 *
 * **Live (lesson still open)** — trainer’s opening coach turn, match not over; PASS may still stick:
 * - [ON_PATH] — only ever took `passingLegal`; path still reachable
 * - [PATH_DRIED] — legacy live path-empty (any finalize → [PATH_EMPTY])
 * - [OFF_PATH] — took a non-`passingLegal` before a final
 * - [EXPOSURE] — no lesson path
 *
 * **Final (sticky; further plays must not re-open the lesson grade)** — each has a [result]:
 * - [PASS] → [TrainingDrillResult.WIN] (harness US immediately)
 * - [CLOSED] → [TrainingDrillResult.LOSS] (harness THEM at play cutoff / match end)
 * - Draw finals (harness DRAW immediately, except [UNGRADED] stays labeled UNGRADED on the wire
 *   for `/U` metrics — still [TrainingDrillResult.DRAW]):
 *   - [LEFT_PATH] — left the lesson path (`isLessonPathDistracted`)
 *   - [PATH_EMPTY] — no `passingLegal` left on path / path-dried at close
 *   - [BUDGET_DOOMED] — PASS unreachable on remaining coach slots
 *   - [WRONG_LESSON] — opening-turn score hit without the lesson claim
 *   - [BAD_TD] — touchdown that was not a Run under [TouchdownPassPolicy.RUN_ONLY]
 *   - [UNGRADED] — BlindSpot exposure close (no score oracle)
 *
 * Play cutoff ([com.mhaefele.gridiron.api.ai.training.TrainingDrillGrader.trainingEpisodeEnded]) is
 * separate from this grade. Once [isFinal], soft-mask / path grading read [isInProgress] == false.
 */
enum class TrainingDrillStatus {
    ON_PATH,
    PATH_DRIED,
    OFF_PATH,
    EXPOSURE,

    PASS,
    CLOSED,
    LEFT_PATH,
    PATH_EMPTY,
    BUDGET_DOOMED,
    WRONG_LESSON,
    BAD_TD,
    UNGRADED,
    ;

    val isInProgress: Boolean
        get() = when (this) {
            ON_PATH, PATH_DRIED, OFF_PATH, EXPOSURE                                            -> true
            PASS, CLOSED, LEFT_PATH, PATH_EMPTY, BUDGET_DOOMED, WRONG_LESSON, BAD_TD, UNGRADED -> false
        }

    val isFinal: Boolean get() = !isInProgress

    /** Win/loss/draw for finals; null while live. */
    val result: TrainingDrillResult?
        get() = when (this) {
            PASS   -> TrainingDrillResult.WIN
            CLOSED -> TrainingDrillResult.LOSS
            LEFT_PATH, PATH_EMPTY, BUDGET_DOOMED, WRONG_LESSON, BAD_TD,
            UNGRADED,
                                                                         -> TrainingDrillResult.DRAW
            ON_PATH, PATH_DRIED, OFF_PATH, EXPOSURE                      -> null
        }

    /** Finals that publish a harness outcome as soon as they stick (not [CLOSED] mid-window). */
    val publishesOutcomeImmediately: Boolean
        get() = when (this) {
            PASS, LEFT_PATH, PATH_EMPTY, BUDGET_DOOMED, WRONG_LESSON, BAD_TD, UNGRADED -> true
            CLOSED, ON_PATH, PATH_DRIED, OFF_PATH, EXPOSURE                            -> false
        }
}
