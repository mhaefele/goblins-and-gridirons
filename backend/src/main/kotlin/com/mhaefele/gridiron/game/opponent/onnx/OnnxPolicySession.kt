package com.mhaefele.gridiron.game.opponent.onnx

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.mhaefele.gridiron.api.ai.dto.AiObsLayout
import com.mhaefele.gridiron.game.opponent.onnx.schema15.Schema15Layout
import com.mhaefele.gridiron.game.opponent.onnx.schema15.Schema15OnnxSession
import com.mhaefele.gridiron.shared.OnnxOpponentProfile
import jakarta.annotation.PreDestroy
import org.springframework.core.io.ResourceLoader
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.util.concurrent.ConcurrentHashMap

/**
 * Classpath ONNX actors under ``ai-opponent/{profile}/``.
 *
 * Schema 15 factor-logit artifacts are seated via [Schema15OnnxSession] (deletable side package).
 * Join-score Discrete(1024) schema 16–25 retired with multi-head (schema 26).
 * TODO(multi-head ONNX): export MultiDiscrete heads and seat them here.
 *
 * SCHEMA15_DELETE: drop [schema15] ctor dep, schema-15 arm in [unavailabilityReason].
 */
@Component
class OnnxPolicySession(
    private val jsonMapper: JsonMapper,
    private val resourceLoader: ResourceLoader,
    private val schema15: Schema15OnnxSession, // SCHEMA15_DELETE
) : AutoCloseable {
    private data class Loaded(
        val session: OrtSession,
        val inputObsName: String,
        val profile: OnnxOpponentProfile,
        val schemaVersion: Int,
    )

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val sessions = ConcurrentHashMap<OnnxOpponentProfile, Loaded>()

    /** Profiles that are seatable now (files present + supported schema). SCHEMA15_DELETE: drop “15”. */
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

    /** Manifest `schemaVersion` when artifacts exist; null when missing/unreadable. */
    fun manifestSchemaVersion(profile: OnnxOpponentProfile): Int? {
        if (!artifactsPresent(profile)) return null
        return try {
            resourceLoader.getResource(manifestLocation(profile)).inputStream.use {
                jsonMapper.readTree(it).path("schemaVersion").asInt()
            }
        } catch (_: Exception) {
            null
        }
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
            when (val schemaVersion = manifest.path("schemaVersion").asInt()) {
                // SCHEMA15_DELETE: remove this arm
                Schema15Layout.SCHEMA_VERSION -> schema15.unavailabilityReason(profile, manifest)
                // TODO(multi-head ONNX): validate MultiDiscrete manifest + seat.
                AiObsLayout.SCHEMA_VERSION ->
                    "ONNX opponent '${profile.id}' schema ${AiObsLayout.SCHEMA_VERSION} multi-head export not implemented yet (join-score Discrete retired)"
                else ->
                    "ONNX opponent '${profile.id}' file is an old or unsupported version (schemaVersion=$schemaVersion) and cannot be used — " +
                        "runtime seats schema ${Schema15Layout.SCHEMA_VERSION} (legacy) or multi-head ${AiObsLayout.SCHEMA_VERSION} when exported; " +
                        "join-score 16–25 retired. Re-export with: cd ai && ./export_opponent.sh ${profile.id}"
            }
        } catch (ex: IllegalArgumentException) {
            ex.message
        } catch (ex: IllegalStateException) {
            ex.message
        }
    }

    fun ensureLoaded(profile: OnnxOpponentProfile) {
        error(
            "ONNX ensureLoaded(${profile.id}): join-score schema-16 session path removed — " +
                "TODO(multi-head ONNX) export + seat MultiDiscrete heads",
        )
    }

    @PreDestroy
    override fun close() {
        sessions.values.forEach { it.session.close() }
        sessions.clear()
    }

    companion object {
        const val CLASSPATH_PREFIX = "ai-opponent"
        val DEFAULT_PROFILE: OnnxOpponentProfile = OnnxOpponentProfile.GENERAL

        fun manifestLocation(profile: OnnxOpponentProfile): String =
            "classpath:$CLASSPATH_PREFIX/${profile.id}/manifest.json"

        fun modelLocation(profile: OnnxOpponentProfile, onnxFile: String): String =
            "classpath:$CLASSPATH_PREFIX/${profile.id}/$onnxFile"
    }
}
