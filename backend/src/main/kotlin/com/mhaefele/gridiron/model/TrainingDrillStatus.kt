package com.mhaefele.gridiron.model

/**
 * Curriculum drill grade for a training scenario episode.
 *
 * **Live (in progress)** — play may continue until the coach window / match end:
 * - [ON_PATH] — path drill; only ever took `passingLegal`; menu still has ≥1
 * - [PATH_DRIED] — path drill; only ever took `passingLegal`; menu has 0 (scenario smell /
 *   dice line). May still finalize [PASS] (allowed non-path win) or [DISTRACTED] — **not** [FAIL]
 * - [OFF_PATH] — path drill; submitted a non-`passingLegal` before a final
 * - [EXPOSURE] — no lesson path ([AbstractTrainingScenario.hasPassingLessonPath] false)
 *
 * **Final** — sticky for the rest of the episode (grade clock; independent of train cutoff):
 * - [PASS] → harness US (immediate)
 * - [DISTRACTED] → harness DISTRACTED (immediate)
 * - [FAIL] → harness THEM (set when play ends while [OFF_PATH] / [ON_PATH] / [EXPOSURE] incomplete;
 *   [PATH_DRIED] at play end becomes [DISTRACTED], not [FAIL])
 */
enum class TrainingDrillStatus {
    ON_PATH,
    PATH_DRIED,
    OFF_PATH,
    EXPOSURE,

    PASS,
    DISTRACTED,
    FAIL,
    ;

    val isInProgress: Boolean
        get() = when (this) {
            ON_PATH, PATH_DRIED, OFF_PATH, EXPOSURE -> true
            PASS, DISTRACTED, FAIL                  -> false
        }

    val isFinal: Boolean get() = !isInProgress
}
