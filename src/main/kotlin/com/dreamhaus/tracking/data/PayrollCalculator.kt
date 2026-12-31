package com.dreamhaus.tracking.data

import com.dreamhaus.tracking.model.Advance
import com.dreamhaus.tracking.model.AttendanceEntry
import com.dreamhaus.tracking.model.AttendanceStatus
import com.dreamhaus.tracking.model.RateHistoryEntry
import com.dreamhaus.tracking.model.Worker
import com.dreamhaus.tracking.model.WorkerDisplay
import com.dreamhaus.tracking.model.WorkerMonthSummary
import java.time.LocalDate
import java.time.YearMonth

object PayrollCalculator {

    fun buildDisplayWorkers(
        workers: List<Worker>,
        attendance: List<AttendanceEntry>,
        advances: List<Advance>,
        rateHistory: List<RateHistoryEntry>,
        includeArchivedPlaceholders: Boolean
    ): List<WorkerDisplay> {
        val sorted = workers.sortedWith(compareBy<Worker> { it.orderIndex }.thenBy { it.id })
        val primary = sorted.map {
            WorkerDisplay(
                id = it.id,
                orderIndex = it.orderIndex,
                fullName = it.fullName,
                position = it.position,
                hourlyRate = it.hourlyRate,
                isActive = it.isActive,
                isArchivedPlaceholder = false
            )
        }
        if (!includeArchivedPlaceholders) return primary

        val knownIds = sorted.map { it.id }.toSet()
        val namesById = mutableMapOf<Long, String>()
        advances.sortedBy { it.id }.forEach { adv ->
            if (adv.workerName.isNotBlank()) {
                namesById[adv.workerId] = adv.workerName
            }
        }

        val orphanIds = buildSet {
            attendance.forEach { if (it.workerId !in knownIds) add(it.workerId) }
            advances.forEach { if (it.workerId !in knownIds) add(it.workerId) }
            rateHistory.forEach { if (it.workerId !in knownIds) add(it.workerId) }
        }.sorted()

        val placeholders = orphanIds.mapIndexed { idx, id ->
            val fallbackRate = rateHistory
                .filter { it.workerId == id }
                .sortedWith(compareBy({ DateUtils.parseRuDate(it.effectiveFrom) ?: LocalDate.MIN }, { it.id }))
                .lastOrNull()
                ?.rate ?: 0.0
            WorkerDisplay(
                id = id,
                orderIndex = 10_000 + idx,
                fullName = namesById[id] ?: "Архив #$id",
                position = "архив / не в списке",
                hourlyRate = fallbackRate,
                isActive = false,
                isArchivedPlaceholder = true
            )
        }

        return primary + placeholders
    }

    fun effectiveRateOn(
        workerId: Long,
        date: LocalDate,
        fallbackRate: Double,
        ratesByWorker: Map<Long, List<Pair<LocalDate, RateHistoryEntry>>>
    ): Double {
        val entries = ratesByWorker[workerId].orEmpty()
        var best: Double? = null
        for ((effectiveDate, entry) in entries) {
            if (!effectiveDate.isAfter(date)) {
                best = entry.rate
            } else {
                break
            }
        }
        return best ?: fallbackRate
    }

    fun prepareRatesIndex(rateHistory: List<RateHistoryEntry>): Map<Long, List<Pair<LocalDate, RateHistoryEntry>>> {
        return rateHistory
            .mapNotNull { entry ->
                val date = DateUtils.parseRuDate(entry.effectiveFrom) ?: return@mapNotNull null
                entry.workerId to (date to entry)
            }
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
            .mapValues { (_, list) ->
                list.sortedWith(compareBy<Pair<LocalDate, RateHistoryEntry>> { it.first }.thenBy { it.second.id })
            }
    }

    fun calculateMonthSummaries(
        yearMonth: YearMonth,
        displayWorkers: List<WorkerDisplay>,
        attendance: List<AttendanceEntry>,
        advances: List<Advance>,
        rateHistory: List<RateHistoryEntry>
    ): List<WorkerMonthSummary> {
        val ratesIndex = prepareRatesIndex(rateHistory)
        val monthAttendance = attendance
            .filter { it.year == yearMonth.year && it.month == yearMonth.monthValue }
            .groupBy { it.workerId }

        val monthAdvances = advances
            .filter {
                val parsed = DateUtils.parseRuDate(it.date)
                parsed != null && parsed.year == yearMonth.year && parsed.monthValue == yearMonth.monthValue
            }
            .groupBy { it.workerId }

        return displayWorkers.map { worker ->
            val rows = monthAttendance[worker.id].orEmpty()
            var totalHours = 0.0
            var workedDays = 0
            var sickDays = 0
            var dayOffDays = 0
            var earned = 0.0

            for (row in rows) {
                when (row.status) {
                    AttendanceStatus.SICK -> sickDays++
                    AttendanceStatus.DAY_OFF -> dayOffDays++
                }
                val h = row.hours ?: 0.0
                if (h > 0.0) {
                    workedDays++
                    totalHours += h
                    val date = runCatching { LocalDate.of(row.year, row.month, row.day) }.getOrNull()
                    val rate = if (date != null) {
                        effectiveRateOn(worker.id, date, worker.hourlyRate, ratesIndex)
                    } else {
                        worker.hourlyRate
                    }
                    earned += h * rate
                }
            }

            val advancesSum = monthAdvances[worker.id].orEmpty().sumOf { it.amount }

            WorkerMonthSummary(
                worker = worker,
                totalHours = totalHours,
                workedDays = workedDays,
                sickDays = sickDays,
                dayOffDays = dayOffDays,
                earnedAmount = earned,
                advancesAmount = advancesSum
            )
        }
    }
}
