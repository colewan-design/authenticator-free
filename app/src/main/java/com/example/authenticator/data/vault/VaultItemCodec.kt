package com.example.authenticator.data.vault

import com.example.authenticator.domain.model.VaultItemFields
import java.nio.charset.StandardCharsets
import kotlinx.serialization.json.Json

/** JSON form of the encrypted item payload. */
object VaultItemCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    fun encode(fields: VaultItemFields): ByteArray =
        json.encodeToString(VaultItemFields.serializer(), fields).toByteArray(StandardCharsets.UTF_8)

    fun decode(bytes: ByteArray): VaultItemFields =
        json.decodeFromString(VaultItemFields.serializer(), String(bytes, StandardCharsets.UTF_8))
}
