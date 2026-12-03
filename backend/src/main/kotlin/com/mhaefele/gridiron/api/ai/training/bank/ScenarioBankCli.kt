package com.mhaefele.gridiron.api.ai.training.bank

import java.nio.file.Path

/** Headless bank launch / CLI surface — keeps argv and Spring property names in one place. */
internal object ScenarioBankCli {
    const val EXPORT_FLAG = "--export-scenario-bank"
    const val ENABLED_PROPERTY = "gridiron.scenario-bank.enabled"
    const val ENABLED_ARG = "--gridiron.scenario-bank.enabled=true"
    val DEFAULT_OUT_DIR: Path = Path.of("../ai/output/scenario-bank")
    const val DEFAULT_DIFFICULTY_SPEC = "0-5"
    /** 0 = run forever (Ctrl-C); each finished opening is appended + fsynced. */
    const val DEFAULT_OPENINGS = 0

    enum class Option(val key: String) {
        OPENINGS("openings"),
        OUT("out"),
        SCENARIO("scenario"),
        DIFFICULTY("difficulty"),
    }
}
