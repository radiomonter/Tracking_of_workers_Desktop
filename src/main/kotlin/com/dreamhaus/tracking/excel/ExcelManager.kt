package com.dreamhaus.tracking.excel

import com.dreamhaus.tracking.data.BackupCodec
import com.dreamhaus.tracking.data.DateUtils
import com.dreamhaus.tracking.data.PayrollCalculator
import com.dreamhaus.tracking.model.Advance
import com.dreamhaus.tracking.model.AttendanceEntry
import com.dreamhaus.tracking.model.AttendanceStatus
import com.dreamhaus.tracking.model.RateHistoryEntry
import com.dreamhaus.tracking.model.Worker
import com.dreamhaus.tracking.model.WorkerMonthSummary
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.apache.poi.ss.usermodel.BorderStyle
import org.apache.poi.ss.usermodel.Cell
import org.apache.poi.ss.usermodel.CellStyle
import org.apache.poi.ss.usermodel.CellType
import org.apache.poi.ss.usermodel.DataFormatter
import org.apache.poi.ss.usermodel.FillPatternType
import org.apache.poi.ss.usermodel.HorizontalAlignment
import org.apache.poi.ss.usermodel.IndexedColors
import org.apache.poi.ss.usermodel.VerticalAlignment
import org.apache.poi.ss.util.CellRangeAddress
import org.apache.poi.ss.util.CellReference
import org.apache.poi.xssf.usermodel.XSSFCellStyle
import org.apache.poi.xssf.usermodel.XSSFColor
import org.apache.poi.xssf.usermodel.XSSFFont
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class TimesheetImportResult(
    val yearMonth: YearMonth,
    val updatedEntries: List<AttendanceEntry>,
    val newWorkers: List<Worker>,
    val cellsImported: Int
)

data class WorkersImportResult(
    val workersToSave: List<Worker>,
    val createdCount: Int,
    val updatedCount: Int
)

data class AccountingImportResult(
    val newAdvances: List<Advance>,
    val newRates: List<RateHistoryEntry>,
    val skippedDuplicates: Int
)

object ExcelManager {
    const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private val ruLocale = Locale("ru", "RU")
    private val plLocale = Locale("pl", "PL")
    private val formatter = DataFormatter()

    fun timesheetFileName(yearMonth: YearMonth): String =
        String.format(Locale.US, "timesheet_%04d_%02d.xlsx", yearMonth.year, yearMonth.monthValue)

    fun timesheetSalaryFileName(yearMonth: YearMonth): String =
        String.format(Locale.US, "tabel_zarplata_%04d_%02d.xlsx", yearMonth.year, yearMonth.monthValue)

    fun advancesFileName(yearMonth: YearMonth?, selectedWorkerNames: List<String> = emptyList()): String {
        val periodPart = if (yearMonth != null) {
            String.format(Locale.US, "%04d_%02d", yearMonth.year, yearMonth.monthValue)
        } else {
            "all"
        }
        val workerPart = when {
            selectedWorkerNames.size == 1 -> {
                val clean = selectedWorkerNames.first()
                    .trim()
                    .replace(Regex("[^\\p{L}\\p{N}]+"), "_")
                    .trim('_')
                    .take(28)
                if (clean.isNotBlank()) "_$clean" else ""
            }
            selectedWorkerNames.size > 1 -> "_${selectedWorkerNames.size}_rab"
            else -> ""
        }
        return "avansy_${periodPart}${workerPart}.xlsx"
    }

    const val WORKERS_REGISTRY_FILE_NAME = "rejestr_pracownikow.xlsx"
    const val ACCOUNTING_FILE_NAME = "Buhgalteria_DreamHaus.xlsx"

    // =========================================================================
    // 0. TIMESHEET & SALARY VIEW (tabel_zarplata_YYYY_MM.xlsx) — matches Desktop screen
    // =========================================================================

    fun exportTimesheetWithSalaryBytes(
        yearMonth: YearMonth,
        summaries: List<WorkerMonthSummary>,
        attendance: List<AttendanceEntry>,
        companyName: String,
        responsiblePerson: String,
        includeArchived: Boolean
    ): ByteArray {
        val wb = XSSFWorkbook()
        wb.use {
            val sheet = wb.createSheet("Табель и расчёт")
            sheet.createFreezePane(4, 3)

            val daysInMonth = yearMonth.lengthOfMonth()
            val firstDayCol = 4
            val lastDayCol = firstDayCol + daysInMonth - 1
            val hoursCol = lastDayCol + 1
            val earnedCol = hoursCol + 1
            val advancesCol = earnedCol + 1
            val netCol = advancesCol + 1
            val lastCol = netCol

            val dataFormat = wb.createDataFormat()
            val moneyFmt = dataFormat.getFormat("#,##0.00")
            val hoursFmt = dataFormat.getFormat("0.#")

            val titleStyle = createStyle(wb, rgb(0x15, 0x26, 0x3A), bold = true, fontSize = 13, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.LEFT, borders = false)
            val subtitleStyle = createStyle(wb, rgb(0xE7, 0xEF, 0xF7), bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, borders = false)
            val hdrStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 9, align = HorizontalAlignment.CENTER, wrap = true)
            val hdrLeftStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 9, align = HorizontalAlignment.LEFT, wrap = true)
            val hdrWeekendStyle = createStyle(wb, rgb(0xE3, 0xE8, 0xEF), bold = true, fontSize = 9, fontColor = IndexedColors.DARK_RED, align = HorizontalAlignment.CENTER, wrap = true)

            val numCenterStyle = createStyle(wb, null, bold = false, fontSize = 9, align = HorizontalAlignment.CENTER)
            val nameStyle = createStyle(wb, null, bold = true, fontSize = 9, align = HorizontalAlignment.LEFT)
            val nameArchivedStyle = createStyle(wb, rgb(0xFA, 0xFB, 0xFD), bold = false, fontSize = 9, fontColor = IndexedColors.GREY_50_PERCENT, align = HorizontalAlignment.LEFT)
            val posStyle = createStyle(wb, null, bold = false, fontSize = 9, fontColor = IndexedColors.GREY_50_PERCENT, align = HorizontalAlignment.LEFT)
            val rateStyle = createStyle(wb, null, bold = false, fontSize = 9, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = hoursFmt }

            val hoursCellStyle = createStyle(wb, rgb(0xE6, 0xF4, 0xEA), bold = true, fontSize = 9, fontColor = IndexedColors.DARK_GREEN, align = HorizontalAlignment.CENTER).apply { this.dataFormat = hoursFmt }
            val dayOffCellStyle = createStyle(wb, rgb(0xFF, 0xF3, 0xDC), bold = true, fontSize = 9, fontColor = IndexedColors.BROWN, align = HorizontalAlignment.CENTER)
            val sickCellStyle = createStyle(wb, rgb(0xFD, 0xE7, 0xE9), bold = true, fontSize = 9, fontColor = IndexedColors.DARK_RED, align = HorizontalAlignment.CENTER)
            val absentCellStyle = createStyle(wb, rgb(0xFE, 0xCA, 0xCA), bold = true, fontSize = 9, fontColor = IndexedColors.DARK_RED, align = HorizontalAlignment.CENTER)
            val vacationCellStyle = createStyle(wb, rgb(0xBA, 0xE6, 0xFD), bold = true, fontSize = 9, fontColor = IndexedColors.DARK_BLUE, align = HorizontalAlignment.CENTER)
            val weekendEmptyStyle = createStyle(wb, rgb(0xF1, 0xF3, 0xF6), bold = false, fontSize = 9, align = HorizontalAlignment.CENTER)
            val emptyStyle = createStyle(wb, null, bold = false, fontSize = 9, align = HorizontalAlignment.CENTER)
            val dotStyle = createStyle(wb, rgb(0xEC, 0xEF, 0xF4), bold = true, fontSize = 9, fontColor = IndexedColors.GREY_50_PERCENT, align = HorizontalAlignment.CENTER)

