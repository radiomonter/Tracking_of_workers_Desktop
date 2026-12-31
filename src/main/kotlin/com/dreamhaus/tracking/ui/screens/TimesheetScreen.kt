package com.dreamhaus.tracking.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.excel.ExcelManager
import com.dreamhaus.tracking.model.AttendanceEntry
import com.dreamhaus.tracking.model.AttendanceStatus
import com.dreamhaus.tracking.model.WorkerDisplay
import com.dreamhaus.tracking.ui.AppColors
import com.dreamhaus.tracking.ui.AppState
import com.dreamhaus.tracking.ui.FileDialogs
import com.dreamhaus.tracking.ui.ScreenHeader
import com.dreamhaus.tracking.ui.SectionCard
import com.dreamhaus.tracking.ui.StatBadge
import java.time.LocalDate

private data class CellEditTarget(
    val worker: WorkerDisplay,
    val day: Int,
    val existing: AttendanceEntry?
)

@Composable
fun TimesheetScreen(state: AppState) {
    val month = state.selectedMonth
    val daysInMonth = month.lengthOfMonth()
    val summaries = state.monthSummaries
    val attendanceMap = remember(state.attendance, month) {
        state.attendance
            .filter { it.year == month.year && it.month == month.monthValue }
            .associateBy { it.workerId to it.day }
    }

    var editingCell by remember { mutableStateOf<CellEditTarget?>(null) }

    val totalHoursAll = summaries.sumOf { it.totalHours }
    val totalEarnedAll = summaries.sumOf { it.earnedAmount }
    val totalAdvancesAll = summaries.sumOf { it.advancesAmount }
    val totalNetAll = summaries.sumOf { it.netAmount }

    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    Column(modifier = Modifier.fillMaxSize().padding(20.dp)) {
        ScreenHeader(
            title = "Табель и расчёт зарплаты",
            subtitle = "Нажмите на ячейку дня, чтобы указать часы, выходной (В) или больничный (Б)",
            actions = {
                if (state.archivedWorkerIdsCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Checkbox(
                            checked = state.includeArchivedWorkers,
                            onCheckedChange = { state.includeArchivedWorkers = it }
                        )
                        Text(
                            text = "Архив (${state.archivedWorkerIdsCount})",
                            fontSize = 13.sp,
                            color = AppColors.TextSecondary
                        )
                    }
                }
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = {
                        val defaultName = ExcelManager.timesheetSalaryFileName(month)
                        FileDialogs.saveExcelFile(defaultName, "Сохранить табель и расчёт в Excel")?.let {
                            state.exportTimesheetWithSalaryExcelLocal(it)
                        }
                    }
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Excel", fontSize = 13.sp)
                }
                OutlinedButton(
                    enabled = !state.isBusy,
                    onClick = {
                        FileDialogs.openExcelFile("Импорт табеля из Excel (.xlsx)")?.let {
                            state.importTimesheetExcelLocal(it)
                        }
                    }
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Импорт", fontSize = 13.sp)
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = AppColors.Surface,
                    modifier = Modifier.border(1.dp, AppColors.Border, RoundedCornerShape(8.dp))
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { state.selectedMonth = month.minusMonths(1) }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Предыдущий месяц")
                        }
                        Text(
                            text = DateUtils.formatMonthTitle(month),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            modifier = Modifier.width(132.dp),
                            textAlign = TextAlign.Center
                        )
                        IconButton(onClick = { state.selectedMonth = month.plusMonths(1) }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Следующий месяц")
                        }
                    }
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatBadge("Всего часов", DateUtils.formatHours(totalHoursAll), AppColors.Primary, Modifier.weight(1f))
            StatBadge("Начислено", DateUtils.formatMoney(totalEarnedAll), AppColors.Accent, Modifier.weight(1f))
            StatBadge("Авансы", DateUtils.formatMoney(totalAdvancesAll), AppColors.Warning, Modifier.weight(1f))
            StatBadge(
                "К выплате",
                DateUtils.formatMoney(totalNetAll),
                if (totalNetAll >= 0) AppColors.Success else AppColors.Danger,
                Modifier.weight(1f)
            )
        }

        if (summaries.isEmpty()) {
            SectionCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "В базе пока нет сотрудников",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.TextPrimary
                    )
                    Text(
                        text = "Импортируйте существующий JSON v2 дамп или добавьте сотрудников вручную в разделе «Сотрудники».",
                        fontSize = 13.sp,
                        color = AppColors.TextSecondary,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = {
                            FileDialogs.openJsonFile()?.let { state.importLocalJson(it) }
                        }
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Импортировать JSON v2")
                    }
                }
            }
            return@Column
        }

        val nameColWidth = 205.dp
        val dayColWidth = 36.dp
        val hoursColWidth = 64.dp
        val moneyColWidth = 96.dp

        SectionCard(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().horizontalScroll(hScroll)) {
                // Header Row
                Row(
                    modifier = Modifier
                        .background(Color(0xFFF0F4F8))
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.width(nameColWidth).padding(horizontal = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text("Сотрудник", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = AppColors.TextPrimary)
                    }
                    for (day in 1..daysInMonth) {
                        val date = LocalDate.of(month.year, month.monthValue, day)
                        val weekend = DateUtils.isWeekend(date)
                        Column(
                            modifier = Modifier
                                .width(dayColWidth)
                                .background(if (weekend) Color(0xFFE3E8EF) else Color.Transparent)
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = day.toString(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (weekend) AppColors.Danger else AppColors.TextPrimary
                            )
                            Text(
                                text = DateUtils.shortDayOfWeek(date),
                                fontSize = 9.sp,
                                color = if (weekend) AppColors.Danger else AppColors.TextSecondary
                            )
                        }
                    }
                    HeaderCell("Часы", hoursColWidth)
                    HeaderCell("Начисл.", moneyColWidth)
                    HeaderCell("Аванс", moneyColWidth)
                    HeaderCell("К выпл.", moneyColWidth)
                }

                HorizontalDivider(color = AppColors.Border)

                // Worker rows
                Column(modifier = Modifier.weight(1f).verticalScroll(vScroll)) {
                    summaries.forEachIndexed { idx, summary ->
                        val rowBg = when {
                            summary.worker.isArchivedPlaceholder -> Color(0xFFFAFBFD)
                            idx % 2 == 1 -> Color(0xFFFCFDFF)
                            else -> Color.White
                        }
                        Row(
                            modifier = Modifier
                                .background(rowBg)
                                .height(42.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.width(nameColWidth).padding(horizontal = 10.dp),
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = summary.worker.fullName,
                                    fontSize = 12.sp,
                                    fontWeight = if (summary.worker.isArchivedPlaceholder) FontWeight.Normal else FontWeight.Medium,
                                    color = if (summary.worker.isArchivedPlaceholder) AppColors.TextSecondary else AppColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${summary.worker.position} · ${DateUtils.formatHours(summary.worker.hourlyRate)} zł/ч",
                                    fontSize = 10.sp,
                                    color = AppColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            for (day in 1..daysInMonth) {
                                val date = LocalDate.of(month.year, month.monthValue, day)
                                val weekend = DateUtils.isWeekend(date)
                                val entry = attendanceMap[summary.worker.id to day]
                                val (bg, fg, label) = when {
                                    entry?.status == AttendanceStatus.ABSENT -> Triple(AppColors.AbsentBg, AppColors.AbsentText, "Н")
                                    entry?.status == AttendanceStatus.SICK -> Triple(AppColors.SickBg, AppColors.SickText, "Б")
                                    entry?.status == AttendanceStatus.VACATION -> Triple(AppColors.VacationBg, AppColors.VacationText, "О")
                                    entry?.status == AttendanceStatus.DAY_OFF -> Triple(AppColors.DayOffBg, AppColors.DayOffText, "В")
                                    entry?.hours != null && entry.hours > 0.0 -> Triple(
                                        AppColors.HoursCellBg,
                                        AppColors.HoursCellText,
                                        DateUtils.formatHours(entry.hours)
                                    )
                                    entry != null -> Triple(AppColors.EmptyMarkerBg, AppColors.TextSecondary, "·")
                                    weekend -> Triple(AppColors.WeekendBg, AppColors.TextSecondary, "")
                                    else -> Triple(Color.Transparent, AppColors.TextSecondary, "")
                                }

                                Box(
                                    modifier = Modifier
                                        .width(dayColWidth)
                                        .height(38.dp)
                                        .padding(1.dp)
                                        .background(bg, RoundedCornerShape(4.dp))
                                        .border(0.5.dp, Color(0xFFE5EAF0), RoundedCornerShape(4.dp))
                                        .clickable {
                                            editingCell = CellEditTarget(summary.worker, day, entry)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (label.isNotEmpty()) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = fg
                                        )
                                    }
                                }
                            }

                            SummaryCell(DateUtils.formatHours(summary.totalHours), hoursColWidth, AppColors.Primary, bold = true)
                            SummaryCell(DateUtils.formatMoney(summary.earnedAmount, ""), moneyColWidth, AppColors.TextPrimary)
                            SummaryCell(DateUtils.formatMoney(summary.advancesAmount, ""), moneyColWidth, AppColors.Warning)
                            SummaryCell(
                                DateUtils.formatMoney(summary.netAmount, ""),
                                moneyColWidth,
                                if (summary.netAmount >= 0) AppColors.Success else AppColors.Danger,
                                bold = true
                            )
                        }
                        HorizontalDivider(color = Color(0xFFEDF1F5))
                    }
                }

                // Totals Footer
                HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
                Row(
                    modifier = Modifier
                        .background(Color(0xFFF0F4F8))
                        .height(38.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.width(nameColWidth).padding(horizontal = 10.dp)) {
                        Text(
                            text = "Итого (${summaries.size} чел.)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppColors.TextPrimary
                        )
                    }
                    Spacer(Modifier.width(dayColWidth * daysInMonth))
                    SummaryCell(DateUtils.formatHours(totalHoursAll), hoursColWidth, AppColors.Primary, bold = true)
                    SummaryCell(DateUtils.formatMoney(totalEarnedAll, ""), moneyColWidth, AppColors.Accent, bold = true)
                    SummaryCell(DateUtils.formatMoney(totalAdvancesAll, ""), moneyColWidth, AppColors.Warning, bold = true)
                    SummaryCell(
                        DateUtils.formatMoney(totalNetAll, ""),
                        moneyColWidth,
                        if (totalNetAll >= 0) AppColors.Success else AppColors.Danger,
                        bold = true
                    )
                }
            }
        }
    }

    editingCell?.let { target ->
        AttendanceCellDialog(
            workerName = target.worker.fullName,
            dateLabel = DateUtils.formatRuDate(LocalDate.of(month.year, month.monthValue, target.day)),
            existing = target.existing,
            onSave = { hours, status ->
                state.setAttendanceCell(target.worker.id, month.year, month.monthValue, target.day, hours, status)
                editingCell = null
            },
            onDismiss = { editingCell = null }
        )
    }
}

