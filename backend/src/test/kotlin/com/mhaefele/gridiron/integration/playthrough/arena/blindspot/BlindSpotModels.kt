package com.mhaefele.gridiron.integration.playthrough.arena.blindspot

import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotTag
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.model.CardState
import com.mhaefele.gridiron.model.MatchProgress
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.catalog.ChallengeCardDefinition
import com.mhaefele.gridiron.model.catalog.ChallengeClaimCondition
import com.mhaefele.gridiron.model.catalog.TeamCatalogId
import com.mhaefele.gridiron.shared.TeamSide

/** One model-vs-advisor disagreement with shared-dice forks through own turn (+ optional opp turn). */
data class BlindSpotFinding(
    val gameIndex: Int,
    val liveTurnNumber: Int,
    /** ONNX seat at the split (same as [MatchState.actingSeat] when the disagreement was recorded). */
    val modelSeat: TeamSide,
    /**
     * 1-based count of model≠advisor disagreements so far in this live turn
     * (not budgeted-action index).
     */
    val disagreementOrdinalInTurn: Int,
    /** Active challenge tableau at the split (slot order; `—` = empty). */
    val activeChallenges: String,
    val modelAction: String,
    val advisorAction: String,
    val modelOwnTurnActions: List<String>,
    val advisorOwnTurnActions: List<String>,
    val modelPointsOwnTurn: Int,
    val advisorPointsOwnTurn: Int,
    val modelDiffOwnTurn: Int,
    val advisorDiffOwnTurn: Int,
    val modelDiffAfterOppTurn: Int,
    val advisorDiffAfterOppTurn: Int,
    /** Scoreboard events on the model fork through end of opponent turn (claims / TD / Clean Sweep). */
    val modelScoringThroughOpp: String,
    /** Scoreboard events on the advisor fork through end of opponent turn. */
    val advisorScoringThroughOpp: String,
    val diceSeed: Long,
) {
    val advisorBetterOwnTurn: Boolean
        get() = advisorPointsOwnTurn > modelPointsOwnTurn || advisorDiffOwnTurn > modelDiffOwnTurn

    val advisorBetterAfterOppTurn: Boolean
        get() = advisorDiffAfterOppTurn > modelDiffAfterOppTurn

    /** Worth logging as a blind-spot candidate. */
    val interesting: Boolean
        get() = advisorBetterOwnTurn || advisorBetterAfterOppTurn

    /** Coarse failure tags — see `ai/BLINDSPOTS.md`. */
    val tags: List<BlindSpotTag>
        get() = classifyBlindSpot(this)
}

data class BlindSpotGameReport(
    val gameIndex: Int,
    val homeTeamId: TeamCatalogId,
    val awayTeamId: TeamCatalogId,
    val modelSeat: TeamSide,
    val disagreements: Int,
    val interesting: List<BlindSpotFinding>,
    val homeScore: Int,
    val awayScore: Int,
    val actionsPlayed: Int,
    val exported: Int = 0,
)

data class BlindSpotSeriesReport(
    val games: Int,
    val disagreements: Int,
    val interesting: Int,
    val findings: List<BlindSpotFinding>,
    val gamesDetail: List<BlindSpotGameReport>,
    val exported: Int = 0,
)

internal fun pointsFor(progress: MatchProgress, side: TeamSide): Int =
    progress.scorePoints(side)

internal fun touchdownsFor(progress: MatchProgress, side: TeamSide): Int =
    progress.touchdowns(side)

internal fun differential(progress: MatchProgress, side: TeamSide): Int =
    progress.scorePoints(side) - progress.scorePoints(side.opposite())

/**
 * Absolute advisor own-turn points only when own-turn **scoring** moved the needle.
 * Null for after-opp/defense-only, replace/bonus, or no own-points gain (diff-only / 0-0).
 * Own-turn differential is not enough for after-opp defense — that needs an opp-turn grade window.
 */
