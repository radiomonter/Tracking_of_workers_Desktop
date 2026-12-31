package com.dreamhaus.tracking.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dreamhaus.tracking.data.AppPaths
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.excel.ExcelManager
import com.dreamhaus.tracking.ui.AppColors
import com.dreamhaus.tracking.ui.AppState
import com.dreamhaus.tracking.ui.FileDialogs
import com.dreamhaus.tracking.ui.ScreenHeader
import com.dreamhaus.tracking.ui.SectionCard
import com.dreamhaus.tracking.ui.StatBadge
import com.dreamhaus.tracking.ui.StatusPill

@Composable
fun SyncAndSettingsScreen(state: AppState) {
    val s = state.settings
    val stats = state.currentStats

    var companyName by remember { mutableStateOf(s.companyName) }
    var responsiblePerson by remember { mutableStateOf(s.responsiblePerson) }
    var driveFolderName by remember { mutableStateOf(s.driveFolderName) }
    var driveFileName by remember { mutableStateOf(s.driveFileName) }

    LaunchedEffect(s.companyName, s.responsiblePerson, s.driveFolderName, s.driveFileName) {
        companyName = s.companyName
        responsiblePerson = s.responsiblePerson
        driveFolderName = s.driveFolderName
        driveFileName = s.driveFileName
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeader(
            title = "Google Диск, бэкап и настройки",
            subtitle = "Локальная база SQLite + синхронизация дампа JSON v2 через Google Drive API v3"
        )

        // Stats row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatBadge("Сотрудники", stats.workersCount.toString(), AppColors.Primary, Modifier.weight(1f))
            StatBadge("Архивные ID", stats.archivedWorkerIdsCount.toString(), AppColors.TextSecondary, Modifier.weight(1f))
            StatBadge("Отметки табеля", stats.attendanceCount.toString(), AppColors.Accent, Modifier.weight(1f))
            StatBadge("Авансы", stats.advancesCount.toString(), AppColors.Warning, Modifier.weight(1f))
            StatBadge("Записи ставок", stats.rateHistoryCount.toString(), AppColors.Success, Modifier.weight(1f))
        }

        // Google Drive Sync Card
        SectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Синхронизация с Google Диском", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    StatusPill(
                        text = when {
                            !state.hasCredentialsFile -> "Нужен credentials.json"
                            state.driveAccountLabel == null -> "Не подключён"
                            else -> "Подключён"
                        },
                        bg = when {
                            !state.hasCredentialsFile -> AppColors.DayOffBg
                            state.driveAccountLabel == null -> AppColors.EmptyMarkerBg
                            else -> AppColors.HoursCellBg
                        },
                        fg = when {
                            !state.hasCredentialsFile -> AppColors.DayOffText
                            state.driveAccountLabel == null -> AppColors.TextSecondary
                            else -> AppColors.HoursCellText
                        }
                    )
                }

                if (state.driveAccountLabel != null) {
                    Text(
                        text = "Аккаунт: ${state.driveAccountLabel}",
                        fontSize = 13.sp,
                        color = AppColors.TextPrimary
                    )
                }

                Text(
                    text = "Файл в облаке перезаписывается по своему fileId (без создания дубликатов). " +
                        "Для совместимости с Android-приложением используйте credentials.json (Desktop app) из того же проекта Google Cloud.",
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = {
                            FileDialogs.openJsonFile("Выберите Google OAuth credentials.json")?.let {
                                state.importGoogleCredentials(it)
                            }
                        }
                    ) {
                        Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.hasCredentialsFile) "Обновить credentials.json" else "Выбрать credentials.json")
                    }

                    if (state.driveAccountLabel == null) {
                        Button(
                            enabled = !state.isBusy && state.hasCredentialsFile,
                            onClick = { state.signInGoogleDrive() }
                        ) {
                            Text("Войти в Google")
                        }
                    } else {
                        OutlinedButton(
                            enabled = !state.isBusy,
                            onClick = { state.signOutGoogleDrive() }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Выйти")
                        }
                    }
                }

                HorizontalDivider(color = AppColors.Border)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = !state.isBusy && state.driveAccountLabel != null,
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent),
                        onClick = { state.performTwoWaySync() }
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Двусторонняя синхронизация")
                    }

                    OutlinedButton(
                        enabled = !state.isBusy && state.driveAccountLabel != null,
                        onClick = { state.uploadToDriveWithConflictCheck() }
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Выгрузить")
                    }

                    OutlinedButton(
                        enabled = !state.isBusy && state.driveAccountLabel != null,
                        onClick = { state.downloadFromDrive() }
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Загрузить")
                    }

                    OutlinedButton(
                        enabled = !state.isBusy && state.driveAccountLabel != null,
                        onClick = { state.checkRemoteDriveBackup() }
                    ) {
                        Text("Проверить")
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Локальное изменение: ${DateUtils.formatTimestamp(s.lastModifiedTimestamp)}",
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                    Text(
                        text = "Последняя синхронизация: ${DateUtils.formatTimestamp(s.lastSyncTimestamp)}" +
                            if (s.lastSyncDirection.isNotBlank()) {
                                val dirLabel = when (s.lastSyncDirection) {
                                    "UPLOAD" -> "отправка"
                                    "DOWNLOAD" -> "загрузка"
                                    "TWO_WAY" -> "двусторонняя"
                                    else -> s.lastSyncDirection
                                }
                                " ($dirLabel)"
                            } else "",
                        fontSize = 12.sp,
                        color = AppColors.TextSecondary
                    )
                    state.lastCheckedRemoteInfo?.let { remote ->
                        val ts = remote.backupTimestamp ?: remote.modifiedTimeMs
                        Text(
                            text = "На Диске: «${remote.fileName}» (id: ${remote.fileId}), дата дампа: ${DateUtils.formatTimestamp(ts)}",
                            fontSize = 12.sp,
                            color = AppColors.Primary
                        )
                    }
                }
            }
        }

        // Excel (.xlsx) Export / Import & Google Drive Card
        SectionCard(modifier = Modifier.fillMaxWidth()) {
            val tsName = ExcelManager.timesheetFileName(state.selectedMonth)
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Excel-отчёты (.xlsx): локально и на Google Диске", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Файлы: $tsName, ${ExcelManager.WORKERS_REGISTRY_FILE_NAME}, ${ExcelManager.ACCOUNTING_FILE_NAME}. " +
                        "Перед любым импортом создаётся страховочный снапшот БД.",
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = !state.isBusy && state.driveAccountLabel != null,
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Primary),
                        onClick = { state.uploadAllExcelToDrive() }
                    ) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Выгрузить 3 Excel на Диск")
                    }
                    OutlinedButton(
                        enabled = !state.isBusy && state.driveAccountLabel != null,
                        onClick = { state.importAllExcelFromDriveToDb() }
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Импорт Excel (Диск → БД)")
                    }
                    OutlinedButton(
                        enabled = !state.isBusy && state.driveAccountLabel != null,
                        onClick = {
                            FileDialogs.chooseFolder("Куда сохранить Excel-файлы с Google Диска?")?.let {
                                state.downloadAllExcelFromDriveToFolder(it)
                            }
                        }
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Скачать с Диска в папку")
                    }
                }

                HorizontalDivider(color = AppColors.Border)

                ExcelRow(
                    title = tsName,
                    onExport = { FileDialogs.saveExcelFile(tsName)?.let { state.exportTimesheetExcelLocal(it) } },
                    onImport = { FileDialogs.openExcelFile("Выберите $tsName")?.let { state.importTimesheetExcelLocal(it) } },
                    enabled = !state.isBusy
                )
                ExcelRow(
                    title = ExcelManager.WORKERS_REGISTRY_FILE_NAME,
                    onExport = { FileDialogs.saveExcelFile(ExcelManager.WORKERS_REGISTRY_FILE_NAME)?.let { state.exportWorkersRegistryExcelLocal(it) } },
                    onImport = { FileDialogs.openExcelFile("Выберите ${ExcelManager.WORKERS_REGISTRY_FILE_NAME}")?.let { state.importWorkersRegistryExcelLocal(it) } },
                    enabled = !state.isBusy
                )
                ExcelRow(
                    title = ExcelManager.ACCOUNTING_FILE_NAME,
                    onExport = { FileDialogs.saveExcelFile(ExcelManager.ACCOUNTING_FILE_NAME)?.let { state.exportAccountingExcelLocal(it) } },
                    onImport = { FileDialogs.openExcelFile("Выберите ${ExcelManager.ACCOUNTING_FILE_NAME}")?.let { state.importAccountingExcelLocal(it) } },
                    enabled = !state.isBusy
                )
            }
        }

        // Local JSON v2 Import/Export Card
        SectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Локальный импорт / экспорт JSON v2", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "Перед импортом автоматически создаётся страховочная копия текущей БД в папке snapshots.",
                    fontSize = 12.sp,
                    color = AppColors.TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !state.isBusy,
                        onClick = {
                            FileDialogs.openJsonFile()?.let { state.importLocalJson(it) }
                        }
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Импортировать JSON v2")
                    }
                    OutlinedButton(
                        enabled = !state.isBusy,
                        onClick = {
                            val defaultName = s.driveFileName.ifBlank { "dreamhaus_backup.json" }
                            FileDialogs.saveJsonFile(defaultName)?.let { state.exportLocalJson(it) }
                        }
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Экспортировать JSON v2")
                    }
                    OutlinedButton(onClick = { FileDialogs.openFolder(AppPaths.appDataDir) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Открыть папку данных")
                    }
                }
                Text(
                    text = "Локальная БД SQLite: ${AppPaths.databaseFile.absolutePath}",
                    fontSize = 11.sp,
                    color = AppColors.TextSecondary
                )
            }
        }

        // Settings Card
        SectionCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Параметры компании и файла дампа", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = companyName,
                        onValueChange = { companyName = it },
                        label = { Text("Название компании") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = responsiblePerson,
                        onValueChange = { responsiblePerson = it },
                        label = { Text("Ответственный") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = driveFolderName,
                        onValueChange = { driveFolderName = it },
                        label = { Text("Папка на Google Диске (пусто = корень)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = driveFileName,
                        onValueChange = { driveFileName = it },
                        label = { Text("Имя файла дампа") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    Button(
                        enabled = !state.isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = AppColors.Accent),
                        onClick = {
                            state.saveSettings(companyName, responsiblePerson, driveFolderName, driveFileName)
                        }
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Сохранить настройки")
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ExcelRow(
    title: String,
    enabled: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = AppColors.TextPrimary)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = enabled, onClick = onExport) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Выгрузить", fontSize = 12.sp)
            }
            OutlinedButton(enabled = enabled, onClick = onImport) {
                Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Загрузить", fontSize = 12.sp)
            }
        }
    }
}
