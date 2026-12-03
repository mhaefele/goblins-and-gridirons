package com.mhaefele.gridiron.api.ai.training.bank

/** How [ScenarioBankExpander] decided which legals can still reach PASS. */
internal enum class ScenarioBankExpandKind {
    /** Play each legal under [com.mhaefele.gridiron.model.MatchDiceScript.fromSeed]; child reaches PASS ⇒ keep. */
    SEEDED_DICE_REACHABILITY,
}