internal fun ownTurnScorePassTarget(snapshot: MatchState, finding: BlindSpotFinding): Int? {
    if (BlindSpotTag.TABLEAU_REPLACE in finding.tags || BlindSpotTag.BONUS_CHOICE in finding.tags) return null
    if (BlindSpotTag.AFTER_OPP_ONLY in finding.tags && !finding.advisorBetterOwnTurn) return null
    val start = pointsFor(snapshot.progress, finding.modelSeat)
    if (finding.advisorPointsOwnTurn <= start) return null
    return finding.advisorPointsOwnTurn
}

/** Compact action label — prefer id token; claims/replaces use the printed title. */
internal fun LegalAction.brief(): String =
    when (this) {
        is LegalAction.ClaimChallenge   -> "Claim(\"$challengeTitle\",+$points)"
        is LegalAction.ReplaceChallenge -> "Replace(\"$challengeTitle\")"
        else                            -> id.value
    }

/** Slot-order active tableau labels at a fork split (`—` for empty slots). */
internal fun formatActiveChallenges(cards: CardState): String =
    cards.activeSlots.joinToString(", ") { slot ->
        if (slot == null) "—"
        else "\"${slot.challenge.displayName}\"(+${slot.points})"
    }

/** Cards that entered [team]'s hand between two snapshots (auto-claim or coach ClaimChallenge). */
internal fun newlyClaimedCards(before: CardState, after: CardState, team: TeamSide): List<ChallengeCardDefinition> {
    val remaining = before.handCards(team).toMutableList()
    val newly = ArrayList<ChallengeCardDefinition>()
    for (card in after.handCards(team)) {
        if (!remaining.remove(card)) newly.add(card)
    }
    return newly
}

/**
 * Focal-perspective labels for scoreboard changes on one apply.
 * Challenge titles come from hand diffs — single-eligible cards auto-claim inside the
 * completing action (no separate [LegalAction.ClaimChallenge]).
 */
internal fun scoringNotes(
    before: MatchState,
    after: MatchState,
    focal: TeamSide,
): List<String> {
    val deltaUs = pointsFor(after.progress, focal) - pointsFor(before.progress, focal)
    val deltaThem = pointsFor(after.progress, focal.opposite()) - pointsFor(before.progress, focal.opposite())
    if (deltaUs == 0 && deltaThem == 0) return emptyList()

    val notes = ArrayList<String>(4)
    fun note(who: String, label: String, pts: Int) {
        if (pts == 0) return
        val signed = if (pts > 0) "+$pts" else "$pts"
        notes.add("$signed$who $label")
    }

    var remUs = deltaUs
    var remThem = deltaThem

    for (card in newlyClaimedCards(before.cards, after.cards, focal)) {
        note("us", "\"${card.challenge.displayName}\"", card.points)
        remUs -= card.points
    }
    for (card in newlyClaimedCards(before.cards, after.cards, focal.opposite())) {
        note("them", "\"${card.challenge.displayName}\"", card.points)
        remThem -= card.points
    }

    val tdUs = touchdownsFor(after.progress, focal) - touchdownsFor(before.progress, focal)
    val tdThem = touchdownsFor(after.progress, focal.opposite()) - touchdownsFor(before.progress, focal.opposite())
    if (tdUs > 0) {
        note("us", "Touchdown", 4 * tdUs)
        remUs -= 4 * tdUs
    }
    if (tdThem > 0) {
        note("them", "Touchdown", 4 * tdThem)
        remThem -= 4 * tdThem
    }

    when {
        remUs == 2 -> note("us", "Clean Sweep", 2)
        remUs != 0 -> note("us", "points", remUs)
    }
    when {
        remThem == 2 -> note("them", "Clean Sweep", 2)
        remThem != 0 -> note("them", "points", remThem)
    }
    return notes
}

/**
 * Loose-ball pickups on one apply (not throw/hand-off catches — those already had a carrier).
 * Shows on step paren notes; filtered out of [TurnForkPlayer.PathResult.scoringSummaryThroughOpp].
 */
