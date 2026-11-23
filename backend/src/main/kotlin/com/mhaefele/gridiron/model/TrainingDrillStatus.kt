package com.mhaefele.gridiron.model

/**
 * Curriculum drill grade — single sticky source of truth for “can this lesson still PASS?”
 *
 * **Live (lesson still open)** — trainer’s opening coach turn, match not over; PASS may still stick:
 * - [ON_PATH] — only ever took `passingLegal`; path still reachable
 * - [PATH_DRIED] — legacy live path-empty (any finalize → [DISTRACTED])
 * - [OFF_PATH] — took a non-`passingLegal` before a final
 * - [EXPOSURE] — no lesson path
 *
 * **Final (sticky; further plays must not re-open the lesson grade):**
 * - [PASS] → harness US immediately
 * - [DISTRACTED] → harness DISTRACTED immediately (draw)
 * - [CLOSED] — opening turn over / match ended without PASS or DISTRACTED; **cannot PASS**.
 *   Experience turns may continue until the coach-turn play window ends. Harness THEM only when
 *   that play cutoff (or match end) hits — not mid-window.
 *
 * Play cutoff ([com.mhaefele.gridiron.api.ai.training.TrainingEpisodeEnd.trainingEpisodeEnded]) is
 * separate from this grade. Once [isFinal], soft-mask / path grading read [isInProgress] == false.
 */
enum class TrainingDrillStatus {
    ON_PATH,
    PATH_DRIED,
    OFF_PATH,
    EXPOSURE,

    PASS,
    DISTRACTED,
    CLOSED,
    ;

    val isInProgress: Boolean
        get() = when (this) {
            ON_PATH, PATH_DRIED, OFF_PATH, EXPOSURE -> true
            PASS, DISTRACTED, CLOSED                -> false
        }

    val isFinal: Boolean get() = !isInProgress
}
