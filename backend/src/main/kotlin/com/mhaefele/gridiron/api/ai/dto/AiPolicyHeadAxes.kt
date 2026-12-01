package com.mhaefele.gridiron.api.ai.dto

import com.mhaefele.gridiron.model.catalog.BonusPlay

/**
 * Menu-family complete-move catalog bands — server-owned Discrete layout.
 *
 * Gym is one `Discrete(GYM_CATALOG_N)` with **non-overlapping bands** so index `k`
 * has a stable meaning. H1 + H1e takes share geometry; H2 Claim and H3 Replace each
 * have their own challenge-type band; one shared escape slot (H1e today).
 * Python keeps only the width (`GYM_CATALOG_N`); rows carry [AiLegalChoiceDto.catalogIndex].
 *
 * One Discrete + mask (multi-head per-family spaces deferred).
 * Narrative: `ai/PPO_STRATEGY.md`; open work: `ai/action-heads/BACKLOG.md`.
 */
object AiPolicyHeadAxes {
    const val ACTOR = 10
    const val DEST = AiObsLayout.PITCH_SQUARE_COUNT // 165
    const val CHALLENGE_TYPE = 15 // ChallengeClaimCondition.entries
    /**
     * Keep|reroll (H4) uses 0/1; when co-listed with Do-Over, 0=keep 1=reroll 2=do-over.
     * # DEVIATION from ideal H4 width 2 — PLAN #6 accepted for now.
     */
    const val BINARY = 3
    const val H5_BINARY = 2
    const val FACE_ORDER = 6 // 3!
    const val PLAY_BONUS_OR_DECLINE = 13 // 12 leftover + decline

    const val H1_CATALOG = ACTOR * DEST // 1650 — shared with H1e takes
    const val H1E_ESCAPE_N = 1 // shared escape slot
    const val H2_CATALOG = CHALLENGE_TYPE // Claim
    const val H3_CATALOG = CHALLENGE_TYPE // Replace (own band)
    const val H4_CATALOG = BINARY
    const val H5_CATALOG = H5_BINARY
    const val H6_CATALOG = FACE_ORDER
    const val H7_CATALOG = PLAY_BONUS_OR_DECLINE
    /** Dest-linear 165 — Ball Guard by coordinate (not direction). */
    const val H8_CATALOG = DEST

    // Band bases (non-overlapping).
    const val BAND_H1_H1E_GEOMETRY = 0
    const val BAND_ESCAPE = BAND_H1_H1E_GEOMETRY + H1_CATALOG // 1650
    const val BAND_H2 = BAND_ESCAPE + H1E_ESCAPE_N // 1651
    const val BAND_H3 = BAND_H2 + H2_CATALOG // 1666
    const val BAND_H4 = BAND_H3 + H3_CATALOG // 1681
    const val BAND_H5 = BAND_H4 + H4_CATALOG // 1684
    const val BAND_H6 = BAND_H5 + H5_CATALOG // 1686
    const val BAND_H7 = BAND_H6 + H6_CATALOG // 1692
    const val BAND_H8 = BAND_H7 + H7_CATALOG // 1705
    const val GYM_CATALOG_N = BAND_H8 + H8_CATALOG // 1870

    /**
     * Pad width for ONNX / gym gather sidecars (`legal_catalog_index` etc.) — covers expert max menu ~835.
     * Must match Python `LEGAL_GATHER_PAD`.
     */
    const val LEGAL_GATHER_PAD = 1024

    const val H1E_ESCAPE_INDEX = BAND_ESCAPE
    const val H7_DECLINE_INDEX = 12

