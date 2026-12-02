package com.mhaefele.gridiron.api.ai.training.blindspot

import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * Append-only **JSON Lines** writer for [BlindSpotExportRecord].
 * [FileChannel.force] after each line so Ctrl-C keeps every finished record.
 */
@Component
class BlindSpotExportWriter(
    private val jsonMapper: JsonMapper,
) {
    fun append(out: Path, record: BlindSpotExportRecord) {
        Files.createDirectories(out.parent ?: error("BlindSpotExportWriter needs a file path with a parent: $out"))
        val line = jsonMapper.writeValueAsString(record) + "\n"
        FileChannel.open(out, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND).use { channel ->
            channel.write(ByteBuffer.wrap(line.toByteArray(StandardCharsets.UTF_8)))
            channel.force(true)
        }
    }
}
