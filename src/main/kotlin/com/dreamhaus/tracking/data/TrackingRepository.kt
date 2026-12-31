package com.dreamhaus.tracking.data

import com.dreamhaus.tracking.db.DreamHausDatabase
import com.dreamhaus.tracking.model.Advance
import com.dreamhaus.tracking.model.AppSettings
import com.dreamhaus.tracking.model.AttendanceEntry
import com.dreamhaus.tracking.model.BackupV2
import com.dreamhaus.tracking.model.RateHistoryEntry
import com.dreamhaus.tracking.model.Worker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement

class TrackingRepository(
    private val database: DreamHausDatabase
) {
    private val q = database.dreamHausQueries

    private fun getSettingValue(key: String, default: String = ""): String =
        q.getSetting(key).executeAsOneOrNull() ?: default

    private fun setSettingValue(key: String, value: String) {
        q.upsertSetting(key, value)
    }

    private fun touchLocalTimestamp(ts: Long = System.currentTimeMillis()) {
        setSettingValue(KEY_LAST_MODIFIED, ts.toString())
    }

    suspend fun loadSettings(): AppSettings = withContext(Dispatchers.IO) {
        val rawFileName = getSettingValue(KEY_DRIVE_FILE_NAME, DEFAULT_DRIVE_FILE_NAME)
        val rawFolderName = getSettingValue(KEY_DRIVE_FOLDER_NAME, DEFAULT_DRIVE_FOLDER_NAME)
        // Migrate untouched initial desktop defaults to match the Android app's exact Drive path.
        val isOldUntouchedDefault = rawFileName == "dreamhaus_backup_v2.json" && rawFolderName.isBlank()
        AppSettings(
            companyName = getSettingValue(KEY_COMPANY_NAME, "DreamHaus"),
            responsiblePerson = getSettingValue(KEY_RESPONSIBLE_PERSON, "Maksym Terekhov"),
            backupVersion = getSettingValue(KEY_BACKUP_VERSION, "2").toIntOrNull() ?: 2,
            lastModifiedTimestamp = getSettingValue(KEY_LAST_MODIFIED, "0").toLongOrNull() ?: 0L,
            driveFileId = if (isOldUntouchedDefault) "" else getSettingValue(KEY_DRIVE_FILE_ID, ""),
            driveFileName = if (isOldUntouchedDefault) DEFAULT_DRIVE_FILE_NAME else rawFileName,
            driveFolderName = if (isOldUntouchedDefault) DEFAULT_DRIVE_FOLDER_NAME else rawFolderName,
            lastSyncTimestamp = getSettingValue(KEY_LAST_SYNC_TS, "0").toLongOrNull() ?: 0L,
            lastSyncDirection = getSettingValue(KEY_LAST_SYNC_DIR, "")
        )
    }

    suspend fun saveSettings(settings: AppSettings, touchModified: Boolean = true) = withContext(Dispatchers.IO) {
        database.transaction {
            setSettingValue(KEY_COMPANY_NAME, settings.companyName.trim())
            setSettingValue(KEY_RESPONSIBLE_PERSON, settings.responsiblePerson.trim())
            setSettingValue(KEY_BACKUP_VERSION, settings.backupVersion.toString())
            setSettingValue(KEY_DRIVE_FILE_ID, settings.driveFileId.trim())
            setSettingValue(KEY_DRIVE_FILE_NAME, settings.driveFileName.trim().ifBlank { DEFAULT_DRIVE_FILE_NAME })
            setSettingValue(KEY_DRIVE_FOLDER_NAME, settings.driveFolderName.trim())
            setSettingValue(KEY_LAST_SYNC_TS, settings.lastSyncTimestamp.toString())
            setSettingValue(KEY_LAST_SYNC_DIR, settings.lastSyncDirection)
            if (touchModified) {
                touchLocalTimestamp()
            }
        }
    }

    suspend fun markDriveSynced(fileId: String, syncTimestamp: Long, direction: String) = withContext(Dispatchers.IO) {
        database.transaction {
            setSettingValue(KEY_DRIVE_FILE_ID, fileId)
            setSettingValue(KEY_LAST_SYNC_TS, syncTimestamp.toString())
            setSettingValue(KEY_LAST_SYNC_DIR, direction)
        }
    }

    suspend fun loadWorkers(): List<Worker> = withContext(Dispatchers.IO) {
        q.selectAllWorkers().executeAsList().map { row ->
            Worker(
                id = row.id,
                orderIndex = row.order_index.toInt(),
                fullName = row.full_name,
                position = row.position,
                hourlyRate = row.hourly_rate,
                phone = row.phone,
                hasSep = row.has_sep != 0L,
                sepDetails = row.sep_details,
                shoeSize = row.shoe_size,
                jacketSize = row.jacket_size,
                pantsSize = row.pants_size,
                birthYear = row.birth_year?.toInt(),
                isActive = row.is_active != 0L,
                notes = row.notes
            )
        }
    }

    suspend fun saveWorker(worker: Worker) = withContext(Dispatchers.IO) {
        database.transaction {
            q.upsertWorker(
                id = worker.id,
                order_index = worker.orderIndex.toLong(),
                full_name = worker.fullName.trim(),
                position = worker.position.trim(),
                hourly_rate = worker.hourlyRate,
                phone = worker.phone.trim(),
                has_sep = if (worker.hasSep) 1L else 0L,
                sep_details = worker.sepDetails.trim(),
                shoe_size = worker.shoeSize.trim(),
                jacket_size = worker.jacketSize.trim(),
                pants_size = worker.pantsSize.trim(),
                birth_year = worker.birthYear?.toLong(),
                is_active = if (worker.isActive) 1L else 0L,
                notes = worker.notes
            )
            touchLocalTimestamp()
        }
    }

    suspend fun deleteWorker(workerId: Long) = withContext(Dispatchers.IO) {
        database.transaction {
            q.deleteWorkerById(workerId)
            touchLocalTimestamp()
        }
    }

    suspend fun loadAllAttendance(): List<AttendanceEntry> = withContext(Dispatchers.IO) {
        q.selectAllAttendance().executeAsList().map { row ->
            AttendanceEntry(
                workerId = row.worker_id,
                year = row.year.toInt(),
                month = row.month.toInt(),
                day = row.day.toInt(),
                hours = row.hours,
                status = row.status
            )
        }
    }

    suspend fun setAttendance(entry: AttendanceEntry) = withContext(Dispatchers.IO) {
        database.transaction {
            if (entry.hours == null && entry.status.isNullOrBlank()) {
                q.deleteAttendanceCell(
                    worker_id = entry.workerId,
                    year = entry.year.toLong(),
                    month = entry.month.toLong(),
                    day = entry.day.toLong()
                )
            } else {
                q.upsertAttendance(
                    worker_id = entry.workerId,
                    year = entry.year.toLong(),
                    month = entry.month.toLong(),
                    day = entry.day.toLong(),
                    hours = entry.hours,
                    status = entry.status?.takeIf { it.isNotBlank() }
                )
            }
            touchLocalTimestamp()
        }
    }

    suspend fun clearAttendance(workerId: Long, year: Int, month: Int, day: Int) = withContext(Dispatchers.IO) {
        database.transaction {
            q.deleteAttendanceCell(workerId, year.toLong(), month.toLong(), day.toLong())
            touchLocalTimestamp()
        }
    }

    suspend fun loadAdvances(): List<Advance> = withContext(Dispatchers.IO) {
        q.selectAllAdvances().executeAsList().map { row ->
            Advance(
                id = row.id,
                workerId = row.worker_id,
                workerName = row.worker_name,
                date = row.date,
                amount = row.amount,
                currency = row.currency,
                comment = row.comment,
                paymentMethod = row.payment_method
            )
        }
    }

    suspend fun saveAdvance(advance: Advance) = withContext(Dispatchers.IO) {
        database.transaction {
            q.upsertAdvance(
                id = advance.id,
                worker_id = advance.workerId,
                worker_name = advance.workerName.trim(),
                date = advance.date.trim(),
                amount = advance.amount,
                currency = advance.currency.trim().ifBlank { "zł" },
                comment = advance.comment.trim(),
                payment_method = advance.paymentMethod.trim().ifBlank { "Наличные" }
            )
            touchLocalTimestamp()
        }
    }

    suspend fun deleteAdvance(advanceId: Long) = withContext(Dispatchers.IO) {
        database.transaction {
            q.deleteAdvanceById(advanceId)
            touchLocalTimestamp()
        }
    }

    suspend fun loadRateHistory(): List<RateHistoryEntry> = withContext(Dispatchers.IO) {
        q.selectAllRates().executeAsList().map { row ->
            RateHistoryEntry(
                id = row.id,
                workerId = row.worker_id,
                rate = row.rate,
                effectiveFrom = row.effective_from,
                note = row.note
            )
        }
    }

    suspend fun saveRate(entry: RateHistoryEntry, updateWorkerCurrentRate: Boolean = false) = withContext(Dispatchers.IO) {
        database.transaction {
            q.upsertRate(
                id = entry.id,
                worker_id = entry.workerId,
                rate = entry.rate,
                effective_from = entry.effectiveFrom.trim(),
                note = entry.note.trim()
            )
            if (updateWorkerCurrentRate) {
                val worker = q.selectAllWorkers().executeAsList().firstOrNull { it.id == entry.workerId }
                if (worker != null) {
                    q.upsertWorker(
                        id = worker.id,
                        order_index = worker.order_index,
                        full_name = worker.full_name,
                        position = worker.position,
                        hourly_rate = entry.rate,
                        phone = worker.phone,
                        has_sep = worker.has_sep,
                        sep_details = worker.sep_details,
                        shoe_size = worker.shoe_size,
                        jacket_size = worker.jacket_size,
                        pants_size = worker.pants_size,
                        birth_year = worker.birth_year,
                        is_active = worker.is_active,
                        notes = worker.notes
                    )
                }
            }
            touchLocalTimestamp()
        }
    }

    suspend fun deleteRate(rateId: Long) = withContext(Dispatchers.IO) {
        database.transaction {
            q.deleteRateById(rateId)
            touchLocalTimestamp()
        }
    }

    suspend fun loadSalaryPaymentsElement(): JsonElement? = withContext(Dispatchers.IO) {
        val raw = getSettingValue(KEY_SALARY_PAYMENTS_JSON, "")
        if (raw.isNotBlank()) {
            runCatching { BackupCodec.json.parseToJsonElement(raw) }.getOrNull()
        } else {
            null
        }
    }

    suspend fun exportBackup(overrideTimestamp: Long? = null): BackupV2 = withContext(Dispatchers.IO) {
        val settings = loadSettings()
        val ts = overrideTimestamp ?: settings.lastModifiedTimestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
        val rawSalaryPayments = getSettingValue(KEY_SALARY_PAYMENTS_JSON, "")
        val parsedSalaryPayments = if (rawSalaryPayments.isNotBlank()) {
            runCatching { BackupCodec.json.parseToJsonElement(rawSalaryPayments) }.getOrNull()
        } else {
            null
        }
        BackupV2(
            version = settings.backupVersion.coerceAtLeast(2),
            timestamp = ts,
            companyName = settings.companyName,
            responsiblePerson = settings.responsiblePerson,
            workers = loadWorkers(),
            attendance = loadAllAttendance(),
            advances = loadAdvances(),
            rateHistory = loadRateHistory(),
            salaryPayments = parsedSalaryPayments
        )
    }

    /**
     * Replaces all business data with the given BackupV2 inside a single SQLite transaction.
     * Preserves Drive configuration settings.
     */
    suspend fun replaceAllFromBackup(backup: BackupV2) = withContext(Dispatchers.IO) {
        database.transaction {
            q.deleteAllAttendance()
            q.deleteAllAdvances()
            q.deleteAllRates()
            q.deleteAllWorkers()

            setSettingValue(KEY_BACKUP_VERSION, backup.version.coerceAtLeast(2).toString())
            setSettingValue(KEY_COMPANY_NAME, backup.companyName)
            setSettingValue(KEY_RESPONSIBLE_PERSON, backup.responsiblePerson)
            setSettingValue(KEY_LAST_MODIFIED, backup.timestamp.toString())
            setSettingValue(
                KEY_SALARY_PAYMENTS_JSON,
                backup.salaryPayments?.let { BackupCodec.json.encodeToString(JsonElement.serializer(), it) } ?: ""
            )

            backup.workers.forEach { w ->
                q.upsertWorker(
                    id = w.id,
                    order_index = w.orderIndex.toLong(),
                    full_name = w.fullName,
                    position = w.position,
                    hourly_rate = w.hourlyRate,
                    phone = w.phone,
                    has_sep = if (w.hasSep) 1L else 0L,
                    sep_details = w.sepDetails,
                    shoe_size = w.shoeSize,
                    jacket_size = w.jacketSize,
                    pants_size = w.pantsSize,
                    birth_year = w.birthYear?.toLong(),
                    is_active = if (w.isActive) 1L else 0L,
                    notes = w.notes
                )
            }

            backup.attendance.forEach { a ->
                q.upsertAttendance(
                    worker_id = a.workerId,
                    year = a.year.toLong(),
                    month = a.month.toLong(),
                    day = a.day.toLong(),
                    hours = a.hours,
                    status = a.status
                )
            }

            backup.advances.forEach { adv ->
                q.upsertAdvance(
                    id = adv.id,
                    worker_id = adv.workerId,
                    worker_name = adv.workerName,
                    date = adv.date,
                    amount = adv.amount,
                    currency = adv.currency,
                    comment = adv.comment,
                    payment_method = adv.paymentMethod
                )
            }

            backup.rateHistory.forEach { r ->
                q.upsertRate(
                    id = r.id,
                    worker_id = r.workerId,
                    rate = r.rate,
                    effective_from = r.effectiveFrom,
                    note = r.note
                )
            }
        }
    }

    companion object {
        private const val KEY_COMPANY_NAME = "company_name"
        private const val KEY_RESPONSIBLE_PERSON = "responsible_person"
        private const val KEY_BACKUP_VERSION = "backup_version"
        private const val KEY_LAST_MODIFIED = "last_modified_timestamp"
        private const val KEY_DRIVE_FILE_ID = "drive_file_id"
        private const val KEY_DRIVE_FILE_NAME = "drive_file_name"
        private const val KEY_DRIVE_FOLDER_NAME = "drive_folder_name"
        private const val KEY_LAST_SYNC_TS = "last_sync_timestamp"
        private const val KEY_LAST_SYNC_DIR = "last_sync_direction"
        private const val KEY_SALARY_PAYMENTS_JSON = "salary_payments_json"

        const val DEFAULT_DRIVE_FOLDER_NAME = "DreamHaus - Учёт Рабочих"
        const val DEFAULT_DRIVE_FILE_NAME = "dreamhaus_backup.json"
    }
}