            val sumHoursStyle = createStyle(wb, null, bold = true, fontSize = 10, fontColor = IndexedColors.DARK_BLUE, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = hoursFmt }
            val sumMoneyStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = moneyFmt }
            val sumAdvStyle = createStyle(wb, null, bold = false, fontSize = 10, fontColor = IndexedColors.BROWN, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = moneyFmt }
            val sumNetPosStyle = createStyle(wb, null, bold = true, fontSize = 10, fontColor = IndexedColors.DARK_GREEN, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = moneyFmt }
            val sumNetNegStyle = createStyle(wb, rgb(0xFD, 0xE7, 0xE9), bold = true, fontSize = 10, fontColor = IndexedColors.DARK_RED, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = moneyFmt }

            val totalLabelStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, align = HorizontalAlignment.LEFT)
            val totalBlankStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val totalHoursStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, fontColor = IndexedColors.DARK_BLUE, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = hoursFmt }
            val totalMoneyStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, fontColor = IndexedColors.TEAL, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = moneyFmt }
            val totalAdvStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, fontColor = IndexedColors.BROWN, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = moneyFmt }
            val totalNetStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, fontColor = IndexedColors.DARK_GREEN, align = HorizontalAlignment.RIGHT).apply { this.dataFormat = moneyFmt }

            // Row 0: Title
            val titleRow = sheet.createRow(0).apply { heightInPoints = 28f }
            setCell(titleRow, 0, "  ${companyName.uppercase(ruLocale)}  •  ТАБЕЛЬ И РАСЧЁТ ЗАРПЛАТЫ  —  ${DateUtils.formatMonthTitle(yearMonth).uppercase(ruLocale)}", titleStyle)
            sheet.addMergedRegion(CellRangeAddress(0, 0, 0, lastCol))

            // Row 1: Subtitle
            val subRow = sheet.createRow(1).apply { heightInPoints = 20f }
            val archiveNote = if (includeArchived) "с архивными" else "только основной список"
            setCell(
                subRow,
                0,
                "  Фирма: $companyName  •  Ответственный: $responsiblePerson  •  Сотрудников: ${summaries.size} ($archiveNote)  •  " +
                    "Обозначения: числа = часы, В = выходной, Б = больничный, Н = неявка, О = отпуск  •  Выгружено: ${DateUtils.todayRu()}",
                subtitleStyle
            )
            sheet.addMergedRegion(CellRangeAddress(1, 1, 0, lastCol))

            // Row 2: Headers
            val hdrRow = sheet.createRow(2).apply { heightInPoints = 30f }
            setCell(hdrRow, 0, "№", hdrStyle)
            setCell(hdrRow, 1, "Сотрудник", hdrLeftStyle)
            setCell(hdrRow, 2, "Должность", hdrLeftStyle)
            setCell(hdrRow, 3, "Ставка\nzł/ч", hdrStyle)
            for (day in 1..daysInMonth) {
                val date = LocalDate.of(yearMonth.year, yearMonth.monthValue, day)
                val weekend = DateUtils.isWeekend(date)
                setCell(
                    hdrRow,
                    firstDayCol + day - 1,
                    "$day\n${DateUtils.shortDayOfWeek(date)}",
                    if (weekend) hdrWeekendStyle else hdrStyle
                )
            }
            setCell(hdrRow, hoursCol, "Часы", hdrStyle)
            setCell(hdrRow, earnedCol, "Начислено\n(zł)", hdrStyle)
            setCell(hdrRow, advancesCol, "Авансы\n(zł)", hdrStyle)
            setCell(hdrRow, netCol, "К выплате\n(zł)", hdrStyle)

            val attendanceMap = attendance
                .filter { it.year == yearMonth.year && it.month == yearMonth.monthValue }
                .associateBy { it.workerId to it.day }

            val firstDataExcelRow = 4 // 1-indexed
            val lastDataExcelRow = 3 + summaries.size

            summaries.forEachIndexed { idx, summary ->
                val rIdx = 3 + idx
                val excelRow = rIdx + 1
                val row = sheet.createRow(rIdx).apply { heightInPoints = 22f }
                val w = summary.worker

                setNumCell(row, 0, (idx + 1).toDouble(), numCenterStyle)
                setCell(row, 1, w.fullName, if (w.isArchivedPlaceholder) nameArchivedStyle else nameStyle)
                setCell(row, 2, w.position, posStyle)
                setNumCell(row, 3, w.hourlyRate, rateStyle)

                for (day in 1..daysInMonth) {
                    val col = firstDayCol + day - 1
                    val date = LocalDate.of(yearMonth.year, yearMonth.monthValue, day)
                    val weekend = DateUtils.isWeekend(date)
                    val entry = attendanceMap[w.id to day]
                    when {
                        entry?.status == AttendanceStatus.ABSENT -> setCell(row, col, "Н", absentCellStyle)
                        entry?.status == AttendanceStatus.SICK -> setCell(row, col, "Б", sickCellStyle)
                        entry?.status == AttendanceStatus.VACATION -> setCell(row, col, "О", vacationCellStyle)
                        entry?.status == AttendanceStatus.DAY_OFF -> setCell(row, col, "В", dayOffCellStyle)
                        entry?.hours != null && entry.hours > 0.0 -> setNumCell(row, col, entry.hours, hoursCellStyle)
                        entry != null -> setCell(row, col, "·", dotStyle)
                        weekend -> setCell(row, col, "", weekendEmptyStyle)
                        else -> setCell(row, col, "", emptyStyle)
                    }
                }

                // Live Excel formulas for row hours & net payout
                val startRef = CellReference.convertNumToColString(firstDayCol)
                val endRef = CellReference.convertNumToColString(lastDayCol)
                val earnedRef = CellReference.convertNumToColString(earnedCol)
                val advRef = CellReference.convertNumToColString(advancesCol)

                row.createCell(hoursCol).apply {
                    cellFormula = "SUM(${startRef}${excelRow}:${endRef}${excelRow})"
                    cellStyle = sumHoursStyle
                }
                setNumCell(row, earnedCol, summary.earnedAmount, sumMoneyStyle)
                setNumCell(row, advancesCol, summary.advancesAmount, sumAdvStyle)
                row.createCell(netCol).apply {
                    cellFormula = "${earnedRef}${excelRow}-${advRef}${excelRow}"
                    cellStyle = if (summary.netAmount >= 0.0) sumNetPosStyle else sumNetNegStyle
                }
            }

            // Totals row
            val totRowIdx = 3 + summaries.size
            val totRow = sheet.createRow(totRowIdx).apply { heightInPoints = 24f }
            for (c in 0..lastDayCol) {
                setCell(totRow, c, "", totalBlankStyle)
            }
            setCell(totRow, 1, "ИТОГО (${summaries.size} чел.)", totalLabelStyle)

            if (summaries.isNotEmpty()) {
                val hoursRef = CellReference.convertNumToColString(hoursCol)
                val earnedRef = CellReference.convertNumToColString(earnedCol)
                val advRef = CellReference.convertNumToColString(advancesCol)
                val netRef = CellReference.convertNumToColString(netCol)

                totRow.createCell(hoursCol).apply {
                    cellFormula = "SUM(${hoursRef}${firstDataExcelRow}:${hoursRef}${lastDataExcelRow})"
                    cellStyle = totalHoursStyle
                }
                totRow.createCell(earnedCol).apply {
                    cellFormula = "SUM(${earnedRef}${firstDataExcelRow}:${earnedRef}${lastDataExcelRow})"
                    cellStyle = totalMoneyStyle
                }
                totRow.createCell(advancesCol).apply {
                    cellFormula = "SUM(${advRef}${firstDataExcelRow}:${advRef}${lastDataExcelRow})"
                    cellStyle = totalAdvStyle
                }
                totRow.createCell(netCol).apply {
                    cellFormula = "SUM(${netRef}${firstDataExcelRow}:${netRef}${lastDataExcelRow})"
                    cellStyle = totalNetStyle
                }
            } else {
                setNumCell(totRow, hoursCol, 0.0, totalHoursStyle)
                setNumCell(totRow, earnedCol, 0.0, totalMoneyStyle)
                setNumCell(totRow, advancesCol, 0.0, totalAdvStyle)
                setNumCell(totRow, netCol, 0.0, totalNetStyle)
            }

            // Force Excel to recalculate formulas on open
            wb.forceFormulaRecalculation = true

            // Column widths
            sheet.setColumnWidth(0, 5 * 256)
            sheet.setColumnWidth(1, 25 * 256)
            sheet.setColumnWidth(2, 19 * 256)
            sheet.setColumnWidth(3, 10 * 256)
            for (day in 1..daysInMonth) {
                sheet.setColumnWidth(firstDayCol + day - 1, 5 * 256)
            }
            sheet.setColumnWidth(hoursCol, 10 * 256)
            sheet.setColumnWidth(earnedCol, 14 * 256)
            sheet.setColumnWidth(advancesCol, 13 * 256)
            sheet.setColumnWidth(netCol, 14 * 256)

            // Landscape fit-to-1-page-wide print setup
            sheet.printSetup.landscape = true
            sheet.fitToPage = true
            sheet.printSetup.fitWidth = 1
            sheet.printSetup.fitHeight = 0

            return writeWorkbook(wb)
        }
    }

    // =========================================================================
    // 1. TIMESHEET (timesheet_YYYY_MM.xlsx) — matches Android "Uchet - Obecnosc"
    // =========================================================================

    fun exportTimesheetBytes(
        yearMonth: YearMonth,
        workers: List<Worker>,
        attendance: List<AttendanceEntry>,
        companyName: String,
        responsiblePerson: String
    ): ByteArray {
        val wb = XSSFWorkbook()
        wb.use {
            val sheet = wb.createSheet("Uchet - Obecnosc")
            sheet.createFreezePane(2, 3)

            val daysInMonth = yearMonth.lengthOfMonth()
            val lastCol = 2 + 31 - 1 + 3 // A=0, B=1, C..AG=2..32 (31 cols), AH=33, AI=34, AJ=35

            val titleStyle = createStyle(wb, rgb(0x1F, 0x38, 0x64), bold = true, fontSize = 13, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.CENTER, borders = false)
            val subtitleStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, borders = false)
            val headerStyle = createStyle(wb, rgb(0x2F, 0x54, 0x96), bold = true, fontSize = 9, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.CENTER, wrap = true)
            val infoStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, wrap = true)
            val infoCenterStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val hoursStyle = createStyle(wb, rgb(0xA7, 0xF3, 0xD0), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val absentStyle = createStyle(wb, rgb(0xFE, 0xCA, 0xCA), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val sickStyle = createStyle(wb, rgb(0xFD, 0xE6, 0x8A), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val vacationStyle = createStyle(wb, rgb(0xBA, 0xE6, 0xFD), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val dayOffStyle = createStyle(wb, rgb(0xCB, 0xD5, 0xE1), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val blankStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.CENTER)
            val totalStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val totalLabelStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = true, fontSize = 10, align = HorizontalAlignment.RIGHT)
            val signStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = false, fontSize = 9, align = HorizontalAlignment.LEFT, borders = false)

            // Row 0: Title
            val titleRow = sheet.createRow(0).apply { heightInPoints = 28f }
            val titleText = "${companyName.uppercase(ruLocale)}  •  ТАБЕЛЬ УЧЁТА ПОСЕЩЕНИЙ  /  LISTA OBECNOŚCI"
            setCell(titleRow, 0, titleText, titleStyle)
            sheet.addMergedRegion(CellRangeAddress(0, 0, 0, lastCol))

            // Row 1: Subtitle
            val ruMonth = DateUtils.monthNameRu(yearMonth.monthValue)
            val plMonth = yearMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, plLocale)
                .replaceFirstChar { it.titlecase(plLocale) }
            val subtitleRow = sheet.createRow(1).apply { heightInPoints = 20f }
            val subtitleText =
                "Фирма: $companyName   •   Месяц: $ruMonth ${yearMonth.year} / $plMonth ${yearMonth.year}   •   " +
                    "Заполнил: $responsiblePerson       [🟢 Явка=часы, 🔴 Н/N=неявка, 🟡 Б/Ch=болезнь, 🔵 О/U=отпуск, ⚪ В/W=выходной]"
            setCell(subtitleRow, 0, subtitleText, subtitleStyle)
            sheet.addMergedRegion(CellRangeAddress(1, 1, 0, lastCol))

            // Row 2: Headers
            val hdrRow = sheet.createRow(2).apply { heightInPoints = 28f }
            setCell(hdrRow, 0, "№ / Nr", headerStyle)
            setCell(hdrRow, 1, "ФИО / Imię i nazwisko", headerStyle)
            for (d in 1..31) {
                setCell(hdrRow, 1 + d, d.toString(), headerStyle)
            }
            setCell(hdrRow, 33, "Всего дней / Razem dni", headerStyle)
            setCell(hdrRow, 34, "Всего часов / Razem godzin", headerStyle)
            setCell(hdrRow, 35, "Примечание / Uwagi", headerStyle)

            val attendanceMap = attendance
                .filter { it.year == yearMonth.year && it.month == yearMonth.monthValue }
                .associateBy { it.workerId to it.day }

            val sortedWorkers = workers.sortedWith(compareBy<Worker> { it.orderIndex }.thenBy { it.id })
            var grandDays = 0
            var grandHours = 0.0

            var rowIdx = 3
            sortedWorkers.forEachIndexed { idx, worker ->
                val row = sheet.createRow(rowIdx).apply { heightInPoints = 22f }
                setNumCell(row, 0, (idx + 1).toDouble(), infoCenterStyle)
                setCell(row, 1, worker.fullName, infoStyle)

                var workerDays = 0
                var workerHours = 0.0

                for (d in 1..31) {
                    val col = 1 + d
                    if (d > daysInMonth) {
                        setCell(row, col, "", blankStyle)
                        continue
                    }
                    val entry = attendanceMap[worker.id to d]
                    when {
                        entry?.status == AttendanceStatus.ABSENT -> setCell(row, col, "Н", absentStyle)
                        entry?.status == AttendanceStatus.SICK -> setCell(row, col, "Б", sickStyle)
                        entry?.status == AttendanceStatus.VACATION -> setCell(row, col, "О", vacationStyle)
                        entry?.status == AttendanceStatus.DAY_OFF -> setCell(row, col, "В", dayOffStyle)
                        entry?.hours != null && entry.hours > 0.0 -> {
                            workerDays++
                            workerHours += entry.hours
                            setNumCell(row, col, entry.hours, hoursStyle)
                        }
                        else -> setCell(row, col, "", blankStyle)
                    }
                }

                grandDays += workerDays
                grandHours += workerHours

                setNumCell(row, 33, workerDays.toDouble(), totalStyle)
                setNumCell(row, 34, workerHours, totalStyle)
                setCell(row, 35, worker.notes, infoStyle)
                rowIdx++
            }

            // Totals row
            val totRow = sheet.createRow(rowIdx).apply { heightInPoints = 22f }
            for (c in 0..32) {
                setCell(totRow, c, "", blankStyle)
            }
            setCell(totRow, 1, "ИТОГО / RAZEM", totalLabelStyle)
            setNumCell(totRow, 33, grandDays.toDouble(), totalStyle)
            setNumCell(totRow, 34, grandHours, totalStyle)
            setCell(totRow, 35, "", blankStyle)
            rowIdx++

            // Legend row
            val legRow = sheet.createRow(rowIdx).apply { heightInPoints = 20f }
            setCell(legRow, 1, "Обозначения / Legenda:", infoStyle)
            setNumCell(legRow, 2, 10.0, hoursStyle)
            setCell(legRow, 3, "Явка (часы)", infoStyle)
            setCell(legRow, 6, "Н", absentStyle)
            setCell(legRow, 7, "Неявка", infoStyle)
            setCell(legRow, 10, "Б", sickStyle)
            setCell(legRow, 11, "Болезнь", infoStyle)
            setCell(legRow, 14, "О", vacationStyle)
            setCell(legRow, 15, "Отпуск", infoStyle)
            setCell(legRow, 18, "В", dayOffStyle)
            setCell(legRow, 19, "Выходной", infoStyle)
            rowIdx += 2

            // Signatures
            val sig1 = sheet.createRow(rowIdx).apply { heightInPoints = 18f }
            setCell(sig1, 1, "Заполнил / Sporządził: $responsiblePerson ($companyName)", signStyle)
            setCell(sig1, 7, "Подпись / Podpis: ___________________", signStyle)
            setCell(sig1, 15, "Дата / Data: __.__.${yearMonth.year}", signStyle)
            rowIdx++

            val sig2 = sheet.createRow(rowIdx).apply { heightInPoints = 18f }
            setCell(sig2, 1, "Проверил / Sprawdził: ___________________ (Kierownik robót)", signStyle)
            setCell(sig2, 7, "Подпись / Podpis: ___________________", signStyle)
            setCell(sig2, 15, "Печать / Pieczęć: ( M.P. )", signStyle)

            // Column widths
            sheet.setColumnWidth(0, 7 * 256)
            sheet.setColumnWidth(1, 26 * 256)
            for (d in 1..31) {
                sheet.setColumnWidth(1 + d, 4.5.toInt() * 256 + 128)
            }
            sheet.setColumnWidth(33, 14 * 256)
            sheet.setColumnWidth(34, 15 * 256)
            sheet.setColumnWidth(35, 32 * 256)

            return writeWorkbook(wb)
        }
    }

    fun importTimesheetBytes(
        bytes: ByteArray,
        fileName: String,
        existingWorkers: List<Worker>,
        fallbackMonth: YearMonth
    ): TimesheetImportResult {
        val yearMonth = parseYearMonthFromFilename(fileName) ?: fallbackMonth
        val wb = XSSFWorkbook(ByteArrayInputStream(bytes))
        wb.use {
            val sheet = wb.getSheet("Uchet - Obecnosc") ?: wb.getSheetAt(0)
            val resolvedMonth = parseYearMonthFromHeader(sheet.getRow(1)?.getCell(0)?.let(::cellText).orEmpty()) ?: yearMonth
            val daysInMonth = resolvedMonth.lengthOfMonth()

            val workersByName = existingWorkers.associateBy { it.fullName.trim().lowercase() }.toMutableMap()
            var nextOrder = (existingWorkers.maxOfOrNull { it.orderIndex } ?: 0) + 1
            var nextId = System.currentTimeMillis()

            val newWorkers = mutableListOf<Worker>()
            val entries = mutableListOf<AttendanceEntry>()

            // Find header row with day numbers "1".."31" (supports both Android col=2 and Desktop Salary col=4)
            val detected = (0..5).firstNotNullOfOrNull { rIdx ->
                val row = sheet.getRow(rIdx) ?: return@firstNotNullOfOrNull null
                when {
                    cellText(row.getCell(2)).trim().startsWith("1") && cellText(row.getCell(3)).trim().startsWith("2") -> rIdx to 2
                    cellText(row.getCell(4)).trim().startsWith("1") && cellText(row.getCell(5)).trim().startsWith("2") -> rIdx to 4
                    else -> null
                }
            } ?: (2 to 2)
            val headerRowIdx = detected.first
            val firstDayCol = detected.second
            val notesCol = if (firstDayCol == 2) 35 else -1

            for (rIdx in (headerRowIdx + 1)..sheet.lastRowNum) {
                val row = sheet.getRow(rIdx) ?: continue
                val name = cellText(row.getCell(1)).trim()
                if (name.isEmpty()) continue
                val upper = name.uppercase(ruLocale)
                if (upper.startsWith("ИТОГО") || upper.startsWith("RAZEM") ||
                    upper.startsWith("ОБОЗНАЧЕНИЯ") || upper.startsWith("LEGENDA") ||
                    upper.startsWith("ЗАПОЛНИЛ") || upper.startsWith("ПРОВЕРИЛ")
                ) {
                    break
                }

                val key = name.lowercase()
                val worker = workersByName[key] ?: Worker(
                    id = nextId++,
                    orderIndex = nextOrder++,
                    fullName = name,
                    position = if (firstDayCol == 4) cellText(row.getCell(2)).trim().ifBlank { "электромонтажник" } else "электромонтажник",
                    hourlyRate = if (firstDayCol == 4) DateUtils.parseFlexibleDouble(cellText(row.getCell(3))) ?: 35.0 else 35.0,
                    notes = if (notesCol >= 0) cellText(row.getCell(notesCol)).trim() else ""
                ).also {
                    workersByName[key] = it
                    newWorkers.add(it)
                }

                for (d in 1..daysInMonth) {
                    val cell = row.getCell(firstDayCol + d - 1) ?: continue
                    val raw = cellText(cell).trim()
                    if (raw.isEmpty()) continue
                    val parsed = parseAttendanceCell(raw, cell)
                    if (parsed != null) {
                        entries.add(
                            AttendanceEntry(
                                workerId = worker.id,
                                year = resolvedMonth.year,
                                month = resolvedMonth.monthValue,
                                day = d,
                                hours = parsed.first,
                                status = parsed.second
                            )
                        )
                    }
                }
            }

            return TimesheetImportResult(
                yearMonth = resolvedMonth,
                updatedEntries = entries,
                newWorkers = newWorkers,
                cellsImported = entries.size
            )
        }
    }

    // =========================================================================
    // 2. WORKERS REGISTRY (rejestr_pracownikow.xlsx)
    // =========================================================================

    fun exportWorkersRegistryBytes(
        workers: List<Worker>,
        companyName: String,
        responsiblePerson: String
    ): ByteArray {
        val wb = XSSFWorkbook()
        wb.use {
            val sheet = wb.createSheet("Rejestr Pracownikow")
            sheet.createFreezePane(2, 3)

            val titleStyle = createStyle(wb, rgb(0x1F, 0x38, 0x64), bold = true, fontSize = 13, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.CENTER, borders = false)
            val subtitleStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, borders = false)
            val headerStyle = createStyle(wb, rgb(0x2F, 0x54, 0x96), bold = true, fontSize = 10, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.CENTER, wrap = true)
            val textStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, wrap = true)
            val centerStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.CENTER)
            val activeStyle = createStyle(wb, rgb(0xA7, 0xF3, 0xD0), bold = true, fontSize = 9, align = HorizontalAlignment.CENTER)
            val archiveStyle = createStyle(wb, rgb(0xCB, 0xD5, 0xE1), bold = false, fontSize = 9, align = HorizontalAlignment.CENTER)

            val headers = listOf(
                "№",
                "ФИО / Imię i nazwisko",
                "Должность / Stanowisko",
                "Ставка (zł/ч)",
                "Телефон / Telefon",
                "SEP",
                "№ SEP / Detale",
                "Обувь / Buty",
                "Куртка / Kurtka",
                "Штаны / Spodnie",
                "Год рожд.",
                "Статус",
                "Примечания / Uwagi"
            )

            val tRow = sheet.createRow(0).apply { heightInPoints = 26f }
            setCell(tRow, 0, "${companyName.uppercase(ruLocale)}  •  РЕЕСТР СОТРУДНИКОВ / REJESTR PRACOWNIKÓW", titleStyle)
            sheet.addMergedRegion(CellRangeAddress(0, 0, 0, headers.lastIndex))

            val sRow = sheet.createRow(1).apply { heightInPoints = 19f }
            setCell(sRow, 0, "Фирма: $companyName  •  Ответственный: $responsiblePerson  •  Всего: ${workers.size}", subtitleStyle)
            sheet.addMergedRegion(CellRangeAddress(1, 1, 0, headers.lastIndex))

            val hRow = sheet.createRow(2).apply { heightInPoints = 26f }
            headers.forEachIndexed { i, title -> setCell(hRow, i, title, headerStyle) }

            val sorted = workers.sortedWith(compareBy<Worker> { it.orderIndex }.thenBy { it.id })
            sorted.forEachIndexed { idx, w ->
                val row = sheet.createRow(3 + idx).apply { heightInPoints = 22f }
                setNumCell(row, 0, w.orderIndex.toDouble(), centerStyle)
                setCell(row, 1, w.fullName, textStyle)
                setCell(row, 2, w.position, textStyle)
                setNumCell(row, 3, w.hourlyRate, centerStyle)
                setCell(row, 4, w.phone, centerStyle)
                setCell(row, 5, if (w.hasSep) "Да" else "Нет", centerStyle)
                setCell(row, 6, w.sepDetails, centerStyle)
                setCell(row, 7, w.shoeSize, centerStyle)
                setCell(row, 8, w.jacketSize, centerStyle)
                setCell(row, 9, w.pantsSize, centerStyle)
                if (w.birthYear != null) setNumCell(row, 10, w.birthYear.toDouble(), centerStyle) else setCell(row, 10, "", centerStyle)
                setCell(row, 11, if (w.isActive) "Активен" else "Архив", if (w.isActive) activeStyle else archiveStyle)
                setCell(row, 12, w.notes, textStyle)
            }

            val widths = listOf(6, 26, 20, 13, 18, 8, 18, 11, 11, 11, 10, 11, 34)
            widths.forEachIndexed { i, w -> sheet.setColumnWidth(i, w * 256) }

            return writeWorkbook(wb)
        }
    }

    fun importWorkersRegistryBytes(
        bytes: ByteArray,
        existingWorkers: List<Worker>
    ): WorkersImportResult {
        val wb = XSSFWorkbook(ByteArrayInputStream(bytes))
        wb.use {
            val sheet = wb.getSheet("Rejestr Pracownikow") ?: wb.getSheetAt(0)
            val byName = existingWorkers.associateBy { it.fullName.trim().lowercase() }
            var nextId = System.currentTimeMillis()
            var nextOrder = (existingWorkers.maxOfOrNull { it.orderIndex } ?: 0) + 1

            val toSave = mutableListOf<Worker>()
            var created = 0
            var updated = 0

            val headerRowIdx = (0..5).firstOrNull { rIdx ->
                val txt = cellText(sheet.getRow(rIdx)?.getCell(1)).lowercase()
                txt.contains("фио") || txt.contains("imi") || txt.contains("name")
            } ?: 2

            for (rIdx in (headerRowIdx + 1)..sheet.lastRowNum) {
                val row = sheet.getRow(rIdx) ?: continue
                val fullName = cellText(row.getCell(1)).trim()
                if (fullName.isEmpty()) continue
                val upper = fullName.uppercase(ruLocale)
                if (upper.startsWith("ИТОГО") || upper.startsWith("RAZEM")) continue

                val existing = byName[fullName.lowercase()]
                val orderNum = DateUtils.parseFlexibleDouble(cellText(row.getCell(0)))?.toInt()
                    ?: existing?.orderIndex ?: nextOrder++
                val position = cellText(row.getCell(2)).trim().ifBlank { existing?.position ?: "" }
                val rate = DateUtils.parseFlexibleDouble(cellText(row.getCell(3))) ?: existing?.hourlyRate ?: 0.0
                val phone = cellText(row.getCell(4)).trim().ifBlank { existing?.phone ?: "" }
                val sepRaw = cellText(row.getCell(5)).trim().lowercase()
                val hasSep = when {
                    sepRaw in listOf("да", "tak", "yes", "true", "1", "+") -> true
                    sepRaw in listOf("нет", "nie", "no", "false", "0", "-") -> false
                    else -> existing?.hasSep ?: false
                }
                val sepDetails = cellText(row.getCell(6)).trim().ifBlank { if (hasSep) existing?.sepDetails ?: "" else "" }
                val shoeSize = cellText(row.getCell(7)).trim().ifBlank { existing?.shoeSize ?: "" }
                val jacketSize = cellText(row.getCell(8)).trim().ifBlank { existing?.jacketSize ?: "" }
                val pantsSize = cellText(row.getCell(9)).trim().ifBlank { existing?.pantsSize ?: "" }
                val birthYear = DateUtils.parseFlexibleDouble(cellText(row.getCell(10)))?.toInt() ?: existing?.birthYear
                val statusRaw = cellText(row.getCell(11)).trim().lowercase()
                val isActive = when {
                    statusRaw.contains("арх") || statusRaw.contains("arch") || statusRaw.contains("неакт") -> false
                    statusRaw.contains("акт") || statusRaw.contains("aktyw") || statusRaw.contains("active") -> true
                    else -> existing?.isActive ?: true
                }
                val notes = cellText(row.getCell(12)).ifBlank { existing?.notes ?: "" }

                if (existing != null) {
                    toSave.add(
                        existing.copy(
                            orderIndex = orderNum,
                            fullName = fullName,
                            position = position,
                            hourlyRate = rate,
                            phone = phone,
                            hasSep = hasSep,
                            sepDetails = sepDetails,
                            shoeSize = shoeSize,
                            jacketSize = jacketSize,
                            pantsSize = pantsSize,
                            birthYear = birthYear,
                            isActive = isActive,
                            notes = notes
                        )
                    )
                    updated++
                } else {
                    toSave.add(
                        Worker(
                            id = nextId++,
                            orderIndex = orderNum,
                            fullName = fullName,
                            position = position,
                            hourlyRate = rate,
                            phone = phone,
                            hasSep = hasSep,
                            sepDetails = sepDetails,
                            shoeSize = shoeSize,
                            jacketSize = jacketSize,
                            pantsSize = pantsSize,
                            birthYear = birthYear,
                            isActive = isActive,
                            notes = notes
                        )
                    )
                    created++
                }
            }

            return WorkersImportResult(toSave, created, updated)
        }
    }

    // =========================================================================
    // 3. ACCOUNTING WORKBOOK (Buhgalteria_DreamHaus.xlsx)
    // =========================================================================

    fun exportAccountingWorkbookBytes(
        workers: List<Worker>,
        attendance: List<AttendanceEntry>,
        advances: List<Advance>,
        rateHistory: List<RateHistoryEntry>,
        salaryPayments: JsonElement?,
        companyName: String,
        responsiblePerson: String
    ): ByteArray {
        val wb = XSSFWorkbook()
        wb.use {
            val titleStyle = createStyle(wb, rgb(0x1F, 0x38, 0x64), bold = true, fontSize = 13, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.CENTER, borders = false)
            val subtitleStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, borders = false)
            val headerStyle = createStyle(wb, rgb(0x2F, 0x54, 0x96), bold = true, fontSize = 10, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.CENTER, wrap = true)
            val textStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, wrap = true)
            val numStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.RIGHT)
            val centerStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.CENTER)
            val totalStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = true, fontSize = 10, align = HorizontalAlignment.RIGHT)
            val totalLabelStyle = createStyle(wb, rgb(0xD9, 0xE2, 0xF3), bold = true, fontSize = 10, align = HorizontalAlignment.LEFT)
            val positiveStyle = createStyle(wb, rgb(0xA7, 0xF3, 0xD0), bold = true, fontSize = 10, align = HorizontalAlignment.RIGHT)
            val negativeStyle = createStyle(wb, rgb(0xFE, 0xCA, 0xCA), bold = true, fontSize = 10, align = HorizontalAlignment.RIGHT)

            val allWorkers = PayrollCalculator.buildDisplayWorkers(
                workers = workers,
                attendance = attendance,
                advances = advances,
                rateHistory = rateHistory,
                includeArchivedPlaceholders = true
            )
            val ratesIndex = PayrollCalculator.prepareRatesIndex(rateHistory)
            val paymentsList = parseSalaryPaymentsList(salaryPayments)
            val paymentsByWorker = paymentsList.groupBy { it.workerId }

            // ---- Sheet 1: Summary ----
            val sSummary = wb.createSheet("Итого - Podsumowanie")
            sSummary.createFreezePane(2, 3)
            val sumHeaders = listOf(
                "№",
                "Сотрудник / Pracownik",
                "Статус",
                "Отраб. дней",
                "Всего часов",
                "Начислено (zł)",
                "Авансы (zł)",
                "Выплаты ЗП (zł)",
                "Остаток / К выплате (zł)"
            )
            val tRow = sSummary.createRow(0).apply { heightInPoints = 26f }
            setCell(tRow, 0, "${companyName.uppercase(ruLocale)}  •  БУХГАЛТЕРИЯ / ROZLICZENIE (ВСЁ ВРЕМЯ)", titleStyle)
            sSummary.addMergedRegion(CellRangeAddress(0, 0, 0, sumHeaders.lastIndex))

            val subRow = sSummary.createRow(1).apply { heightInPoints = 19f }
            setCell(subRow, 0, "Фирма: $companyName  •  Ответственный: $responsiblePerson  •  Сформировано: ${DateUtils.todayRu()}", subtitleStyle)
            sSummary.addMergedRegion(CellRangeAddress(1, 1, 0, sumHeaders.lastIndex))

            val hRow = sSummary.createRow(2).apply { heightInPoints = 26f }
            sumHeaders.forEachIndexed { i, h -> setCell(hRow, i, h, headerStyle) }

            var totDays = 0
            var totHours = 0.0
            var totEarned = 0.0
            var totAdvances = 0.0
            var totPayments = 0.0

            val attByWorker = attendance.groupBy { it.workerId }
            val advByWorker = advances.groupBy { it.workerId }

            allWorkers.forEachIndexed { idx, w ->
                val rows = attByWorker[w.id].orEmpty()
                var wDays = 0
                var wHours = 0.0
                var wEarned = 0.0
                for (a in rows) {
                    val h = a.hours ?: 0.0
                    if (h > 0.0) {
                        wDays++
                        wHours += h
                        val date = runCatching { LocalDate.of(a.year, a.month, a.day) }.getOrNull()
                        val rate = if (date != null) PayrollCalculator.effectiveRateOn(w.id, date, w.hourlyRate, ratesIndex) else w.hourlyRate
                        wEarned += h * rate
                    }
                }
                val wAdv = advByWorker[w.id].orEmpty().sumOf { it.amount }
                val wPay = paymentsByWorker[w.id].orEmpty().sumOf { it.amount }
                val balance = wEarned - wAdv - wPay

                totDays += wDays
                totHours += wHours
                totEarned += wEarned
                totAdvances += wAdv
                totPayments += wPay

                val r = sSummary.createRow(3 + idx).apply { heightInPoints = 21f }
                setNumCell(r, 0, (idx + 1).toDouble(), centerStyle)
                setCell(r, 1, w.fullName, textStyle)
                setCell(r, 2, if (w.isArchivedPlaceholder) "Архив (история)" else if (w.isActive) "Активен" else "Архив", centerStyle)
                setNumCell(r, 3, wDays.toDouble(), centerStyle)
                setNumCell(r, 4, wHours, numStyle)
                setNumCell(r, 5, wEarned, numStyle)
                setNumCell(r, 6, wAdv, numStyle)
                setNumCell(r, 7, wPay, numStyle)
                setNumCell(r, 8, balance, if (balance >= 0.0) positiveStyle else negativeStyle)
            }

            val sumTotRow = sSummary.createRow(3 + allWorkers.size).apply { heightInPoints = 23f }
            setCell(sumTotRow, 0, "", totalLabelStyle)
            setCell(sumTotRow, 1, "ИТОГО / RAZEM", totalLabelStyle)
            setCell(sumTotRow, 2, "", totalLabelStyle)
            setNumCell(sumTotRow, 3, totDays.toDouble(), totalStyle)
            setNumCell(sumTotRow, 4, totHours, totalStyle)
            setNumCell(sumTotRow, 5, totEarned, totalStyle)
            setNumCell(sumTotRow, 6, totAdvances, totalStyle)
            setNumCell(sumTotRow, 7, totPayments, totalStyle)
            setNumCell(sumTotRow, 8, totEarned - totAdvances - totPayments, totalStyle)
            listOf(6, 26, 16, 13, 13, 16, 15, 16, 22).forEachIndexed { i, w -> sSummary.setColumnWidth(i, w * 256) }

            // ---- Sheet 2: Advances ----
            val sAdv = wb.createSheet("Авансы - Zaliczki")
            sAdv.createFreezePane(0, 1)
            val advHeaders = listOf("Дата", "Сотрудник", "WorkerID", "Сумма", "Валюта", "Способ оплаты", "Комментарий")
            val advHdr = sAdv.createRow(0).apply { heightInPoints = 24f }
            advHeaders.forEachIndexed { i, h -> setCell(advHdr, i, h, headerStyle) }

            val sortedAdv = advances.sortedWith(
                compareByDescending<Advance> { DateUtils.parseRuDate(it.date) ?: LocalDate.MIN }
                    .thenByDescending { it.id }
            )
            sortedAdv.forEachIndexed { idx, a ->
                val r = sAdv.createRow(1 + idx).apply { heightInPoints = 20f }
                setCell(r, 0, a.date, centerStyle)
                setCell(r, 1, a.workerName.ifBlank { allWorkers.firstOrNull { it.id == a.workerId }?.fullName ?: "ID #${a.workerId}" }, textStyle)
                setCell(r, 2, a.workerId.toString(), centerStyle)
                setNumCell(r, 3, a.amount, numStyle)
                setCell(r, 4, a.currency, centerStyle)
                setCell(r, 5, a.paymentMethod, centerStyle)
                setCell(r, 6, a.comment, textStyle)
            }
            listOf(13, 25, 18, 12, 9, 16, 28).forEachIndexed { i, w -> sAdv.setColumnWidth(i, w * 256) }

            // ---- Sheet 3: Rate History ----
            val sRates = wb.createSheet("Ставки - Stawki")
            sRates.createFreezePane(0, 1)
            val rateHeaders = listOf("Действует с", "Сотрудник", "WorkerID", "Ставка (zł/ч)", "Примечание")
            val rateHdr = sRates.createRow(0).apply { heightInPoints = 24f }
            rateHeaders.forEachIndexed { i, h -> setCell(rateHdr, i, h, headerStyle) }

            val sortedRates = rateHistory.sortedWith(
                compareByDescending<RateHistoryEntry> { DateUtils.parseRuDate(it.effectiveFrom) ?: LocalDate.MIN }
                    .thenByDescending { it.id }
            )
            sortedRates.forEachIndexed { idx, rt ->
                val r = sRates.createRow(1 + idx).apply { heightInPoints = 20f }
                setCell(r, 0, rt.effectiveFrom, centerStyle)
                setCell(r, 1, allWorkers.firstOrNull { it.id == rt.workerId }?.fullName ?: "Архив #${rt.workerId}", textStyle)
                setCell(r, 2, rt.workerId.toString(), centerStyle)
                setNumCell(r, 3, rt.rate, numStyle)
                setCell(r, 4, rt.note, textStyle)
            }
            listOf(14, 25, 18, 14, 30).forEachIndexed { i, w -> sRates.setColumnWidth(i, w * 256) }

            // ---- Sheet 4: Salary Payments (preserved from Android JSON if present) ----
            if (paymentsList.isNotEmpty()) {
                val sPay = wb.createSheet("Выплаты - Wypłaty")
                sPay.createFreezePane(0, 1)
                val payHeaders = listOf("Дата", "Сотрудник", "WorkerID", "Сумма", "Комментарий")
                val payHdr = sPay.createRow(0).apply { heightInPoints = 24f }
                payHeaders.forEachIndexed { i, h -> setCell(payHdr, i, h, headerStyle) }
                paymentsList.forEachIndexed { idx, p ->
                    val r = sPay.createRow(1 + idx).apply { heightInPoints = 20f }
                    setCell(r, 0, p.date, centerStyle)
                    setCell(r, 1, p.workerName.ifBlank { allWorkers.firstOrNull { it.id == p.workerId }?.fullName ?: "ID #${p.workerId}" }, textStyle)
                    setCell(r, 2, p.workerId.toString(), centerStyle)
                    setNumCell(r, 3, p.amount, numStyle)
                    setCell(r, 4, p.comment, textStyle)
                }
                listOf(14, 25, 18, 14, 32).forEachIndexed { i, w -> sPay.setColumnWidth(i, w * 256) }
            }

            return writeWorkbook(wb)
        }
    }

    fun importAccountingWorkbookBytes(
        bytes: ByteArray,
        existingWorkers: List<Worker>,
        existingAdvances: List<Advance>,
        existingRates: List<RateHistoryEntry>
    ): AccountingImportResult {
        val wb = XSSFWorkbook(ByteArrayInputStream(bytes))
        wb.use {
            val workersByName = existingWorkers.associateBy { it.fullName.trim().lowercase() }
            val existingAdvKeys = existingAdvances.map {
                Triple(it.workerId, it.date.trim(), "${it.amount}|${it.comment.trim()}")
            }.toMutableSet()
            val existingRateKeys = existingRates.map {
                Triple(it.workerId, it.effectiveFrom.trim(), it.rate)
            }.toMutableSet()

            val newAdvances = mutableListOf<Advance>()
            val newRates = mutableListOf<RateHistoryEntry>()
            var skipped = 0
            var nextId = System.currentTimeMillis()

            // Advances sheet
            val advSheet = wb.getSheet("Авансы - Zaliczki") ?: wb.sheetIterator().asSequence()
                .firstOrNull { it.sheetName.lowercase().contains("аванс") || it.sheetName.lowercase().contains("zalicz") }
            if (advSheet != null) {
                for (rIdx in 1..advSheet.lastRowNum) {
                    val row = advSheet.getRow(rIdx) ?: continue
                    val date = cellText(row.getCell(0)).trim()
                    val name = cellText(row.getCell(1)).trim()
                    val idRaw = cellText(row.getCell(2)).trim().toLongOrNull()
                    val amount = DateUtils.parseFlexibleDouble(cellText(row.getCell(3))) ?: continue
                    if (date.isEmpty() || DateUtils.parseRuDate(date) == null || amount <= 0.0) continue

                    val workerId = idRaw ?: workersByName[name.lowercase()]?.id ?: continue
                    val currency = cellText(row.getCell(4)).trim().ifBlank { "zł" }
                    val method = cellText(row.getCell(5)).trim().ifBlank { "Наличные" }
                    val comment = cellText(row.getCell(6)).trim()

                    val key = Triple(workerId, date, "$amount|$comment")
                    if (key in existingAdvKeys) {
                        skipped++
                    } else {
                        existingAdvKeys.add(key)
                        newAdvances.add(
                            Advance(
                                id = nextId++,
                                workerId = workerId,
                                workerName = name,
                                date = date,
                                amount = amount,
                                currency = currency,
                                comment = comment,
                                paymentMethod = method
                            )
                        )
                    }
                }
            }

            // Rates sheet
            val ratesSheet = wb.getSheet("Ставки - Stawki") ?: wb.sheetIterator().asSequence()
                .firstOrNull { it.sheetName.lowercase().contains("ставк") || it.sheetName.lowercase().contains("stawk") }
            if (ratesSheet != null) {
                for (rIdx in 1..ratesSheet.lastRowNum) {
                    val row = ratesSheet.getRow(rIdx) ?: continue
                    val date = cellText(row.getCell(0)).trim()
                    val name = cellText(row.getCell(1)).trim()
                    val idRaw = cellText(row.getCell(2)).trim().toLongOrNull()
                    val rate = DateUtils.parseFlexibleDouble(cellText(row.getCell(3))) ?: continue
                    if (date.isEmpty() || DateUtils.parseRuDate(date) == null || rate <= 0.0) continue

                    val workerId = idRaw ?: workersByName[name.lowercase()]?.id ?: continue
                    val note = cellText(row.getCell(4)).trim()

                    val key = Triple(workerId, date, rate)
                    if (key in existingRateKeys) {
                        skipped++
                    } else {
                        existingRateKeys.add(key)
                        newRates.add(
                            RateHistoryEntry(
                                id = nextId++,
                                workerId = workerId,
                                rate = rate,
                                effectiveFrom = date,
                                note = note
                            )
                        )
                    }
                }
            }

            return AccountingImportResult(newAdvances, newRates, skipped)
        }
    }

    // =========================================================================
    // 4. ADVANCES EXPORT (avansy_YYYY_MM.xlsx / avansy_all.xlsx)
    // =========================================================================

    fun exportAdvancesBytes(
        advances: List<Advance>,
        workers: List<Worker>,
        companyName: String,
        responsiblePerson: String,
        periodLabel: String,
        workerLabel: String
    ): ByteArray {
        val wb = XSSFWorkbook()
        wb.use {
            val sheet = wb.createSheet("Авансы")
            sheet.createFreezePane(0, 3)

            val dataFormat = wb.createDataFormat()
            val moneyFmt = dataFormat.getFormat("#,##0.00")

            val titleStyle = createStyle(wb, rgb(0x15, 0x26, 0x3A), bold = true, fontSize = 13, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.LEFT, borders = false)
            val subtitleStyle = createStyle(wb, rgb(0xE7, 0xEF, 0xF7), bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, borders = false)
            val headerStyle = createStyle(wb, rgb(0x2F, 0x54, 0x96), bold = true, fontSize = 10, fontColor = IndexedColors.WHITE, align = HorizontalAlignment.CENTER, wrap = true)
            val centerStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.CENTER)
            val textStyle = createStyle(wb, null, bold = false, fontSize = 10, align = HorizontalAlignment.LEFT, wrap = true)
            val amountStyle = createStyle(wb, rgb(0xFF, 0xF3, 0xDC), bold = true, fontSize = 10, fontColor = IndexedColors.BROWN, align = HorizontalAlignment.RIGHT).apply {
                this.dataFormat = moneyFmt
            }
            val totalLabelStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, align = HorizontalAlignment.RIGHT)
            val totalBlankStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 10, align = HorizontalAlignment.CENTER)
            val totalAmountStyle = createStyle(wb, rgb(0xF0, 0xF4, 0xF8), bold = true, fontSize = 11, fontColor = IndexedColors.BROWN, align = HorizontalAlignment.RIGHT).apply {
                this.dataFormat = moneyFmt
            }

            val headers = listOf("№", "Дата", "Сотрудник", "Сумма", "Валюта", "Способ оплаты", "Комментарий")

            val titleRow = sheet.createRow(0).apply { heightInPoints = 28f }
            setCell(titleRow, 0, "  ${companyName.uppercase(ruLocale)}  •  ВЕДОМОСТЬ АВАНСОВ", titleStyle)
            sheet.addMergedRegion(CellRangeAddress(0, 0, 0, headers.lastIndex))

            val subRow = sheet.createRow(1).apply { heightInPoints = 20f }
            setCell(
                subRow,
                0,
                "  Фирма: $companyName  •  Ответственный: $responsiblePerson  •  Период: $periodLabel  •  " +
                    "Сотрудник: $workerLabel  •  Записей: ${advances.size}  •  Выгружено: ${DateUtils.todayRu()}",
                subtitleStyle
            )
            sheet.addMergedRegion(CellRangeAddress(1, 1, 0, headers.lastIndex))

            val hdrRow = sheet.createRow(2).apply { heightInPoints = 25f }
            headers.forEachIndexed { i, title -> setCell(hdrRow, i, title, headerStyle) }

            val workersById = workers.associateBy { it.id }
            val sorted = advances.sortedWith(
                compareByDescending<Advance> { DateUtils.parseRuDate(it.date) ?: LocalDate.MIN }
                    .thenByDescending { it.id }
            )

            sorted.forEachIndexed { idx, adv ->
                val r = sheet.createRow(3 + idx).apply { heightInPoints = 21f }
                val resolvedName = adv.workerName.ifBlank { workersById[adv.workerId]?.fullName ?: "ID #${adv.workerId}" }
                setNumCell(r, 0, (idx + 1).toDouble(), centerStyle)
                setCell(r, 1, adv.date, centerStyle)
                setCell(r, 2, resolvedName, textStyle)
                setNumCell(r, 3, adv.amount, amountStyle)
                setCell(r, 4, adv.currency, centerStyle)
                setCell(r, 5, adv.paymentMethod, centerStyle)
                setCell(r, 6, adv.comment, textStyle)
            }

            val totRowIdx = 3 + sorted.size
            val totRow = sheet.createRow(totRowIdx).apply { heightInPoints = 24f }
            setCell(totRow, 0, "", totalBlankStyle)
            setCell(totRow, 1, "", totalBlankStyle)
            setCell(totRow, 2, "ИТОГО (${sorted.size} зап.):", totalLabelStyle)
            if (sorted.isNotEmpty()) {
                totRow.createCell(3).apply {
                    cellFormula = "SUM(D4:D${3 + sorted.size})"
                    cellStyle = totalAmountStyle
                }
            } else {
                setNumCell(totRow, 3, 0.0, totalAmountStyle)
            }
            val mainCurrency = sorted.firstOrNull()?.currency ?: "zł"
            setCell(totRow, 4, mainCurrency, totalBlankStyle)
            setCell(totRow, 5, "", totalBlankStyle)
            setCell(totRow, 6, "", totalBlankStyle)

            wb.forceFormulaRecalculation = true

            listOf(6, 13, 28, 14, 9, 17, 32).forEachIndexed { i, w -> sheet.setColumnWidth(i, w * 256) }
            sheet.printSetup.landscape = false
            sheet.fitToPage = true
            sheet.printSetup.fitWidth = 1
            sheet.printSetup.fitHeight = 0

            return writeWorkbook(wb)
        }
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    private data class SimpleSalaryPayment(
        val workerId: Long,
        val workerName: String,
        val date: String,
        val amount: Double,
        val comment: String
    )

    private fun parseSalaryPaymentsList(element: JsonElement?): List<SimpleSalaryPayment> {
        val array = element as? JsonArray ?: return emptyList()
        return array.mapNotNull { item ->
            val obj = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val workerId = obj["workerId"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
            val amount = obj["amount"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            SimpleSalaryPayment(
                workerId = workerId,
                workerName = obj["workerName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                date = obj["date"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                amount = amount,
                comment = obj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            )
        }
    }

    private fun parseYearMonthFromFilename(fileName: String): YearMonth? {
        val match = Regex("(\\d{4})_(\\d{2})").find(fileName) ?: return null
        val y = match.groupValues[1].toIntOrNull() ?: return null
        val m = match.groupValues[2].toIntOrNull() ?: return null
        return runCatching { YearMonth.of(y, m) }.getOrNull()
    }

    private fun parseYearMonthFromHeader(header: String): YearMonth? {
        val yearMatch = Regex("\\b(20\\d{2})\\b").find(header) ?: return null
        val year = yearMatch.groupValues[1].toIntOrNull() ?: return null
        val lower = header.lowercase(ruLocale)
        val months = mapOf(
            "январ" to 1, "stycze" to 1, "styczn" to 1,
            "феврал" to 2, "luty" to 2, "luteg" to 2,
            "март" to 3, "marze" to 3, "marc" to 3,
            "апрел" to 4, "kwiecie" to 4, "kwietn" to 4,
            "май" to 5, "мая" to 5, "maj" to 5,
            "июн" to 6, "czerwie" to 6, "czerwc" to 6,
            "июл" to 7, "lipie" to 7, "lipc" to 7,
            "август" to 8, "sierpie" to 8, "sierpn" to 8,
            "сентябр" to 9, "wrzesie" to 9, "wrześn" to 9,
            "октябр" to 10, "październik" to 10,
            "ноябр" to 11, "listopad" to 11,
            "декабр" to 12, "grudzie" to 12, "grudn" to 12
        )
        val monthNum = months.entries.firstOrNull { lower.contains(it.key) }?.value ?: return null
        return runCatching { YearMonth.of(year, monthNum) }.getOrNull()
    }

    private fun parseAttendanceCell(raw: String, cell: Cell): Pair<Double?, String?>? {
        if (cell.cellType == CellType.NUMERIC) {
            val v = cell.numericCellValue
            return if (v > 0.0) v to null else null
        }
        val up = raw.uppercase(ruLocale)
        return when (up) {
            "В", "W", "DAY_OFF" -> null to AttendanceStatus.DAY_OFF
            "Б", "CH", "SICK" -> null to AttendanceStatus.SICK
            "Н", "N", "ABSENT" -> null to AttendanceStatus.ABSENT
            "О", "U", "VACATION" -> null to AttendanceStatus.VACATION
            else -> {
                val hours = DateUtils.parseFlexibleDouble(raw)
                if (hours != null && hours > 0.0 && hours <= 24.0) hours to null else null
            }
        }
    }

    private fun cellText(cell: Cell?): String = if (cell == null) "" else formatter.formatCellValue(cell)

    private fun setCell(row: org.apache.poi.ss.usermodel.Row, col: Int, value: String, style: CellStyle) {
        row.createCell(col).apply {
            setCellValue(value)
            cellStyle = style
        }
    }

    private fun setNumCell(row: org.apache.poi.ss.usermodel.Row, col: Int, value: Double, style: CellStyle) {
        row.createCell(col).apply {
            setCellValue(value)
            cellStyle = style
        }
    }

    private fun rgb(r: Int, g: Int, b: Int): XSSFColor =
        XSSFColor(byteArrayOf(r.toByte(), g.toByte(), b.toByte()), null)

    private fun createStyle(
        wb: XSSFWorkbook,
        fillColor: XSSFColor?,
        bold: Boolean,
        fontSize: Int,
        fontColor: IndexedColors = IndexedColors.BLACK,
        align: HorizontalAlignment = HorizontalAlignment.LEFT,
        wrap: Boolean = false,
        borders: Boolean = true
    ): XSSFCellStyle {
        val style = wb.createCellStyle()
        val font: XSSFFont = wb.createFont().apply {
            fontName = "Calibri"
            fontHeightInPoints = fontSize.toShort()
            this.bold = bold
            color = fontColor.index
        }
        style.setFont(font)
        if (fillColor != null) {
            style.setFillForegroundColor(fillColor)
            style.fillPattern = FillPatternType.SOLID_FOREGROUND
        }
        style.alignment = align
        style.verticalAlignment = VerticalAlignment.CENTER
        style.wrapText = wrap
        if (borders) {
            style.borderTop = BorderStyle.THIN
            style.borderBottom = BorderStyle.THIN
            style.borderLeft = BorderStyle.THIN
            style.borderRight = BorderStyle.THIN
            style.topBorderColor = IndexedColors.GREY_25_PERCENT.index
            style.bottomBorderColor = IndexedColors.GREY_25_PERCENT.index
            style.leftBorderColor = IndexedColors.GREY_25_PERCENT.index
            style.rightBorderColor = IndexedColors.GREY_25_PERCENT.index
        }
        return style
    }

    private fun writeWorkbook(wb: XSSFWorkbook): ByteArray {
        val out = ByteArrayOutputStream()
        wb.write(out)
        return out.toByteArray()
    }
}
