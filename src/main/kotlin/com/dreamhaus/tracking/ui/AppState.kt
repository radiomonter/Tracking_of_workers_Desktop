package com.dreamhaus.tracking.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.dreamhaus.tracking.data.AppPaths
import com.dreamhaus.tracking.data.BackupCodec
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.data.PayrollCalculator
import com.dreamhaus.tracking.data.TrackingRepository
import com.dreamhaus.tracking.drive.DriveRemoteInfo
import com.dreamhaus.tracking.drive.GoogleDriveService
import com.dreamhaus.tracking.excel.ExcelManager
import com.dreamhaus.tracking.model.Advance
import com.dreamhaus.tracking.model.AppSettings
import com.dreamhaus.tracking.model.AttendanceEntry
import com.dreamhaus.tracking.model.BackupStats
import com.dreamhaus.tracking.model.RateHistoryEntry
import com.dreamhaus.tracking.model.Worker
import com.dreamhaus.tracking.model.WorkerDisplay
import com.dreamhaus.tracking.model.WorkerMonthSummary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.YearMonth

enum class NavSection(val title: String) {
    TIMESHEET("Табель"),
    WORKERS("Сотрудники"),
    ADVANCES("Авансы"),
    RATES("Ставки"),
    SYNC("Диск и бэкап")
}

data class ConflictPrompt(
    val remoteInfo: DriveRemoteInfo,
    val localTimestamp: Long
)

