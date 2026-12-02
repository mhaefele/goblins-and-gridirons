package com.mhaefele.gridiron.integration.playthrough.arena.blindspot

import com.mhaefele.gridiron.api.MatchGame
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotExportMeta
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotExportRecord
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotExportWriter
import com.mhaefele.gridiron.model.persistence.PersistentMatchStates
import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotTag
import com.mhaefele.gridiron.api.dto.response.LegalAction
import com.mhaefele.gridiron.game.action.dto.DomainEvent
import com.mhaefele.gridiron.game.legalmoves.LegalMovesGenerator
import com.mhaefele.gridiron.game.opponent.OpponentStrategy
import com.mhaefele.gridiron.game.opponent.lookahead.LookaheadOpponentStrategy
import com.mhaefele.gridiron.game.opponent.onnx.OnnxOpponentFactory
import com.mhaefele.gridiron.game.opponent.scripted.ScriptedOpponentStrategy
import com.mhaefele.gridiron.integration.playthrough.FixedBudgetLookahead
import com.mhaefele.gridiron.model.MatchState
import com.mhaefele.gridiron.model.catalog.TeamCard
import com.mhaefele.gridiron.model.catalog.TeamCatalog
import com.mhaefele.gridiron.shared.CoachControl
import com.mhaefele.gridiron.shared.OnnxOpponentProfile
import com.mhaefele.gridiron.shared.TeamSide
import com.mhaefele.gridiron.spring.InMemoryMatchRepository
import org.springframework.stereotype.Component
import java.nio.file.Files
import java.nio.file.Path
import java.util.Random

/**
 * Diagnostic arena: ONNX model plays one seat; an advisor policy advises + plays the other.
 * Default advisor/opponent is fat lookahead; [Config.useHeuristicAdvisorOpponent] swaps both
 * to [ScriptedOpponentStrategy]. On each model/advisor action disagreement, shared-dice forks
 * finish the turn (and the opponent's following turn) and record cases where the advisor path
 * scores better.
 *
 * Optional [Config.export] appends [BlindSpotExportRecord] JSONL for exposure training dumps.
 *
 * Test/harness only — lives under playthrough (surefire-excluded) and does not change product
 * paths beyond [LookaheadSearch.apply].
 */
