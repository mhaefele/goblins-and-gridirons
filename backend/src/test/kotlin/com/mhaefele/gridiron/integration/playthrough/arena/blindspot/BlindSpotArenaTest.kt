package com.mhaefele.gridiron.integration.playthrough.arena.blindspot

import com.mhaefele.gridiron.api.ai.training.blindspot.BlindSpotTag
import com.mhaefele.gridiron.game.opponent.onnx.OnnxPolicySession
import com.mhaefele.gridiron.integration.support.BaseApiTest
import com.mhaefele.gridiron.shared.OnnxOpponentProfile
import com.mhaefele.gridiron.shared.TeamSide
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.springframework.beans.factory.annotation.Autowired
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.system.measureTimeMillis

/**
 * Model-vs-advisor blind-spot scans — excluded from default `mvn test` (under playthrough/).
 *
 * Run manually (both tests):
 * `mvn test -Dtest=BlindSpotArenaTest -Dsurefire.useFile=false`
 *
 * Fat lookahead only:
 * `mvn test -Dtest='BlindSpotArenaTest#scan general vs fat lookahead for scoring blind spots' -Dsurefire.useFile=false`
 *
 * Heuristic only:
 * `mvn test -Dtest='BlindSpotArenaTest#scan general vs heuristic for scoring blind spots' -Dsurefire.useFile=false`
 *
 * Missed-claim JSONL dump (review sample):
 * `mvn test -Dtest='BlindSpotArenaTest#export a few missed-claim blind spots to jsonl' -Dsurefire.useFile=false`
 *
 * Paste the printed tag + challenge-title tables into `ai/BLINDSPOTS.md` when refreshing.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BlindSpotArenaTest : BaseApiTest() {
    @Autowired
    private lateinit var arena: BlindSpotArena

    @Autowired
    private lateinit var onnxPolicy: OnnxPolicySession

    @BeforeAll
    fun requireGeneralOnnx() {
        assumeTrue(onnxPolicy.availableProfiles().any { it == OnnxOpponentProfile.GENERAL }) { "run ai/export_opponent.sh so classpath:ai-opponent/general/ is present" }
    }

    @BeforeEach
    fun randomLiveDice() {
        dice.usePassThrough()
    }

    @Test
    fun `scan general vs fat lookahead for scoring blind spots`() {
        runScan(
            label = "fat lookahead",
            config = BlindSpotArena.Config(games = 30, seed = 42L, onnxProfile = OnnxOpponentProfile.GENERAL),
        )
    }

    @Test
    fun `scan general vs heuristic for scoring blind spots`() {
        runScan(
            label = "heuristic",
            config = BlindSpotArena.Config(
                games = 30,
                seed = 42L,
                onnxProfile = OnnxOpponentProfile.GENERAL,
                useHeuristicAdvisorOpponent = true,
            ),
        )
    }

    @Test
    fun `export a few missed-claim blind spots to jsonl`() {
        val out = Path.of("..", "ai", "output", "blindspots", "sample-missed-claim.jsonl").toAbsolutePath().normalize()
        lateinit var report: BlindSpotSeriesReport
        val ms = measureTimeMillis { report = arena.playSeries(BlindSpotArena.Config(games = 4, seed = 42L, onnxProfile = OnnxOpponentProfile.GENERAL, export = BlindSpotArena.Export(out = out, maxRecords = 5, requireTags = setOf(BlindSpotTag.MISSED_CLAIM), softMaskChainMax = 3,),),) }
        println()
        println("=== BlindSpot export (${ms}ms) ===")
        println("out=$out")
        println("games=${report.games} exported=${report.exported} interesting=${report.interesting}")
        assertThat(report.exported).isGreaterThanOrEqualTo(1)
        assertThat(Files.exists(out)).isTrue()
        val lines = Files.readAllLines(out)
        assertThat(lines).hasSize(report.exported)
        println("first line prefix: ${lines.first().take(200)}…")
    }

    /**
     * Regenerates classpath `blindspots/exposure.jsonl` for BlindSpot exposure training.
     * Heuristic advisor for volume; no tag filter; soft-mask chain up to 5.
     * Writes **HOME then AWAY** series into the same file (bank keeps two seat queues).
     *
     * `mvn test -Dtest='BlindSpotArenaTest#export training bank jsonl' -Dsurefire.useFile=false`
     */
    @Test
    fun `export training bank jsonl`() {
        val out = Path.of("src", "main", "resources", "blindspots", "exposure.jsonl").toAbsolutePath().normalize()
        lateinit var homeReport: BlindSpotSeriesReport
        lateinit var awayReport: BlindSpotSeriesReport
        val ms = measureTimeMillis {
            homeReport = arena.playSeries(
                BlindSpotArena.Config(
                    games = 800,
                    seed = 42L,
                    onnxProfile = OnnxOpponentProfile.GENERAL,
                    useHeuristicAdvisorOpponent = true,
                    modelSeat = TeamSide.HOME,
                    export = BlindSpotArena.Export(
                        out = out,
                        maxRecords = 5000,
                        requireTags = emptySet(),
                        softMaskChainMax = 5,
                        truncate = true,
                    ),
                ),
            )
            awayReport = arena.playSeries(
                BlindSpotArena.Config(
                    games = 800,
                    seed = 43L,
                    onnxProfile = OnnxOpponentProfile.GENERAL,
                    useHeuristicAdvisorOpponent = true,
                    modelSeat = TeamSide.AWAY,
                    export = BlindSpotArena.Export(
                        out = out,
                        maxRecords = 5000,
                        requireTags = emptySet(),
                        softMaskChainMax = 5,
                        truncate = false,
                    ),
                ),
            )
        }
        val exported = homeReport.exported + awayReport.exported
        println()
        println("=== BlindSpot training bank (${ms}ms) ===")
        println("out=$out")
        println("home games=${homeReport.games} exported=${homeReport.exported} interesting=${homeReport.interesting}")
        println("away games=${awayReport.games} exported=${awayReport.exported} interesting=${awayReport.interesting}")
        println("total exported=$exported")
        assertThat(homeReport.exported).isGreaterThanOrEqualTo(50)
        assertThat(awayReport.exported).isGreaterThanOrEqualTo(50)
        val testCopy = Path.of("src", "test", "resources", "blindspots", "exposure.jsonl")
        Files.createDirectories(testCopy.parent)
        Files.copy(out, testCopy, StandardCopyOption.REPLACE_EXISTING)
        println("copied to $testCopy (${Files.readAllLines(out).size} lines)")
    }

    private fun runScan(label: String, config: BlindSpotArena.Config) {
        lateinit var report: BlindSpotSeriesReport
        val ms = measureTimeMillis { report = arena.playSeries(config) }

        println()
        println("=== BlindSpotArena $label (${ms}ms) ===")
        println(
            "games=${report.games} disagreements=${report.disagreements} " + "interesting=${report.interesting}",)
        report.findings.forEach { f ->
            println(
                "  g=${f.gameIndex} turn=${f.liveTurnNumber} disagree=${f.disagreementOrdinalInTurn} " + "tags=${f.tags.joinToString(",") { it.wire }} " + "model=${f.modelAction} advisor=${f.advisorAction} " + "ownPts m=${f.modelPointsOwnTurn} a=${f.advisorPointsOwnTurn} " + "ownDiff m=${f.modelDiffOwnTurn} a=${f.advisorDiffOwnTurn} " + "oppDiff m=${f.modelDiffAfterOppTurn} a=${f.advisorDiffAfterOppTurn}",)
            println("    active: ${f.activeChallenges}")
            println("    model: ${f.modelOwnTurnActions.joinToString(" → ")}")
            println("    advisor: ${f.advisorOwnTurnActions.joinToString(" → ")}")
            println("    model scored through opp: ${f.modelScoringThroughOpp}")
            println("    advisor scored through opp: ${f.advisorScoringThroughOpp}")
        }

        val n = report.findings.size.coerceAtLeast(1)
        val tagCounts = report.findings.flatMap { it.tags }.groupingBy { it }.eachCount()
        val family = listOf(BlindSpotTag.OFFENSE_MISS, BlindSpotTag.DEFENSE_LEAK)
        val leaf = tagCounts.keys.filter { it !in family }.sortedByDescending { tagCounts.getValue(it) }
        val offenseOnly = report.findings.count { BlindSpotTag.OFFENSE_MISS in it.tags && BlindSpotTag.DEFENSE_LEAK !in it.tags }
        val defenseOnly = report.findings.count { BlindSpotTag.DEFENSE_LEAK in it.tags && BlindSpotTag.OFFENSE_MISS !in it.tags }
        val bothFamilies = report.findings.count { BlindSpotTag.OFFENSE_MISS in it.tags && BlindSpotTag.DEFENSE_LEAK in it.tags }
        val neitherFamily = report.findings.count { BlindSpotTag.OFFENSE_MISS !in it.tags && BlindSpotTag.DEFENSE_LEAK !in it.tags }
        println()
        println("=== Family split (n=$n interesting) ===")
        println("  offense-only\t$offenseOnly\t${"%.1f".format(100.0 * offenseOnly / n)}%")
        println("  defense-only\t$defenseOnly\t${"%.1f".format(100.0 * defenseOnly / n)}%")
        println("  both\t$bothFamilies\t${"%.1f".format(100.0 * bothFamilies / n)}%")
        println("  neither\t$neitherFamily\t${"%.1f".format(100.0 * neitherFamily / n)}%")
        println()
        println("=== Tag rates (n=$n interesting; tags may stack) ===")
        for (tag in family + leaf) {
            val c = tagCounts[tag] ?: 0
            if (c == 0 && tag !in family) continue
            println("  ${tag.wire}\t$c\t${"%.1f".format(100.0 * c / n)}%")
        }
        val leafMulti = report.findings.count { f -> f.tags.count { it !in family } > 1 }
        println("  multi-leaf findings\t$leafMulti\t${"%.1f".format(100.0 * leafMulti / n)}%")

        val missedTitles = aggregateClaimDisplayCounts(report.findings.flatMap { missedClaims(it) })
        val leftOpenTitles = aggregateClaimDisplayCounts(report.findings.flatMap { leftOpenClaims(it) })
        val activeTitles = aggregateClaimDisplayCounts(report.findings.flatMap { activeClaimRelatedConditions(it) })
        println()
        println("=== Missed-claim titles (advisor us excess; n=${missedTitles.sumOf { it.second }}) ===")
        for ((title, count) in missedTitles) {
            println("  $title\t$count")
        }
        println()
        println("=== Left-claim-open titles (model them excess; n=${leftOpenTitles.sumOf { it.second }}) ===")
        for ((title, count) in leftOpenTitles) {
            println("  $title\t$count")
        }
        println()
        println("=== Active tableau at claim-related splits (n=${activeTitles.sumOf { it.second }}) ===")
        for ((title, count) in activeTitles) {
            println("  $title\t$count")
        }

        assertThat(report.games).isEqualTo(30)
        assertThat(report.gamesDetail).hasSize(30)
        assertThat(report.gamesDetail.sumOf { it.actionsPlayed }).isGreaterThan(0)
    }
}