class AppState(
    private val repository: TrackingRepository,
    private val driveService: GoogleDriveService,
    private val scope: CoroutineScope
) {
    var currentSection by mutableStateOf(NavSection.TIMESHEET)
    var selectedMonth by mutableStateOf(YearMonth.now())
    var includeArchivedWorkers by mutableStateOf(true)

    var settings by mutableStateOf(AppSettings())
        private set
    var workers by mutableStateOf<List<Worker>>(emptyList())
        private set
    var attendance by mutableStateOf<List<AttendanceEntry>>(emptyList())
        private set
    var advances by mutableStateOf<List<Advance>>(emptyList())
        private set
    var rateHistory by mutableStateOf<List<RateHistoryEntry>>(emptyList())
        private set

    var isBusy by mutableStateOf(false)
        private set
    var statusMessage by mutableStateOf<String?>(null)
    var isStatusError by mutableStateOf(false)

    // Google Drive UI state
    var hasCredentialsFile by mutableStateOf(driveService.hasCredentialsFile())
        private set
    var driveAccountLabel by mutableStateOf<String?>(null)
        private set
    var lastCheckedRemoteInfo by mutableStateOf<DriveRemoteInfo?>(null)
        private set
    var pendingOverwriteConflict by mutableStateOf<ConflictPrompt?>(null)

    val displayWorkers: List<WorkerDisplay>
        get() = PayrollCalculator.buildDisplayWorkers(
            workers = workers,
            attendance = attendance,
            advances = advances,
            rateHistory = rateHistory,
            includeArchivedPlaceholders = includeArchivedWorkers
        )

    val allKnownWorkersForLookup: List<WorkerDisplay>
        get() = PayrollCalculator.buildDisplayWorkers(
            workers = workers,
            attendance = attendance,
            advances = advances,
            rateHistory = rateHistory,
            includeArchivedPlaceholders = true
        )

    val monthSummaries: List<WorkerMonthSummary>
        get() = PayrollCalculator.calculateMonthSummaries(
            yearMonth = selectedMonth,
            displayWorkers = displayWorkers,
            attendance = attendance,
            advances = advances,
            rateHistory = rateHistory
        )

    val archivedWorkerIdsCount: Int
        get() {
            val known = workers.map { it.id }.toSet()
            val refs = buildSet {
                attendance.forEach { add(it.workerId) }
                advances.forEach { add(it.workerId) }
                rateHistory.forEach { add(it.workerId) }
            }
            return (refs - known).size
        }

    val currentStats: BackupStats
        get() = BackupStats(
            version = settings.backupVersion,
            timestamp = settings.lastModifiedTimestamp,
            companyName = settings.companyName,
            workersCount = workers.size,
            attendanceCount = attendance.size,
            advancesCount = advances.size,
            rateHistoryCount = rateHistory.size,
            archivedWorkerIdsCount = archivedWorkerIdsCount
        )

    fun initialize() {
        scope.launch {
            reloadAllFromDb()
            hasCredentialsFile = driveService.hasCredentialsFile()
            if (hasCredentialsFile && driveService.hasStoredToken()) {
                driveAccountLabel = driveService.getConnectedAccountLabel()
            }
        }
    }

    private fun showInfo(msg: String) {
        statusMessage = msg
        isStatusError = false
    }

    private fun showError(msg: String) {
        statusMessage = msg
        isStatusError = true
    }

    fun clearStatus() {
        statusMessage = null
    }

    private suspend fun reloadAllFromDb() {
        settings = repository.loadSettings()
        workers = repository.loadWorkers()
        attendance = repository.loadAllAttendance()
        advances = repository.loadAdvances()
        rateHistory = repository.loadRateHistory()
    }

    private fun runAction(onErrorPrefix: String, block: suspend () -> Unit) {
        if (isBusy) return
        scope.launch {
            isBusy = true
            try {
                block()
            } catch (e: Throwable) {
                showError("$onErrorPrefix: ${e.message ?: e::class.simpleName}")
            } finally {
                isBusy = false
            }
        }
    }

    fun saveWorker(worker: Worker) {
        runAction("Ошибка сохранения сотрудника") {
            repository.saveWorker(worker)
            reloadAllFromDb()
            showInfo("Сотрудник «${worker.fullName}» сохранён")
        }
    }

    fun deleteWorker(worker: Worker) {
        runAction("Ошибка удаления сотрудника") {
            repository.deleteWorker(worker.id)
            reloadAllFromDb()
            showInfo("Сотрудник «${worker.fullName}» удалён из списка (история сохранена)")
        }
    }

    fun setAttendanceCell(workerId: Long, year: Int, month: Int, day: Int, hours: Double?, status: String?) {
        runAction("Ошибка сохранения табеля") {
            repository.setAttendance(
                AttendanceEntry(
                    workerId = workerId,
                    year = year,
                    month = month,
                    day = day,
                    hours = hours,
                    status = status
                )
            )
            reloadAllFromDb()
        }
    }

    fun saveAdvance(advance: Advance) {
        runAction("Ошибка сохранения аванса") {
            repository.saveAdvance(advance)
            reloadAllFromDb()
            showInfo("Аванс на ${DateUtils.formatMoney(advance.amount, advance.currency)} сохранён")
        }
    }

    fun deleteAdvance(advance: Advance) {
        runAction("Ошибка удаления аванса") {
            repository.deleteAdvance(advance.id)
            reloadAllFromDb()
            showInfo("Аванс удалён")
        }
    }

    fun saveRate(entry: RateHistoryEntry, updateWorkerCurrentRate: Boolean) {
        runAction("Ошибка сохранения ставки") {
            repository.saveRate(entry, updateWorkerCurrentRate)
            reloadAllFromDb()
            showInfo("Ставка с ${entry.effectiveFrom} сохранена")
        }
    }

    fun deleteRate(entry: RateHistoryEntry) {
        runAction("Ошибка удаления ставки") {
            repository.deleteRate(entry.id)
            reloadAllFromDb()
            showInfo("Запись ставки удалена")
        }
    }

    fun saveSettings(companyName: String, responsiblePerson: String, driveFolderName: String, driveFileName: String) {
        runAction("Ошибка сохранения настроек") {
            val updated = settings.copy(
                companyName = companyName.trim().ifBlank { "DreamHaus" },
                responsiblePerson = responsiblePerson.trim(),
                driveFolderName = driveFolderName.trim(),
                driveFileName = driveFileName.trim().ifBlank { TrackingRepository.DEFAULT_DRIVE_FILE_NAME }
            )
            repository.saveSettings(updated, touchModified = true)
            reloadAllFromDb()
            showInfo("Настройки сохранены")
        }
    }

    fun importLocalJson(file: File) {
        runAction("Ошибка импорта JSON") {
            createLocalSafetySnapshot("before_import")
            val backup = withContext(Dispatchers.IO) { BackupCodec.decodeFile(file) }
            repository.replaceAllFromBackup(backup)
            reloadAllFromDb()
            val stats = BackupCodec.stats(backup)
            // Switch timesheet to latest month present in imported attendance if any
            backup.attendance
                .maxByOrNull { it.year * 100 + it.month }
                ?.let { selectedMonth = YearMonth.of(it.year, it.month) }
            showInfo(
                "Импортировано: ${stats.workersCount} сотр., ${stats.attendanceCount} отм., " +
                    "${stats.advancesCount} авансов, ${stats.rateHistoryCount} ставок" +
                    if (stats.archivedWorkerIdsCount > 0) " (архивных ID: ${stats.archivedWorkerIdsCount})" else ""
            )
        }
    }

    fun exportLocalJson(targetFile: File) {
        runAction("Ошибка экспорта JSON") {
            val backup = repository.exportBackup()
            withContext(Dispatchers.IO) { BackupCodec.encodeToFile(backup, targetFile) }
            showInfo("Дамп JSON v2 сохранён: ${targetFile.absolutePath}")
        }
    }

    fun importGoogleCredentials(file: File) {
        runAction("Ошибка загрузки credentials.json") {
            driveService.importCredentialsFile(file)
            hasCredentialsFile = driveService.hasCredentialsFile()
            driveAccountLabel = null
            showInfo("Файл credentials.json установлен. Теперь можно войти в Google.")
        }
    }

    fun signInGoogleDrive() {
        runAction("Ошибка входа в Google") {
            val account = driveService.signIn()
            driveAccountLabel = account
            hasCredentialsFile = driveService.hasCredentialsFile()
            showInfo("Google Диск подключён: $account")
        }
    }

    fun signOutGoogleDrive() {
        runAction("Ошибка выхода из Google") {
            driveService.signOut()
            driveAccountLabel = null
            lastCheckedRemoteInfo = null
            showInfo("Токен Google Диска удалён")
        }
    }

    fun checkRemoteDriveBackup() {
        runAction("Ошибка проверки Google Диска") {
            val info = driveService.findRemoteBackup(
                knownFileId = settings.driveFileId,
                folderName = settings.driveFolderName,
                fileName = settings.driveFileName,
                readBackupTimestamp = true
            )
            lastCheckedRemoteInfo = info
            if (info == null) {
                showInfo("Файл «${settings.driveFileName}» на Google Диске пока не создан")
            } else {
                val tsText = info.backupTimestamp?.let { DateUtils.formatTimestamp(it) }
                    ?: DateUtils.formatTimestamp(info.modifiedTimeMs)
                showInfo("Найден дамп «${info.fileName}» (дата: $tsText)")
            }
        }
    }

    fun performTwoWaySync() {
        runAction("Ошибка двусторонней синхронизации") {
            val remote = driveService.findRemoteBackup(
                knownFileId = settings.driveFileId,
                folderName = settings.driveFolderName,
                fileName = settings.driveFileName,
                readBackupTimestamp = true
            )
            lastCheckedRemoteInfo = remote

            val localTs = settings.lastModifiedTimestamp
            val remoteTs = remote?.backupTimestamp ?: 0L

            // 1. CLOUD -> DESKTOP if cloud backup is newer
            if (remote != null && remoteTs > localTs) {
                val downloaded = driveService.downloadBackup(
                    knownFileId = remote.fileId,
                    folderName = settings.driveFolderName,
                    fileName = settings.driveFileName
                )
                createLocalSafetySnapshot("before_two_way_sync")
                repository.replaceAllFromBackup(downloaded.backup)
                repository.markDriveSynced(
                    fileId = downloaded.info.fileId,
                    syncTimestamp = System.currentTimeMillis(),
                    direction = "TWO_WAY"
                )
                reloadAllFromDb()
                downloaded.backup.attendance
                    .maxByOrNull { it.year * 100 + it.month }
                    ?.let { selectedMonth = YearMonth.of(it.year, it.month) }
                lastCheckedRemoteInfo = downloaded.info
                showInfo(
                    "Данные обновлены с Google Диска: «${settings.driveFolderName}/${downloaded.info.fileName}»"
                )
                return@runAction
            }

            // 2. Already up to date?
            if (remote != null && remoteTs == localTs && localTs > 0L) {
                val nowSync = System.currentTimeMillis()
                repository.markDriveSynced(
                    fileId = remote.fileId,
                    syncTimestamp = nowSync,
                    direction = "TWO_WAY"
                )
                reloadAllFromDb()
                showInfo("Данные уже синхронизированы с Google Диском")
                return@runAction
            }

            // 3. DESKTOP -> CLOUD (create or overwrite dreamhaus_backup.json in the exact same folder)
            val uploadTs = if (localTs > 0L) localTs else System.currentTimeMillis()
            val backup = repository.exportBackup(overrideTimestamp = uploadTs)
            val result = driveService.uploadAndOverwrite(
                backup = backup,
                knownFileId = remote?.fileId ?: settings.driveFileId,
                folderName = settings.driveFolderName,
                fileName = settings.driveFileName
            )
            val nowSync = System.currentTimeMillis()
            repository.saveSettings(
                settings.copy(
                    lastModifiedTimestamp = uploadTs,
                    driveFileId = result.fileId,
                    lastSyncTimestamp = nowSync,
                    lastSyncDirection = "TWO_WAY"
                ),
                touchModified = false
            )
            reloadAllFromDb()
            lastCheckedRemoteInfo = DriveRemoteInfo(
                fileId = result.fileId,
                fileName = result.fileName,
                modifiedTimeMs = nowSync,
                sizeBytes = BackupCodec.encode(backup).toByteArray(Charsets.UTF_8).size.toLong(),
                backupTimestamp = uploadTs
            )
            showInfo(
                if (result.overwrittenExisting) {
                    "Двусторонняя синхронизация: «${result.fileName}» перезаписан в папке «${settings.driveFolderName}»"
                } else {
                    "Двусторонняя синхронизация: «${result.fileName}» загружен в папку «${settings.driveFolderName}»"
                }
            )
        }
    }

    fun uploadToDriveWithConflictCheck() {
        runAction("Ошибка отправки на Google Диск") {
            val remote = driveService.findRemoteBackup(
                knownFileId = settings.driveFileId,
                folderName = settings.driveFolderName,
                fileName = settings.driveFileName,
                readBackupTimestamp = true
            )
            lastCheckedRemoteInfo = remote
            val remoteTs = remote?.backupTimestamp ?: 0L
            val localTs = settings.lastModifiedTimestamp
            if (remote != null && remoteTs > localTs && localTs >= 0L) {
                pendingOverwriteConflict = ConflictPrompt(
                    remoteInfo = remote,
                    localTimestamp = localTs
                )
                return@runAction
            }
            performUploadToDriveInternal()
        }
    }

    fun confirmForceUploadToDrive() {
        pendingOverwriteConflict = null
        runAction("Ошибка перезаписи на Google Диске") {
            performUploadToDriveInternal()
        }
    }

    private suspend fun performUploadToDriveInternal() {
        val nowTs = System.currentTimeMillis()
        val backup = repository.exportBackup(overrideTimestamp = nowTs)
        val result = driveService.uploadAndOverwrite(
            backup = backup,
            knownFileId = settings.driveFileId,
            folderName = settings.driveFolderName,
            fileName = settings.driveFileName
        )
        repository.saveSettings(
            settings.copy(
                lastModifiedTimestamp = nowTs,
                driveFileId = result.fileId,
                lastSyncTimestamp = nowTs,
                lastSyncDirection = "UPLOAD"
            ),
            touchModified = false
        )
        reloadAllFromDb()
        lastCheckedRemoteInfo = DriveRemoteInfo(
            fileId = result.fileId,
            fileName = result.fileName,
            modifiedTimeMs = nowTs,
            sizeBytes = BackupCodec.encode(backup).toByteArray(Charsets.UTF_8).size.toLong(),
            backupTimestamp = nowTs
        )
        showInfo(
            if (result.overwrittenExisting) {
                "Дамп «${result.fileName}» перезаписан на Google Диске"
            } else {
                "Дамп «${result.fileName}» создан на Google Диске"
            }
        )
    }

    fun downloadFromDrive() {
        runAction("Ошибка загрузки с Google Диска") {
            val result = driveService.downloadBackup(
                knownFileId = settings.driveFileId,
                folderName = settings.driveFolderName,
                fileName = settings.driveFileName
            )
            createLocalSafetySnapshot("before_drive_pull")
            repository.replaceAllFromBackup(result.backup)
            repository.markDriveSynced(
                fileId = result.info.fileId,
                syncTimestamp = System.currentTimeMillis(),
                direction = "DOWNLOAD"
            )
            reloadAllFromDb()
            lastCheckedRemoteInfo = result.info
            result.backup.attendance
                .maxByOrNull { it.year * 100 + it.month }
                ?.let { selectedMonth = YearMonth.of(it.year, it.month) }
            val stats = BackupCodec.stats(result.backup)
        showInfo(
            "Загружено с Google Диска: ${stats.workersCount} сотр., ${stats.attendanceCount} отм., " +
                "${stats.advancesCount} авансов"
        )
        }
    }

    // =========================================================================
    // EXCEL (.xlsx) — LOCAL EXPORT / IMPORT & GOOGLE DRIVE UPLOAD / DOWNLOAD
    // =========================================================================

    fun uploadAdvancesExcelToDrive(
        fileName: String,
        advancesToExport: List<Advance>,
        periodLabel: String,
        workerLabel: String
    ) {
        runAction("Ошибка выгрузки авансов на Google Диск") {
            val folder = settings.driveFolderName
            val bytes = withContext(Dispatchers.IO) {
                ExcelManager.exportAdvancesBytes(
                    advances = advancesToExport,
                    workers = workers,
                    companyName = settings.companyName,
                    responsiblePerson = settings.responsiblePerson,
                    periodLabel = periodLabel,
                    workerLabel = workerLabel
                )
            }
            val uploaded = driveService.uploadOrUpdateBinaryFile(
                folderName = folder,
                fileName = fileName,
                mimeType = ExcelManager.XLSX_MIME,
                bytes = bytes
            )
            showInfo("Авансы выгружены на Google Диск: «$folder/${uploaded.name}» (${advancesToExport.size} зап.)")
        }
    }

    fun exportAdvancesExcelLocal(
        targetFile: File,
        advancesToExport: List<Advance>,
        periodLabel: String,
        workerLabel: String
    ) {
        runAction("Ошибка экспорта авансов в Excel") {
            val bytes = withContext(Dispatchers.IO) {
                ExcelManager.exportAdvancesBytes(
                    advances = advancesToExport,
                    workers = workers,
                    companyName = settings.companyName,
                    responsiblePerson = settings.responsiblePerson,
                    periodLabel = periodLabel,
                    workerLabel = workerLabel
                )
            }
            withContext(Dispatchers.IO) {
                targetFile.parentFile?.mkdirs()
                targetFile.writeBytes(bytes)
            }
            showInfo("Ведомость авансов сохранена: ${targetFile.absolutePath}")
        }
    }

    fun exportTimesheetWithSalaryExcelLocal(targetFile: File) {
        runAction("Ошибка экспорта табеля и расчёта в Excel") {
            val currentSummaries = monthSummaries
            val bytes = withContext(Dispatchers.IO) {
                ExcelManager.exportTimesheetWithSalaryBytes(
                    yearMonth = selectedMonth,
                    summaries = currentSummaries,
                    attendance = attendance,
                    companyName = settings.companyName,
                    responsiblePerson = settings.responsiblePerson,
                    includeArchived = includeArchivedWorkers
                )
            }
            withContext(Dispatchers.IO) {
                targetFile.parentFile?.mkdirs()
                targetFile.writeBytes(bytes)
            }
            showInfo("Табель и расчёт сохранены: ${targetFile.absolutePath}")
        }
    }

    fun exportTimesheetExcelLocal(targetFile: File) {
        runAction("Ошибка экспорта табеля Excel") {
            val bytes = withContext(Dispatchers.IO) {
                ExcelManager.exportTimesheetBytes(
                    yearMonth = selectedMonth,
                    workers = workers,
                    attendance = attendance,
                    companyName = settings.companyName,
                    responsiblePerson = settings.responsiblePerson
                )
            }
            withContext(Dispatchers.IO) {
                targetFile.parentFile?.mkdirs()
                targetFile.writeBytes(bytes)
            }
            showInfo("Табель сохранён: ${targetFile.absolutePath}")
        }
    }

    fun importTimesheetExcelLocal(file: File) {
        runAction("Ошибка импорта табеля Excel") {
            createLocalSafetySnapshot("before_excel_timesheet")
            val result = withContext(Dispatchers.IO) {
                ExcelManager.importTimesheetBytes(
                    bytes = file.readBytes(),
                    fileName = file.name,
                    existingWorkers = workers,
                    fallbackMonth = selectedMonth
                )
            }
            result.newWorkers.forEach { repository.saveWorker(it) }
            result.updatedEntries.forEach { repository.setAttendance(it) }
            reloadAllFromDb()
            selectedMonth = result.yearMonth
            showInfo(
                "Импорт ${file.name}: ${result.cellsImported} отметок" +
                    if (result.newWorkers.isNotEmpty()) ", новых сотр.: ${result.newWorkers.size}" else ""
            )
        }
    }

    fun exportWorkersRegistryExcelLocal(targetFile: File) {
        runAction("Ошибка экспорта реестра сотрудников") {
            val bytes = withContext(Dispatchers.IO) {
                ExcelManager.exportWorkersRegistryBytes(
                    workers = workers,
                    companyName = settings.companyName,
                    responsiblePerson = settings.responsiblePerson
                )
            }
            withContext(Dispatchers.IO) {
                targetFile.parentFile?.mkdirs()
                targetFile.writeBytes(bytes)
            }
            showInfo("Реестр сотрудников сохранён: ${targetFile.absolutePath}")
        }
    }

    fun importWorkersRegistryExcelLocal(file: File) {
        runAction("Ошибка импорта реестра сотрудников") {
            createLocalSafetySnapshot("before_excel_workers")
            val result = withContext(Dispatchers.IO) {
                ExcelManager.importWorkersRegistryBytes(
                    bytes = file.readBytes(),
                    existingWorkers = workers
                )
            }
            result.workersToSave.forEach { repository.saveWorker(it) }
            reloadAllFromDb()
            showInfo("Импорт ${file.name}: обновлено ${result.updatedCount}, добавлено ${result.createdCount}")
        }
    }

    fun exportAccountingExcelLocal(targetFile: File) {
        runAction("Ошибка экспорта бухгалтерии") {
            val salaryPayments = repository.loadSalaryPaymentsElement()
            val bytes = withContext(Dispatchers.IO) {
                ExcelManager.exportAccountingWorkbookBytes(
                    workers = workers,
                    attendance = attendance,
                    advances = advances,
                    rateHistory = rateHistory,
                    salaryPayments = salaryPayments,
                    companyName = settings.companyName,
                    responsiblePerson = settings.responsiblePerson
                )
            }
            withContext(Dispatchers.IO) {
                targetFile.parentFile?.mkdirs()
                targetFile.writeBytes(bytes)
            }
            showInfo("Бухгалтерия сохранена: ${targetFile.absolutePath}")
        }
    }

    fun importAccountingExcelLocal(file: File) {
        runAction("Ошибка импорта бухгалтерии") {
            createLocalSafetySnapshot("before_excel_accounting")
            val result = withContext(Dispatchers.IO) {
                ExcelManager.importAccountingWorkbookBytes(
                    bytes = file.readBytes(),
                    existingWorkers = workers,
                    existingAdvances = advances,
                    existingRates = rateHistory
                )
            }
            result.newAdvances.forEach { repository.saveAdvance(it) }
            result.newRates.forEach { repository.saveRate(it, updateWorkerCurrentRate = false) }
            reloadAllFromDb()
            showInfo(
                "Импорт ${file.name}: авансов +${result.newAdvances.size}, ставок +${result.newRates.size}" +
                    if (result.skippedDuplicates > 0) " (пропущено дублей: ${result.skippedDuplicates})" else ""
            )
        }
    }

    fun uploadAllExcelToDrive() {
        runAction("Ошибка выгрузки Excel на Google Диск") {
            val folder = settings.driveFolderName
            val timesheetName = ExcelManager.timesheetFileName(selectedMonth)
            val salaryPayments = repository.loadSalaryPaymentsElement()

            val timesheetBytes = withContext(Dispatchers.IO) {
                ExcelManager.exportTimesheetBytes(selectedMonth, workers, attendance, settings.companyName, settings.responsiblePerson)
            }
            val registryBytes = withContext(Dispatchers.IO) {
                ExcelManager.exportWorkersRegistryBytes(workers, settings.companyName, settings.responsiblePerson)
            }
            val accountingBytes = withContext(Dispatchers.IO) {
                ExcelManager.exportAccountingWorkbookBytes(
                    workers, attendance, advances, rateHistory, salaryPayments,
                    settings.companyName, settings.responsiblePerson
                )
            }

            driveService.uploadOrUpdateBinaryFile(folder, timesheetName, ExcelManager.XLSX_MIME, timesheetBytes)
            driveService.uploadOrUpdateBinaryFile(folder, ExcelManager.WORKERS_REGISTRY_FILE_NAME, ExcelManager.XLSX_MIME, registryBytes)
            driveService.uploadOrUpdateBinaryFile(folder, ExcelManager.ACCOUNTING_FILE_NAME, ExcelManager.XLSX_MIME, accountingBytes)

            showInfo("Выгружено 3 Excel-файла в «$folder»: $timesheetName, ${ExcelManager.WORKERS_REGISTRY_FILE_NAME}, ${ExcelManager.ACCOUNTING_FILE_NAME}")
        }
    }

    fun downloadAllExcelFromDriveToFolder(targetFolder: File) {
        runAction("Ошибка скачивания Excel с Google Диска") {
            val folder = settings.driveFolderName
            val timesheetName = ExcelManager.timesheetFileName(selectedMonth)
            val names = listOf(timesheetName, ExcelManager.WORKERS_REGISTRY_FILE_NAME, ExcelManager.ACCOUNTING_FILE_NAME)
            val saved = mutableListOf<String>()
            val missing = mutableListOf<String>()

            if (!targetFolder.exists()) targetFolder.mkdirs()

            for (name in names) {
                val bytes = runCatching { driveService.downloadBinaryFile(folder, name) }.getOrNull()
                if (bytes != null) {
                    withContext(Dispatchers.IO) { File(targetFolder, name).writeBytes(bytes) }
                    saved.add(name)
                } else {
                    missing.add(name)
                }
            }

            if (saved.isEmpty()) {
                showError("Файлы Excel не найдены в папке «$folder» на Google Диске")
            } else {
                showInfo(
                    "Скачано в ${targetFolder.absolutePath}: ${saved.joinToString(", ")}" +
                        if (missing.isNotEmpty()) " (не найдены: ${missing.joinToString(", ")})" else ""
                )
            }
        }
    }

    fun importAllExcelFromDriveToDb() {
        runAction("Ошибка импорта Excel с Google Диска") {
            val folder = settings.driveFolderName
            val timesheetName = ExcelManager.timesheetFileName(selectedMonth)
            createLocalSafetySnapshot("before_drive_excel_import")

            val summaryParts = mutableListOf<String>()

            // 1. Workers registry first so newly added workers match by name
            val registryBytes = runCatching {
                driveService.downloadBinaryFile(folder, ExcelManager.WORKERS_REGISTRY_FILE_NAME)
            }.getOrNull()
            if (registryBytes != null) {
                val res = withContext(Dispatchers.IO) {
                    ExcelManager.importWorkersRegistryBytes(registryBytes, workers)
                }
                res.workersToSave.forEach { repository.saveWorker(it) }
                reloadAllFromDb()
                summaryParts.add("реестр: +${res.createdCount}/обн.${res.updatedCount}")
            }

            // 2. Timesheet for selected month
            val timesheetBytes = runCatching {
                driveService.downloadBinaryFile(folder, timesheetName)
            }.getOrNull()
            if (timesheetBytes != null) {
                val res = withContext(Dispatchers.IO) {
                    ExcelManager.importTimesheetBytes(timesheetBytes, timesheetName, workers, selectedMonth)
                }
                res.newWorkers.forEach { repository.saveWorker(it) }
                res.updatedEntries.forEach { repository.setAttendance(it) }
                reloadAllFromDb()
                summaryParts.add("табель: ${res.cellsImported} отм.")
            }

            // 3. Accounting (advances + rates)
            val accountingBytes = runCatching {
                driveService.downloadBinaryFile(folder, ExcelManager.ACCOUNTING_FILE_NAME)
            }.getOrNull()
            if (accountingBytes != null) {
                val res = withContext(Dispatchers.IO) {
                    ExcelManager.importAccountingWorkbookBytes(accountingBytes, workers, advances, rateHistory)
                }
                res.newAdvances.forEach { repository.saveAdvance(it) }
                res.newRates.forEach { repository.saveRate(it, updateWorkerCurrentRate = false) }
                reloadAllFromDb()
                summaryParts.add("бухг.: +${res.newAdvances.size} ав., +${res.newRates.size} ст.")
            }

            if (summaryParts.isEmpty()) {
                showError("В папке «$folder» не найдены файлы Excel ($timesheetName, ${ExcelManager.WORKERS_REGISTRY_FILE_NAME}, ${ExcelManager.ACCOUNTING_FILE_NAME})")
            } else {
                showInfo("Импорт Excel с Google Диска завершён: ${summaryParts.joinToString("; ")}")
            }
        }
    }

    private suspend fun createLocalSafetySnapshot(prefix: String) {
        withContext(Dispatchers.IO) {
            if (workers.isEmpty() && attendance.isEmpty() && advances.isEmpty() && rateHistory.isEmpty()) {
                return@withContext
            }
            val snapshot = repository.exportBackup()
            val file = File(AppPaths.localSnapshotsDir, "${prefix}_${System.currentTimeMillis()}.json")
            BackupCodec.encodeToFile(snapshot, file)
            // Keep only the latest 10 safety snapshots
            val files = AppPaths.localSnapshotsDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
            files.drop(10).forEach { it.delete() }
        }
    }
}