internal fun possessionNotes(before: MatchState, after: MatchState, focal: TeamSide): List<String> {
    val notes = ArrayList<String>(2)
    for (player in after.board.players.values) {
        val ballId = player.heldBallId ?: continue
        if (before.board.players[player.id]?.heldBallId == ballId) continue
        if (before.board.players.values.any { it.heldBallId == ballId }) continue
        val label = if (player.team == focal) "pickup" else "them pickup"
        notes.add("$label ${player.id.value}")
    }
    return notes
}

/** Scoreboard-shaped notes (`+4us Touchdown`, …) — excludes beat notes like `pickup h4`. */
internal fun String.isScoringNote(): Boolean =
    startsWith("+") || startsWith("-") || firstOrNull()?.isDigit() == true

/** Parse `+Nus …` fragments from a scoring summary. */
internal fun usScoring(summary: String): List<String> =
    if (summary == "(none)") emptyList()
    else summary.split(", ").map { it.trim() }.filter { it.contains("us ") }

/** Parse `+Nthem …` fragments from a scoring summary. */
internal fun themScoring(summary: String): List<String> =
    if (summary == "(none)") emptyList()
    else summary.split(", ").map { it.trim() }.filter { it.contains("them ") }

/**
 * Tag interesting findings for `ai/BLINDSPOTS.md` taxonomy.
 * Heuristic from scoring summaries + opening action kinds — not a full causal diagnosis.
 *
 * Family tags (always when a leaf matches):
 * - [BlindSpotTag.OFFENSE_MISS] — we scored less (TD / claim / Clean Sweep) than the advisor fork
 * - [BlindSpotTag.DEFENSE_LEAK] — they scored more (TD / claim) on our fork than on the advisor fork
 * Structural tags ([BlindSpotTag.TABLEAU_REPLACE], [BlindSpotTag.BONUS_CHOICE]) are orthogonal.
 */
internal fun classifyBlindSpot(f: BlindSpotFinding): List<BlindSpotTag> {
    val tags = LinkedHashSet<BlindSpotTag>()
    val modelUs = usScoring(f.modelScoringThroughOpp)
    val advisorUs = usScoring(f.advisorScoringThroughOpp)
    val modelThem = themScoring(f.modelScoringThroughOpp)
    val advisorThem = themScoring(f.advisorScoringThroughOpp)

    val modelTdUs = modelUs.count { "Touchdown" in it }
    val advisorTdUs = advisorUs.count { "Touchdown" in it }
    if (advisorTdUs > modelTdUs) tags.add(BlindSpotTag.MISSED_TD)

    val modelTdThem = modelThem.count { "Touchdown" in it }
    val advisorTdThem = advisorThem.count { "Touchdown" in it }
    if (modelTdThem > advisorTdThem) tags.add(BlindSpotTag.LEFT_TD_OPEN)

    val modelClaims = claimConditionBag(modelUs)
    val advisorClaims = claimConditionBag(advisorUs)
    if (advisorClaims.any { (claim, count) -> count > (modelClaims[claim] ?: 0) }) tags.add(BlindSpotTag.MISSED_CLAIM)

    val modelThemClaims = claimConditionBag(modelThem)
    val advisorThemClaims = claimConditionBag(advisorThem)
    if (modelThemClaims.any { (claim, count) -> count > (advisorThemClaims[claim] ?: 0) }) {
        tags.add(BlindSpotTag.LEFT_CLAIM_OPEN)
    }

    if (advisorUs.any { "Clean Sweep" in it } && modelUs.none { "Clean Sweep" in it }) {
        tags.add(BlindSpotTag.MISSED_CLEAN_SWEEP)
    }

    if (f.modelAction.startsWith("Replace") || f.advisorAction.startsWith("Replace")) {
        tags.add(BlindSpotTag.TABLEAU_REPLACE)
    }

    fun looksBonus(s: String): Boolean =
        s.startsWith("Play") || s.startsWith("PLAY") || s.startsWith("Decline") ||
            s.startsWith("Adjust") || s.startsWith("ADJUST")

    if (looksBonus(f.modelAction) || looksBonus(f.advisorAction)) tags.add(BlindSpotTag.BONUS_CHOICE)

    val offense = setOf(BlindSpotTag.MISSED_TD, BlindSpotTag.MISSED_CLAIM, BlindSpotTag.MISSED_CLEAN_SWEEP)
    val defense = setOf(BlindSpotTag.LEFT_TD_OPEN, BlindSpotTag.LEFT_CLAIM_OPEN)
    if (tags.any { it in offense }) tags.add(BlindSpotTag.OFFENSE_MISS)
    if (tags.any { it in defense }) tags.add(BlindSpotTag.DEFENSE_LEAK)

    if (tags.none { it in offense || it in defense || it == BlindSpotTag.TABLEAU_REPLACE || it == BlindSpotTag.BONUS_CHOICE }) {
        if (f.advisorBetterOwnTurn) tags.add(BlindSpotTag.TURN_SHAPE)
        if (f.advisorBetterAfterOppTurn && !f.advisorBetterOwnTurn) tags.add(BlindSpotTag.AFTER_OPP_ONLY)
    }

    return tags.toList()
}