@Component
class BlindSpotArena(
    private val matchGame: MatchGame,
    private val repository: InMemoryMatchRepository,
    private val legalMovesGenerator: LegalMovesGenerator,
    private val forkPlayer: TurnForkPlayer,
    private val lookahead: LookaheadOpponentStrategy,
    private val scriptedOpponentStrategy: ScriptedOpponentStrategy,
    private val onnxFactory: OnnxOpponentFactory,
    private val exportWriter: BlindSpotExportWriter,
) {
    data class Config(
        val games: Int = 4,
        val seed: Long = 42L,
        val onnxProfile: OnnxOpponentProfile = OnnxOpponentProfile.GENERAL,
        /** Advisor / fork lookahead think budget (default 1s — above live AI-vs-AI 100ms). Ignored when [useHeuristicAdvisorOpponent]. */
        val advisorThinkNanos: Long = ADVISOR_THINK_NANOS,
        /** Live opponent seat think budget. Ignored when [useHeuristicAdvisorOpponent]. */
        val opponentThinkNanos: Long = LookaheadOpponentStrategy.HUMAN_THINK_NANOS,
        val maxActions: Int = 400,
        val modelSeat: TeamSide = TeamSide.HOME,
        /** When true, advisor and live opponent are both [ScriptedOpponentStrategy] (no fat LA). */
        val useHeuristicAdvisorOpponent: Boolean = false,
        /** When set, append matching interesting forks as JSONL and stop the series once [Export.maxRecords] is hit. */
        val export: Export? = null,
    )

    data class Export(
        val out: Path,
        val maxRecords: Int = 5,
        /** Only export findings that carry every listed tag (default: missed-claim dumps). */
        val requireTags: Set<BlindSpotTag> = setOf(BlindSpotTag.MISSED_CLAIM),
        /** Advisor own-turn soft-mask chain length from the split. */
        val softMaskChainMax: Int = 3,
        /** Truncate [out] before the series when true. */
        val truncate: Boolean = true,
    )

    fun playSeries(config: Config = Config()): BlindSpotSeriesReport {
        require(config.games >= 1) { "games must be ≥ 1" }
        val rng = Random(config.seed)
        val teams = TeamCatalog.allTeams()
        require(teams.size >= 2) { "Need ≥2 teams" }

        val model = onnxFactory.forProfile(config.onnxProfile)
        val advisor: OpponentStrategy
        val opponent: OpponentStrategy
        if (config.useHeuristicAdvisorOpponent) {
            advisor = scriptedOpponentStrategy
            opponent = scriptedOpponentStrategy
        } else {
            advisor = fatLookahead(config.advisorThinkNanos)
            opponent = fatLookahead(config.opponentThinkNanos)
        }

        val export = config.export
        if (export != null && export.truncate) {
            Files.deleteIfExists(export.out)
        }
        var exported = 0

        val findings = ArrayList<BlindSpotFinding>()
        val gameReports = ArrayList<BlindSpotGameReport>(config.games)
        var disagreements = 0
        var gamesPlayed = 0

        for (gameIndex in 0 until config.games) {
            if (export != null && exported >= export.maxRecords) break

            val homeTeam = teams[rng.nextInt(teams.size)]
            var awayTeam = teams[rng.nextInt(teams.size)]
            while (awayTeam.id == homeTeam.id) awayTeam = teams[rng.nextInt(teams.size)]

            val report = playGame(
                gameIndex = gameIndex,
                homeTeam = homeTeam,
                awayTeam = awayTeam,
                model = model,
                advisor = advisor,
                opponent = opponent,
                modelSeat = config.modelSeat,
                maxActions = config.maxActions,
                diceSeedBase = config.seed + gameIndex * 1_000_003L,
                export = export,
                exportedSoFar = exported,
            )
            disagreements += report.disagreements
            findings.addAll(report.interesting)
            gameReports.add(report)
            exported += report.exported
            gamesPlayed++
            System.err.printf(
                "blind-spot game %d/%d %s vs %s | score %d-%d | disagreements=%d interesting=%d actions=%d exported=%d%n",
                gameIndex + 1,
                config.games,
                homeTeam.id.value,
                awayTeam.id.value,
                report.homeScore,
                report.awayScore,
                report.disagreements,
                report.interesting.size,
                report.actionsPlayed,
                exported,
            )
        }

        return BlindSpotSeriesReport(
            games = gamesPlayed,
            disagreements = disagreements,
            interesting = findings.size,
            findings = findings,
            gamesDetail = gameReports,
            exported = exported,
        )
    }

    private fun playGame(
        gameIndex: Int,
        homeTeam: TeamCard,
        awayTeam: TeamCard,
        model: OpponentStrategy,
        advisor: OpponentStrategy,
        opponent: OpponentStrategy,
        modelSeat: TeamSide,
        maxActions: Int,
        diceSeedBase: Long,
        export: Export?,
        exportedSoFar: Int,
    ): BlindSpotGameReport {
        var state = matchGame.createMatch(
            homeTeamId = homeTeam.id,
            awayTeamId = awayTeam.id,
            homeControlledBy = CoachControl.COMPUTER,
            awayControlledBy = CoachControl.COMPUTER,
            // Align Coach A with the model seat so exported dumps open under that trainerSide.
            coachA = modelSeat,
        )
        var lastOutcome = matchGame.startMatch(state.id)
        state = repository.findById(state.id)

        val interesting = ArrayList<BlindSpotFinding>()
        var disagreements = 0
        var actionsPlayed = 0
        var disagreementOrdinalInTurn = 0
        var lastTurnNumber = state.progress.turnNumber
        var forkOrdinal = 0
        var exported = 0

        while (state.progress.result == null && actionsPlayed < maxActions) {
            if (export != null && exportedSoFar + exported >= export.maxRecords) break

            val inputRequired = lastOutcome.events.map { it.event }.filterIsInstance<DomainEvent.InputRequired>()
            check(inputRequired.isNotEmpty()) { "No InputRequired at action $actionsPlayed" }
            val acting = inputRequired.last().team
            val legal = legalMovesGenerator.forActingCoach(state)
            check(legal.isNotEmpty()) { "Empty legal menu at action $actionsPlayed" }

            if (state.progress.turnNumber != lastTurnNumber) {
                lastTurnNumber = state.progress.turnNumber
                disagreementOrdinalInTurn = 0
            }

            val chosen: LegalAction
            if (acting == modelSeat) {
                val modelPick = model.chooseAction(state, legal)
                val advisorPick = advisor.chooseAction(state, legal)
                if (modelPick.id != advisorPick.id) {
                    disagreements++
                    disagreementOrdinalInTurn++
                    forkOrdinal++
                    val diceSeed = diceSeedBase xor (forkOrdinal.toLong() shl 17) xor state.progress.turnNumber.toLong()
                    val fork = compareFork(
                        gameIndex = gameIndex,
                        snapshot = state,
                        modelSeat = modelSeat,
                        disagreementOrdinalInTurn = disagreementOrdinalInTurn,
                        modelAction = modelPick,
                        advisorAction = advisorPick,
                        modelStrategy = model,
                        advisorStrategy = advisor,
                        opponentStrategy = opponent,
                        diceSeed = diceSeed,
                    )
                    if (fork.finding.interesting) {
                        interesting.add(fork.finding)
                        logFinding(fork.finding)
                        if (export != null &&
                            exportedSoFar + exported < export.maxRecords &&
                            export.requireTags.all { it in fork.finding.tags }
                        ) {
                            exportWriter.append(export.out, fork.toExportRecord(export.softMaskChainMax))
                            exported++
                        }
                    }
                }
                chosen = modelPick
            } else {
                chosen = opponent.chooseAction(state, legal)
            }

            lastOutcome = matchGame.submitActionOutcome(state.id, chosen)
            actionsPlayed++
            state = repository.findById(state.id)
        }

        return BlindSpotGameReport(
            gameIndex = gameIndex,
            homeTeamId = homeTeam.id,
            awayTeamId = awayTeam.id,
            modelSeat = modelSeat,
            disagreements = disagreements,
            interesting = interesting,
            homeScore = state.progress.homeScore.points,
            awayScore = state.progress.awayScore.points,
            actionsPlayed = actionsPlayed,
            exported = exported,
        )
    }

    private data class ForkCompare(
        val finding: BlindSpotFinding,
        val snapshot: MatchState,
        val modelAction: LegalAction,
        val advisorOwnTurnActions: List<LegalAction>,
    ) {
        fun toExportRecord(softMaskChainMax: Int): BlindSpotExportRecord {
            val softMaskIds = advisorOwnTurnActions.map { it.id }.take(softMaskChainMax.coerceAtLeast(1))
            return BlindSpotExportRecord(
                state = PersistentMatchStates.fromDomain(snapshot.copy(dice = null)),
                diceSeed = finding.diceSeed,
                softMaskActionIds = softMaskIds,
                meta = BlindSpotExportMeta(
                    tags = finding.tags,
                    missedClaims = missedClaims(finding),
                    leftOpenClaims = leftOpenClaims(finding),
                    gameIndex = finding.gameIndex,
                    disagreementOrdinalInTurn = finding.disagreementOrdinalInTurn,
                    modelActionId = modelAction.id,
                    advisorPointsOwnTurn = ownTurnScorePassTarget(snapshot, finding),
                ),
            )
        }
    }

    private fun compareFork(
        gameIndex: Int,
        snapshot: MatchState,
        modelSeat: TeamSide,
        disagreementOrdinalInTurn: Int,
        modelAction: LegalAction,
        advisorAction: LegalAction,
        modelStrategy: OpponentStrategy,
        advisorStrategy: OpponentStrategy,
        opponentStrategy: OpponentStrategy,
        diceSeed: Long,
    ): ForkCompare {
        val (modelDice, advisorDice) = SharedDiceFactory.identicalPair(diceSeed)
        val modelPath = forkPlayer.playSplit(
            snapshot = snapshot,
            firstAction = modelAction,
            focal = modelSeat,
            ownStrategy = modelStrategy,
            oppStrategy = opponentStrategy,
            dice = modelDice,
        )
        val advisorPath = forkPlayer.playSplit(
            snapshot = snapshot,
            firstAction = advisorAction,
            focal = modelSeat,
            ownStrategy = advisorStrategy,
            oppStrategy = opponentStrategy,
            dice = advisorDice,
        )

        val finding = BlindSpotFinding(
            gameIndex = gameIndex,
            liveTurnNumber = snapshot.progress.turnNumber,
            modelSeat = modelSeat,
            disagreementOrdinalInTurn = disagreementOrdinalInTurn,
            activeChallenges = formatActiveChallenges(snapshot.cards),
            modelAction = modelAction.brief(),
            advisorAction = advisorAction.brief(),
            modelOwnTurnActions = modelPath.ownTurnSteps.map { it.annotated() },
            advisorOwnTurnActions = advisorPath.ownTurnSteps.map { it.annotated() },
            modelPointsOwnTurn = pointsFor(modelPath.afterOwnTurn.progress, modelSeat),
            advisorPointsOwnTurn = pointsFor(advisorPath.afterOwnTurn.progress, modelSeat),
            modelDiffOwnTurn = differential(modelPath.afterOwnTurn.progress, modelSeat),
            advisorDiffOwnTurn = differential(advisorPath.afterOwnTurn.progress, modelSeat),
            modelDiffAfterOppTurn = differential(modelPath.afterOppTurn.progress, modelSeat),
            advisorDiffAfterOppTurn = differential(advisorPath.afterOppTurn.progress, modelSeat),
            modelScoringThroughOpp = modelPath.scoringSummaryThroughOpp(),
            advisorScoringThroughOpp = advisorPath.scoringSummaryThroughOpp(),
            diceSeed = diceSeed,
        )
        return ForkCompare(
            finding = finding,
            snapshot = snapshot,
            modelAction = modelAction,
            advisorOwnTurnActions = advisorPath.ownTurnSteps.map { it.action },
        )
    }

    private fun logFinding(f: BlindSpotFinding) {
        System.err.printf(
            "  INTERESTING g=%d turn=%d disagree=%d tags=%s | model=%s advisor=%s | " + "ownPts m=%d a=%d ownDiff m=%d a=%d | after-opp diff m=%d a=%d | dice=%d%n" + "    active: %s%n" + "    model turn: %s%n" + "    advisor turn: %s%n" + "    model scored through opp: %s%n" + "    advisor scored through opp: %s%n",
            f.gameIndex,
            f.liveTurnNumber,
            f.disagreementOrdinalInTurn,
            f.tags.joinToString(",") { it.wire },
            f.modelAction,
            f.advisorAction,
            f.modelPointsOwnTurn,
            f.advisorPointsOwnTurn,
            f.modelDiffOwnTurn,
            f.advisorDiffOwnTurn,
            f.modelDiffAfterOppTurn,
            f.advisorDiffAfterOppTurn,
            f.diceSeed,
            f.activeChallenges,
            f.modelOwnTurnActions.joinToString(" → "),
            f.advisorOwnTurnActions.joinToString(" → "),
            f.modelScoringThroughOpp,
            f.advisorScoringThroughOpp,
        )
    }

    /** Each seat gets its own limit, instead of the one [LookaheadOpponentStrategy.thinkBudgetNanosFor] would read off the match. */
    private fun fatLookahead(thinkBudgetOverride: Long): OpponentStrategy =
        FixedBudgetLookahead(lookahead, thinkBudgetOverride)

    companion object {
        const val ADVISOR_THINK_NANOS = 1_000_000_000L
    }
}
