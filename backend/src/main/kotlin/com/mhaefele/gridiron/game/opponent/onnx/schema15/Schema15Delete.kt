package com.mhaefele.gridiron.game.opponent.onnx.schema15

/**
 * Grep tag for the deletable schema-15 ONNX fork: **SCHEMA15_DELETE**
 *
 * When every classpath `ai-opponent/{id}/manifest.json` is schema 16+ (canary test fails):
 * 1. Delete this whole package: `game/opponent/onnx/schema15/`
 *    (includes [Schema15ObsPacker] — frozen 3922 float remap — and factor-logit seating)
 * 2. Delete tests under `src/test/.../opponent/onnx/schema15/`
 * 3. Grep **SCHEMA15_DELETE** and strip dual-path wiring in:
 *    - [com.mhaefele.gridiron.game.opponent.onnx.OnnxOpponentFactory]
 *    - [com.mhaefele.gridiron.game.opponent.onnx.OnnxPolicySession]
 *    - [com.mhaefele.gridiron.api.ComputerOpponentController] (catalog KDoc)
 * 4. Keep catalog-era / multi-head ONNX only (live [com.mhaefele.gridiron.api.ai.mapping.AiObsPacker]).
 *
 * Do not reorder [Schema15LegalKind] or change [Schema15Layout.OBSERVATION_VECTOR_LENGTH]
 * while this package lives.
 */
@Suppress("unused")
object Schema15Delete {
    const val GREP_TAG = "SCHEMA15_DELETE"
}
