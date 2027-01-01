package com.notifilm.app.data.local

import com.notifilm.app.domain.model.TrackedFranchise
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class NotifilmBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val franchises: List<TrackedFranchise>,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

object CollectionBackupCodec {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(franchises: List<TrackedFranchise>, nowEpochMs: Long = System.currentTimeMillis()): String {
        val payload = NotifilmBackupPayload(
            schemaVersion = NotifilmBackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = nowEpochMs,
            franchises = franchises,
        )
        return json.encodeToString(payload)
    }

    fun decode(rawJson: String): Result<List<TrackedFranchise>> {
        return runCatching {
            val trimmed = rawJson.trim()
            require(trimmed.isNotEmpty()) { "File cadangan kosong." }
            val payload = json.decodeFromString<NotifilmBackupPayload>(trimmed)
            require(payload.schemaVersion in 1..NotifilmBackupPayload.CURRENT_SCHEMA_VERSION) {
                "Versi cadangan (${payload.schemaVersion}) tidak didukung."
            }
            payload.franchises.filter { it.id.isNotBlank() && it.title.isNotBlank() }
        }
    }
}