    /**
     * H7 leftover Play* catalog order (not full [BonusPlay]). Index 12 = decline.
     * Keep server-owned — do not grow a second Python list.
     */
    val H7_LEFTOVER_PLAYS: List<BonusPlay> = listOf(
        BonusPlay.`Gang Up`,
        BonusPlay.`Hold the Line`,
        BonusPlay.`Extra Effort`,
        BonusPlay.Sprint,
        BonusPlay.`Stick Close`,
        BonusPlay.Brace,
        BonusPlay.Underdog,
        BonusPlay.`Spiked Gauntlets`,
        BonusPlay.`Back on Your Feet`,
        BonusPlay.`Fresh Legs`,
        BonusPlay.`Dead Eye`,
        BonusPlay.`Hail Mary Pass`,
    )

    init {
        check(H7_LEFTOVER_PLAYS.size == 12) { "H7 leftover plays=${H7_LEFTOVER_PLAYS.size} != 12" }
        check(H7_DECLINE_INDEX == H7_LEFTOVER_PLAYS.size)
        check(H1_CATALOG == 1650)
        check(GYM_CATALOG_N == 1870) { "GYM_CATALOG_N=$GYM_CATALOG_N != 1870" }
        check(LEGAL_GATHER_PAD == 1024) { "LEGAL_GATHER_PAD=$LEGAL_GATHER_PAD != 1024" }
        check(H1E_ESCAPE_INDEX == BAND_ESCAPE)
        check(com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition.entries.size == CHALLENGE_TYPE) { "ChallengeClaimCondition.entries != CHALLENGE_TYPE=$CHALLENGE_TYPE" }
    }

    fun destLinearIndex(dest: AiPitchSquare): Int = dest.y * AiObsLayout.PLAY_WIDTH + dest.x

    fun actorAxisIndex(actorIndex: Int): Int {
        require(actorIndex in 1..ACTOR) { "actorIndex=$actorIndex out of 1..$ACTOR" }
        return actorIndex - 1
    }

    fun h1CatalogIndex(actorAxis: Int, destLinear: Int): Int {
        require(actorAxis in 0 until ACTOR) { "actorAxis=$actorAxis" }
        require(destLinear in 0 until DEST) { "destLinear=$destLinear" }
        return BAND_H1_H1E_GEOMETRY + actorAxis * DEST + destLinear
    }

    fun h1eTakeCatalogIndex(actorAxis: Int, destLinear: Int): Int = h1CatalogIndex(actorAxis, destLinear)

    fun claimCatalogIndex(typeOrdinal: Int): Int {
        require(typeOrdinal in 0 until H2_CATALOG) { "challengeType=$typeOrdinal" }
        return BAND_H2 + typeOrdinal
    }

    fun replaceCatalogIndex(typeOrdinal: Int): Int {
        require(typeOrdinal in 0 until H3_CATALOG) { "challengeType=$typeOrdinal" }
        return BAND_H3 + typeOrdinal
    }

    fun h4CatalogIndex(binaryChoice: Int): Int {
        require(binaryChoice in 0 until H4_CATALOG) { "H4 binaryChoice=$binaryChoice" }
        return BAND_H4 + binaryChoice
    }

    fun h5CatalogIndex(binaryChoice: Int): Int {
        require(binaryChoice in 0 until H5_CATALOG) { "H5 binaryChoice=$binaryChoice" }
        return BAND_H5 + binaryChoice
    }

    fun h6CatalogIndex(faceOrderIndex: Int): Int {
        require(faceOrderIndex in 0 until H6_CATALOG) { "H6 faceOrderIndex=$faceOrderIndex" }
        return BAND_H6 + faceOrderIndex
    }

    fun h7CatalogIndex(playBonusIndex: Int): Int {
        require(playBonusIndex in 0 until H7_CATALOG) { "H7 playBonusIndex=$playBonusIndex" }
        return BAND_H7 + playBonusIndex
    }

    fun h8CatalogIndex(dest: AiPitchSquare): Int {
        val lin = destLinearIndex(dest)
        require(lin in 0 until H8_CATALOG) { "H8 destLinear=$lin" }
        return BAND_H8 + lin
    }
}
