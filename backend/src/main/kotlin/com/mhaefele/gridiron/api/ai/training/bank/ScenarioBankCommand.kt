package com.mhaefele.gridiron.api.ai.training.bank

import com.mhaefele.gridiron.model.TrainingScenarioEnum
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.ExitCodeGenerator
import org.springframework.boot.SpringApplication
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.stereotype.Component
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * Headless dump: `--export-scenario-bank` (or `gridiron.scenario-bank.enabled=true`).
 *
 * Flags: `--openings`, `--out`, `--scenario` (repeatable / comma list), `--difficulty` (`0` or `0-5`).
 * Bean is off unless the property is true so `mvn test` never [exitProcess].
 */
@Component
@ConditionalOnProperty(name = [ScenarioBankCli.ENABLED_PROPERTY], havingValue = "true")
class ScenarioBankCommand(
    private val exporter: ScenarioBankExporter,
    private val context: ConfigurableApplicationContext,
) : ApplicationRunner {
    override fun run(args: ApplicationArguments) {
        var code = 1
        try {
            exporter.export(parse(args))
            code = 0
        } catch (ex: Exception) {
            log.error("scenario-bank failed", ex)
        } finally {
            exitProcess(SpringApplication.exit(context, ExitCodeGenerator { code }))
        }
    }

    private fun parse(args: ApplicationArguments): ScenarioBankRequest {
        val difficultySpec = option(args, ScenarioBankCli.Option.DIFFICULTY) ?: ScenarioBankCli.DEFAULT_DIFFICULTY_SPEC
        return ScenarioBankRequest(
            openingsPerSlot = option(args, ScenarioBankCli.Option.OPENINGS)?.toInt() ?: ScenarioBankCli.DEFAULT_OPENINGS,
            outDir = Path.of(option(args, ScenarioBankCli.Option.OUT) ?: ScenarioBankCli.DEFAULT_OUT_DIR.toString()),
            scenarios = parseScenarios(args),
            difficulties = parseDifficulties(difficultySpec),
        )
    }

    private fun parseScenarios(args: ApplicationArguments): List<TrainingScenarioEnum> {
        val raw = args.getOptionValues(ScenarioBankCli.Option.SCENARIO.key).orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (raw.isEmpty()) return ScenarioBankExporter.DEFAULT_SCENARIOS
        return raw.map { TrainingScenarioEnum.valueOf(it.uppercase()) }
    }

    private fun parseDifficulties(spec: String): IntRange {
        val parts = spec.split('-', limit = 2).map { it.trim() }
        if (parts.size == 1) {
            val only = parts[0].toInt()
            return only..only
        }
        return parts[0].toInt()..parts[1].toInt()
    }

    private fun option(args: ApplicationArguments, flag: ScenarioBankCli.Option): String? =
        args.getOptionValues(flag.key)?.last()

    private companion object {
        private val log = LoggerFactory.getLogger(ScenarioBankCommand::class.java)
    }
}