@Composable
private fun HeaderCell(text: String, width: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier.width(width).padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun SummaryCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    color: Color,
    bold: Boolean = false
) {
    Box(
        modifier = Modifier.width(width).padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterEnd
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = color,
            maxLines = 1
        )
    }
}

@Composable
private fun AttendanceCellDialog(
    workerName: String,
    dateLabel: String,
    existing: AttendanceEntry?,
    onSave: (hours: Double?, status: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var hoursText by remember {
        mutableStateOf(existing?.hours?.let { DateUtils.formatHours(it) } ?: "")
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(workerName, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("Дата: $dateLabel", fontSize = 12.sp, color = AppColors.TextSecondary)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Быстрый выбор:", fontSize = 12.sp, color = AppColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(10.0, 8.0, 7.0, 5.0).forEach { h ->
                        OutlinedButton(
                            onClick = { onSave(h, null) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("${h.toInt()} ч", fontSize = 12.sp)
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onSave(null, AttendanceStatus.DAY_OFF) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Выходной (В)", fontSize = 12.sp, color = AppColors.DayOffText)
                    }
                    OutlinedButton(
                        onClick = { onSave(null, AttendanceStatus.SICK) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Больничный (Б)", fontSize = 12.sp, color = AppColors.SickText)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { onSave(null, AttendanceStatus.ABSENT) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Неявка (Н)", fontSize = 12.sp, color = AppColors.AbsentText)
                    }
                    OutlinedButton(
                        onClick = { onSave(null, AttendanceStatus.VACATION) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Отпуск (О)", fontSize = 12.sp, color = AppColors.VacationText)
                    }
                }
                OutlinedTextField(
                    value = hoursText,
                    onValueChange = {
                        hoursText = it
                        errorText = null
                    },
                    label = { Text("Другое количество часов") },
                    placeholder = { Text("Например: 9.5") },
                    singleLine = true,
                    isError = errorText != null,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorText != null) {
                    Text(errorText!!, color = AppColors.Danger, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = hoursText.trim()
                    if (trimmed.isEmpty()) {
                        onSave(null, null)
                        return@Button
                    }
                    val parsed = DateUtils.parseFlexibleDouble(trimmed)
                    if (parsed == null || parsed < 0.0 || parsed > 24.0) {
                        errorText = "Введите число от 0 до 24"
                    } else if (parsed == 0.0) {
                        onSave(null, null)
                    } else {
                        onSave(parsed, null)
                    }
                }
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onSave(null, null) }) {
                    Text("Очистить", color = AppColors.Danger)
                }
                TextButton(onClick = onDismiss) {
                    Text("Отмена")
                }
            }
        }
    )
}
