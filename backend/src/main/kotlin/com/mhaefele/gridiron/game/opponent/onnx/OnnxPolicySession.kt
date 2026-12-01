package com.mhaefele.gridiron.game.opponent.onnx

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.mhaefele.gridiron.api.ai.dto.AiLegalChoiceDto
import com.mhaefele.gridiron.api.ai.dto.AiObsLayout
import com.mhaefele.gridiron.api.ai.dto.AiPolicyHeadAxes
import com.mhaefele.gridiron.shared.OnnxOpponentProfile
import jakarta.annotation.PreDestroy
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component
import tools.jackson.databind.JsonNode
import tools.jackson.databind.json.JsonMapper
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * Classpath ONNX actors under ``ai-opponent/{profile}/`` → Discrete catalog logits.
 *
 * Schema [AiObsLayout.SCHEMA_VERSION]: packed obs + legal gather pads → `catalog_logits`
 * length [AiPolicyHeadAxes.GYM_CATALOG_N]. Soft-mask bias is omitted at export.
 */
@Component
class OnnxPolicySession(
    private val jsonMapper: JsonMapper,
    private val resourceLoader: ResourceLoader,
) : AutoCloseable {
    private data class Loaded(
        val session: OrtSession,
        val inputObsName: String,
        val inputCatalogName: String,
        val inputActorLinName: String,
        val inputDestLinName: String,
        val inputGatherCountName: String,
    )

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val sessions = ConcurrentHashMap<OnnxOpponentProfile, Loaded>()

    /** Profiles that are seatable now (files present + supported schema). */
    fun availableProfiles(): List<OnnxOpponentProfile> =
        OnnxOpponentProfile.entries.filter { isSeatable(it) }

    fun artifactsPresent(profile: OnnxOpponentProfile): Boolean {
        val manifest = resourceLoader.getResource(manifestLocation(profile))
        if (!manifest.exists()) return false
        val onnxName =
            manifest.inputStream.use { stream ->
                jsonMapper.readTree(stream).path("onnxFile").asString("policy.onnx")
            }
        return resourceLoader.getResource(modelLocation(profile, onnxName)).exists()
    }

    /** Wire / request id — unknown ids are absent, not invalid. */
    fun artifactsPresent(profileId: String): Boolean {
        val profile = OnnxOpponentProfile.fromId(profileId) ?: return false
        return artifactsPresent(profile)
    }

    fun isSeatable(profile: OnnxOpponentProfile): Boolean =
        unavailabilityReason(profile) == null

    /** Human-readable why [profile] cannot be seated, or null when seatable. */
    fun unavailabilityReason(profile: OnnxOpponentProfile): String? {
        if (!artifactsPresent(profile)) {
            return "ONNX opponent '${profile.id}' files missing under $CLASSPATH_PREFIX/${profile.id}/ — run: cd ai && ./export_opponent.sh ${profile.id}"
        }
        return try {
            val manifest = resourceLoader.getResource(manifestLocation(profile)).inputStream.use { jsonMapper.readTree(it) }
            validateManifest(manifest, profile)
            null
        } catch (ex: IllegalArgumentException) {
            ex.message
        } catch (ex: IllegalStateException) {
            ex.message
        }
    }

    fun ensureLoaded(profile: OnnxOpponentProfile) {
        if (sessions.containsKey(profile)) return
        sessions.computeIfAbsent(profile) { openSession(it) }
    }

    /** Catalog logits for one packed step; [rows] supply gather pads (geometry replace). */
    fun catalogLogits(profile: OnnxOpponentProfile, packedObs: FloatArray, rows: List<AiLegalChoiceDto>): FloatArray {
        require(rows.isNotEmpty()) { "No legal rows for ONNX catalogLogits" }
        check(rows.size <= AiPolicyHeadAxes.LEGAL_GATHER_PAD) { "legal gather count ${rows.size} > LEGAL_GATHER_PAD=${AiPolicyHeadAxes.LEGAL_GATHER_PAD}" }
        ensureLoaded(profile)
        val live = checkNotNull(sessions[profile]) { "ONNX session missing for profile=${profile.id} after ensureLoaded" }
        require(packedObs.size == AiObsLayout.OBSERVATION_VECTOR_LENGTH) { "packed obs length ${packedObs.size} != ${AiObsLayout.OBSERVATION_VECTOR_LENGTH}" }

        val catalog = LongArray(AiPolicyHeadAxes.LEGAL_GATHER_PAD) { -1L }
        val actor = LongArray(AiPolicyHeadAxes.LEGAL_GATHER_PAD) { -1L }
        val dest = LongArray(AiPolicyHeadAxes.LEGAL_GATHER_PAD) { -1L }
        for (i in rows.indices) {
            catalog[i] = rows[i].catalogIndex.toLong()
            actor[i] = rows[i].pitchActorLin.toLong()
            dest[i] = rows[i].pitchDestLin.toLong()
        }

        val obsShape = longArrayOf(1, packedObs.size.toLong())
        val padShape = longArrayOf(1, AiPolicyHeadAxes.LEGAL_GATHER_PAD.toLong())
        val countShape = longArrayOf(1, 1)
        val countBuf = longArrayOf(rows.size.toLong())
        val tensors = ArrayList<OnnxTensor>(5)
        try {
            tensors += OnnxTensor.createTensor(env, FloatBuffer.wrap(packedObs), obsShape)
            tensors += OnnxTensor.createTensor(env, LongBuffer.wrap(catalog), padShape)
            tensors += OnnxTensor.createTensor(env, LongBuffer.wrap(actor), padShape)
            tensors += OnnxTensor.createTensor(env, LongBuffer.wrap(dest), padShape)
            tensors += OnnxTensor.createTensor(env, LongBuffer.wrap(countBuf), countShape)
            val feeds = mapOf(
                live.inputObsName to tensors[0],
                live.inputCatalogName to tensors[1],
                live.inputActorLinName to tensors[2],
                live.inputDestLinName to tensors[3],
                live.inputGatherCountName to tensors[4],
            )
            live.session.run(feeds).use { results ->
                val out = results[0].value
                val logits =
                    when (out) {
                        is Array<*>   -> {
                            @Suppress("UNCHECKED_CAST")
                            out[0] as FloatArray
                        }
                        is FloatArray -> out
                        else          -> error("Unexpected ONNX output type ${out?.javaClass?.name}")
                    }
                require(logits.size == AiPolicyHeadAxes.GYM_CATALOG_N) { "ONNX catalog logit width ${logits.size} != ${AiPolicyHeadAxes.GYM_CATALOG_N}" }
                return logits.copyOf()
            }
        } finally {
            for (i in tensors.lastIndex downTo 0) tensors[i].close()
        }
    }

    @PreDestroy
    override fun close() {
        sessions.values.forEach { it.session.close() }
        sessions.clear()
    }

    private fun openSession(profile: OnnxOpponentProfile): Loaded {
        val manifestResource = resourceLoader.getResource(manifestLocation(profile))
        check(manifestResource.exists()) { "Missing classpath resource /$CLASSPATH_PREFIX/${profile.id}/manifest.json — run ai/export_opponent.sh ${profile.id}" }
        val manifest = manifestResource.inputStream.use { jsonMapper.readTree(it) }
        validateManifest(manifest, profile)
        val onnxName = manifest.path("onnxFile").asString("policy.onnx")
        val modelResource = resourceLoader.getResource(modelLocation(profile, onnxName))
        check(modelResource.exists()) { "Missing classpath resource /$CLASSPATH_PREFIX/${profile.id}/$onnxName — run ai/export_opponent.sh ${profile.id}" }
        val session = env.createSession(modelResource.inputStream.use { it.readBytes() }, OrtSession.SessionOptions())
        return Loaded(
            session = session,
            inputObsName = manifest.path("inputObsName").asString(INPUT_OBS),
            inputCatalogName = manifest.path("inputCatalogName").asString(INPUT_CATALOG),
            inputActorLinName = manifest.path("inputActorLinName").asString(INPUT_ACTOR_LIN),
            inputDestLinName = manifest.path("inputDestLinName").asString(INPUT_DEST_LIN),
            inputGatherCountName = manifest.path("inputGatherCountName").asString(INPUT_GATHER_COUNT),
        )
    }

    private fun validateManifest(manifest: JsonNode, expected: OnnxOpponentProfile) {
        val schemaVersion = manifest.path("schemaVersion").asInt()
        require(schemaVersion == AiObsLayout.SCHEMA_VERSION) { "ONNX opponent '${expected.id}' file is an old or unsupported version " + "(schemaVersion=$schemaVersion) and cannot be used — runtime needs schema ${AiObsLayout.SCHEMA_VERSION}; " + "re-export with: cd ai && ./export_opponent.sh ${expected.id}" }
        val obsLen = manifest.path("observationVectorLength").asInt()
        require(obsLen == AiObsLayout.OBSERVATION_VECTOR_LENGTH) { "ONNX opponent '${expected.id}' is incompatible " + "(observationVectorLength=$obsLen, runtime needs ${AiObsLayout.OBSERVATION_VECTOR_LENGTH}) — " + "re-export with: cd ai && ./export_opponent.sh ${expected.id}" }
        val catalogN = manifest.path("gymCatalogN").asInt()
        require(catalogN == AiPolicyHeadAxes.GYM_CATALOG_N) { "ONNX opponent '${expected.id}' is incompatible " + "(gymCatalogN=$catalogN, runtime needs ${AiPolicyHeadAxes.GYM_CATALOG_N}) — " + "re-export with: cd ai && ./export_opponent.sh ${expected.id}" }
        val gatherPad = manifest.path("legalGatherPad").asInt()
        require(gatherPad == AiPolicyHeadAxes.LEGAL_GATHER_PAD) { "ONNX opponent '${expected.id}' is incompatible " + "(legalGatherPad=$gatherPad, runtime needs ${AiPolicyHeadAxes.LEGAL_GATHER_PAD}) — " + "re-export with: cd ai && ./export_opponent.sh ${expected.id}" }
        val manifestProfile = manifest.path("profile").asString(expected.id)
        require(manifestProfile == expected.id) { "ONNX opponent folder '${expected.id}' has manifest profile=$manifestProfile — re-export with: cd ai && ./export_opponent.sh ${expected.id}" }
    }

    companion object {
        const val CLASSPATH_PREFIX = "ai-opponent"
        val DEFAULT_PROFILE: OnnxOpponentProfile = OnnxOpponentProfile.GENERAL

        // ONNX graph I/O names — must match Python export_onnx.py (wire strings, not a Kotlin enum).
        private const val INPUT_OBS = "packed_obs"
        private const val INPUT_CATALOG = "legal_catalog_index"
        private const val INPUT_ACTOR_LIN = "legal_pitch_actor_lin"
        private const val INPUT_DEST_LIN = "legal_pitch_dest_lin"
        private const val INPUT_GATHER_COUNT = "legal_gather_count"

        fun manifestLocation(profile: OnnxOpponentProfile): String =
            "classpath:$CLASSPATH_PREFIX/${profile.id}/manifest.json"

        fun modelLocation(profile: OnnxOpponentProfile, onnxFile: String): String =
            "classpath:$CLASSPATH_PREFIX/${profile.id}/$onnxFile"
    }
}
