package com.mhaefele.gridiron

import com.mhaefele.gridiron.api.ai.training.bank.ScenarioBankCli
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication

@SpringBootApplication
class GridironApplication

fun main(args: Array<String>) {
    val expertExport = args.any { it == "--export-expert" || it.startsWith("--export-expert=") } ||
        args.any { it.startsWith("--gridiron.expert-export.enabled=") && it.substringAfter('=').equals("true", ignoreCase = true) }
    val integrationExport = args.any { it == "--export-integration" || it.startsWith("--export-integration=") } ||
        args.any { it.startsWith("--gridiron.integration-export.enabled=") && it.substringAfter('=').equals("true", ignoreCase = true) }
    val scenarioBank = args.any { it == ScenarioBankCli.EXPORT_FLAG || it.startsWith("${ScenarioBankCli.EXPORT_FLAG}=") } ||
        args.any { it.startsWith("--${ScenarioBankCli.ENABLED_PROPERTY}=") && it.substringAfter('=').equals("true", ignoreCase = true) }
    val headless = expertExport || integrationExport || scenarioBank
    val forwarded = buildList {
        addAll(args.filter { it != "--export-expert" && it != "--export-integration" && it != ScenarioBankCli.EXPORT_FLAG })
        if (expertExport && none { it.startsWith("--gridiron.expert-export.enabled=") }) add("--gridiron.expert-export.enabled=true")
        if (integrationExport && none { it.startsWith("--gridiron.integration-export.enabled=") }) add("--gridiron.integration-export.enabled=true")
        if (scenarioBank && none { it.startsWith("--${ScenarioBankCli.ENABLED_PROPERTY}=") }) add(ScenarioBankCli.ENABLED_ARG)
        if (headless && none { it.startsWith("--spring.main.web-application-type=") }) add("--spring.main.web-application-type=none")
    }.toTypedArray()
    runApplication<GridironApplication>(*forwarded)
}
