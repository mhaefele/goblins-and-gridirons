package com.mhaefele.gridiron.api.ai.training.blindspot

/**
 * Closed failure tags for BlindSpotArena / [BlindSpotExportRecord] (see `ai/BLINDSPOTS.md`).
 * [wire] is the log / markdown token.
 */
enum class BlindSpotTag(val wire: String) {
    MISSED_TD("missed-td"),
    MISSED_CLAIM("missed-claim"),
    MISSED_CLEAN_SWEEP("missed-clean-sweep"),
    LEFT_TD_OPEN("left-td-open"),
    LEFT_CLAIM_OPEN("left-claim-open"),
    TABLEAU_REPLACE("tableau-replace"),
    BONUS_CHOICE("bonus-choice"),
    OFFENSE_MISS("offense-miss"),
    DEFENSE_LEAK("defense-leak"),
    TURN_SHAPE("turn-shape"),
    AFTER_OPP_ONLY("after-opp-only"),
    ;

    companion object {
        private val BY_WIRE = entries.associateBy { it.wire }

        fun fromWire(wire: String): BlindSpotTag =
            BY_WIRE[wire] ?: error("unknown BlindSpotTag wire: $wire")
    }
}
