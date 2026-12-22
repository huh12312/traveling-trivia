package io.github.huh12312.travelingtrivia.core.pack

import io.github.huh12312.travelingtrivia.core.model.Pack
import kotlinx.serialization.json.Json

/** Reads and writes pack files (content/SCHEMA.md). Unknown fields are ignored so newer packs still load. */
object PackJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun decode(text: String): Pack = json.decodeFromString(Pack.serializer(), text)

    fun encode(pack: Pack): String = json.encodeToString(Pack.serializer(), pack)
}
