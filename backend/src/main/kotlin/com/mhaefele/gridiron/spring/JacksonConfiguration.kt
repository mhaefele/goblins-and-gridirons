package com.mhaefele.gridiron.spring

import com.mhaefele.gridiron.model.board.BallId
import com.mhaefele.gridiron.model.catalog.ChallengeCardId
import com.mhaefele.gridiron.model.catalog.PitchDefinitionId
import com.mhaefele.gridiron.model.catalog.TeamCatalogId
import com.mhaefele.gridiron.model.jackson.MatchStatePlayerProfileInflationModifier
import com.mhaefele.gridiron.shared.Coordinate
import com.mhaefele.gridiron.shared.DomainId
import com.mhaefele.gridiron.shared.LegalActionId
import com.mhaefele.gridiron.shared.MatchId
import com.mhaefele.gridiron.shared.PlayerId
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.core.JsonGenerator
import tools.jackson.core.JsonParser
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.KeyDeserializer
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.module.SimpleModule
import tools.jackson.databind.deser.std.StdDeserializer
import tools.jackson.databind.ser.std.StdSerializer

/**
 * Jackson module for cross-cutting serializers that annotations cannot express cleanly
 * (e.g. [DomainId] value types, [Coordinate] map keys, MatchState profile fill-up).
 * Type-specific wire shape belongs on the type itself — see `.cursor/rules/api-design.mdc`.
 */
@Configuration
class JacksonConfiguration {

    @Bean
    fun gridironFDomainModule(): SimpleModule =
        SimpleModule("gridiron-domain")
            .setDeserializerModifier(MatchStatePlayerProfileInflationModifier)
            .registerDomainId(PlayerId::class.java, ::PlayerId)
            .registerDomainId(MatchId::class.java, ::MatchId)
            .registerDomainId(TeamCatalogId::class.java, ::TeamCatalogId)
            .registerDomainId(PitchDefinitionId::class.java, ::PitchDefinitionId)
            .registerDomainId(ChallengeCardId::class.java, ::ChallengeCardId)
            .registerDomainId(LegalActionId::class.java, ::LegalActionId)
            .registerDomainId(BallId::class.java, ::BallId)
            .addKeySerializer(Coordinate::class.java, CoordinateKeySerializer())
            .addKeyDeserializer(Coordinate::class.java, CoordinateKeyDeserializer())
}

private fun <T : DomainId> SimpleModule.registerDomainId(
    type: Class<T>,
    factory: (String) -> T,
): SimpleModule =
    addSerializer(type, DomainIdValueSerializer(type))
        .addDeserializer(type, DomainIdValueDeserializer(type, factory))
        .addKeySerializer(type, DomainIdKeySerializer(type))
        .addKeyDeserializer(type, DomainIdKeyDeserializer(type, factory))

private class DomainIdValueSerializer<T : DomainId>(type: Class<T>) : StdSerializer<T>(type) {
    override fun serialize(value: T, gen: JsonGenerator, ctxt: SerializationContext) {
        gen.writeString(value.value)
    }
}

private class DomainIdValueDeserializer<T : DomainId>(
    type: Class<T>,
    private val factory: (String) -> T,
) : StdDeserializer<T>(type) {
    override fun deserialize(p: JsonParser, ctxt: DeserializationContext): T {
        val text = p.valueAsString
        if (text.isBlank()) {
            throw ctxt.weirdStringException(text, handledType(), "id must not be blank")
        }
        return factory(text)
    }
}

private class DomainIdKeySerializer<T : DomainId>(type: Class<T>) : StdSerializer<T>(type) {
    override fun serialize(value: T, gen: JsonGenerator, ctxt: SerializationContext) {
        gen.writeName(value.value)
    }
}

private class DomainIdKeyDeserializer<T : DomainId>(
    private val type: Class<T>,
    private val factory: (String) -> T,
) : KeyDeserializer() {
    override fun deserializeKey(key: String, ctxt: DeserializationContext): T {
        if (key.isBlank()) {
            throw ctxt.weirdKeyException(type, key, "id must not be blank")
        }
        return factory(key)
    }
}

/** Map-key wire: `"x,y"` (compact, stable). */
private class CoordinateKeySerializer : StdSerializer<Coordinate>(Coordinate::class.java) {
    override fun serialize(value: Coordinate, gen: JsonGenerator, ctxt: SerializationContext) {
        gen.writeName("${value.x},${value.y}")
    }
}

private class CoordinateKeyDeserializer : KeyDeserializer() {
    override fun deserializeKey(key: String, ctxt: DeserializationContext): Coordinate {
        val parts = key.split(',')
        if (parts.size != 2) {
            throw ctxt.weirdKeyException(Coordinate::class.java, key, "expected \"x,y\"")
        }
        val x = parts[0].toIntOrNull()
            ?: throw ctxt.weirdKeyException(Coordinate::class.java, key, "x must be int")
        val y = parts[1].toIntOrNull()
            ?: throw ctxt.weirdKeyException(Coordinate::class.java, key, "y must be int")
        return Coordinate(x, y)
    }
}
