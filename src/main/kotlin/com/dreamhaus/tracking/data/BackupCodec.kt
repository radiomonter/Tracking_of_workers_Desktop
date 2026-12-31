package com.dreamhaus.tracking.data

import com.dreamhaus.tracking.model.BackupStats
import com.dreamhaus.tracking.model.BackupV2
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

object BackupCodec {
    val json: Json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
    }

    fun encode(backup: BackupV2): String = json.encodeToString(backup)

    fun decode(content: String): BackupV2 {
        val cleaned = content.removePrefix("\uFEFF").trim()
        require(cleaned.isNotEmpty()) { "JSON-файл пуст" }
        val backup = json.decodeFromString<BackupV2>(cleaned)
        require(backup.version >= 1) { "Неподдерживаемая версия формата: ${backup.version}" }
        return backup
    }

    fun decodeFile(file: File): BackupV2 = decode(file.readText(Charsets.UTF_8))

    fun encodeToFile(backup: BackupV2, file: File) {
        file.parentFile?.let { if (!it.exists()) it.mkdirs() }
        file.writeText(encode(backup), Charsets.UTF_8)
    }

    fun stats(backup: BackupV2): BackupStats {
        val knownIds = backup.workers.map { it.id }.toSet()
        val referencedIds = buildSet {
            backup.attendance.forEach { add(it.workerId) }
            backup.advances.forEach { add(it.workerId) }
            backup.rateHistory.forEach { add(it.workerId) }
        }
        return BackupStats(
            version = backup.version,
            timestamp = backup.timestamp,
            companyName = backup.companyName,
            workersCount = backup.workers.size,
            attendanceCount = backup.attendance.size,
            advancesCount = backup.advances.size,
            rateHistoryCount = backup.rateHistory.size,
            archivedWorkerIdsCount = (referencedIds - knownIds).size
        )
    }
}
