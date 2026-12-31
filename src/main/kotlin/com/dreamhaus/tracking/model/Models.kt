package com.dreamhaus.tracking.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class BackupV2(
    val version: Int = 2,
    val timestamp: Long = System.currentTimeMillis(),
    val companyName: String = "DreamHaus",
    val responsiblePerson: String = "",
    val workers: List<Worker> = emptyList(),
    val attendance: List<AttendanceEntry> = emptyList(),
    val advances: List<Advance> = emptyList(),
    val rateHistory: List<RateHistoryEntry> = emptyList(),
    // Preserved verbatim so round-tripping with the Android app never drops salaryPayments.
    val salaryPayments: JsonElement? = null
)

@Serializable
data class Worker(
    val id: Long,
    val orderIndex: Int = 0,
    val fullName: String,
    val position: String = "",
    val hourlyRate: Double = 0.0,
    val phone: String = "",
    val hasSep: Boolean = false,
    val sepDetails: String = "",
    val shoeSize: String = "",
    val jacketSize: String = "",
    val pantsSize: String = "",
    val birthYear: Int? = null,
    val isActive: Boolean = true,
    val notes: String = ""
)

@Serializable
data class AttendanceEntry(
    val workerId: Long,
    val year: Int,
    val month: Int,
    val day: Int,
    val hours: Double? = null,
    val status: String? = null
)

object AttendanceStatus {
    const val DAY_OFF = "DAY_OFF"
    const val SICK = "SICK"
    const val ABSENT = "ABSENT"
    const val VACATION = "VACATION"
}

@Serializable
data class Advance(
    val id: Long,
    val workerId: Long,
    val workerName: String = "",
    val date: String,
    val amount: Double,
    val currency: String = "zł",
    val comment: String = "",
    val paymentMethod: String = "Наличные"
)

@Serializable
data class RateHistoryEntry(
    val id: Long,
    val workerId: Long,
    val rate: Double,
    val effectiveFrom: String,
    val note: String = ""
)

data class AppSettings(
    val companyName: String = "DreamHaus",
    val responsiblePerson: String = "Maksym Terekhov",
    val backupVersion: Int = 2,
    val lastModifiedTimestamp: Long = 0L,
    val driveFileId: String = "",
    val driveFileName: String = "dreamhaus_backup.json",
    val driveFolderName: String = "DreamHaus - Учёт Рабочих",
    val lastSyncTimestamp: Long = 0L,
    val lastSyncDirection: String = ""
)

/**
 * Worker representation for tables and reports, including optional archived placeholders
 * for workerIds referenced in historical attendance/advances/rateHistory records.
 */
data class WorkerDisplay(
    val id: Long,
    val orderIndex: Int,
    val fullName: String,
    val position: String,
    val hourlyRate: Double,
    val isActive: Boolean,
    val isArchivedPlaceholder: Boolean
)

data class WorkerMonthSummary(
    val worker: WorkerDisplay,
    val totalHours: Double,
    val workedDays: Int,
    val sickDays: Int,
    val dayOffDays: Int,
    val earnedAmount: Double,
    val advancesAmount: Double
) {
    val netAmount: Double get() = earnedAmount - advancesAmount
}

data class BackupStats(
    val version: Int,
    val timestamp: Long,
    val companyName: String,
    val workersCount: Int,
    val attendanceCount: Int,
    val advancesCount: Int,
    val rateHistoryCount: Int,
    val archivedWorkerIdsCount: Int
)