private val CHALLENGE_TITLE_IN_NOTE = Regex("\"([^\"]+)\"")
private val CLAIM_BY_DISPLAY = ChallengeClaimCondition.entries.associateBy { it.displayName }

/** Challenge conditions from scoring / active-tableau strings (`"All Hands!"`). */
internal fun challengeConditionsIn(text: String): List<ChallengeClaimCondition> =
    CHALLENGE_TITLE_IN_NOTE.findAll(text).mapNotNull { CLAIM_BY_DISPLAY[it.groupValues[1]] }.toList()

private fun claimConditionBag(notes: List<String>): Map<ChallengeClaimCondition, Int> =
    notes.filter { "\"" in it }.flatMap { challengeConditionsIn(it) }.groupingBy { it }.eachCount()

/**
 * Claims advisor banked (us) that the model fork did not — multiset excess.
 * Empty when [BlindSpotFinding.tags] lack [BlindSpotTag.MISSED_CLAIM].
 */
internal fun missedClaims(f: BlindSpotFinding): List<ChallengeClaimCondition> {
    if (BlindSpotTag.MISSED_CLAIM !in f.tags) return emptyList()
    val model = claimConditionBag(usScoring(f.modelScoringThroughOpp))
    val advisor = claimConditionBag(usScoring(f.advisorScoringThroughOpp))
    return conditionBagExcess(advisor, model)
}

/**
 * Claims they banked more on the model fork than the advisor fork — multiset excess.
 * Empty when [BlindSpotFinding.tags] lack [BlindSpotTag.LEFT_CLAIM_OPEN].
 */
internal fun leftOpenClaims(f: BlindSpotFinding): List<ChallengeClaimCondition> {
    if (BlindSpotTag.LEFT_CLAIM_OPEN !in f.tags) return emptyList()
    val model = claimConditionBag(themScoring(f.modelScoringThroughOpp))
    val advisor = claimConditionBag(themScoring(f.advisorScoringThroughOpp))
    return conditionBagExcess(model, advisor)
}

/** Active-tableau claims at claim-related interesting findings. */
internal fun activeClaimRelatedConditions(f: BlindSpotFinding): List<ChallengeClaimCondition> {
    if (BlindSpotTag.MISSED_CLAIM !in f.tags && BlindSpotTag.LEFT_CLAIM_OPEN !in f.tags) return emptyList()
    return challengeConditionsIn(f.activeChallenges)
}

/** Count → sorted desc (displayName, count) for BlindSpotArena stdout / `ai/BLINDSPOTS.md`. */
internal fun aggregateClaimDisplayCounts(claims: List<ChallengeClaimCondition>): List<Pair<String, Int>> =
    claims.groupingBy { it.displayName }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }

private fun conditionBagExcess(
    more: Map<ChallengeClaimCondition, Int>,
    fewer: Map<ChallengeClaimCondition, Int>,
): List<ChallengeClaimCondition> {
    val out = ArrayList<ChallengeClaimCondition>()
    for ((claim, moreCount) in more) {
        val excess = moreCount - (fewer[claim] ?: 0)
        repeat(excess.coerceAtLeast(0)) { out.add(claim) }
    }
    return out
}
