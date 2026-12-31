package com.dreamhaus.tracking.data

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object DateUtils {
    private val ruDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss")
    private val ruLocale: Locale = Locale("ru", "RU")

    private val ruMonths = arrayOf(
        "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
    )

    fun parseRuDate(value: String): LocalDate? =
        runCatching { LocalDate.parse(value.trim(), ruDateFormatter) }.getOrNull()

    fun formatRuDate(date: LocalDate): String = date.format(ruDateFormatter)

    fun todayRu(): String = LocalDate.now().format(ruDateFormatter)

    fun formatTimestamp(epochMs: Long): String {
        if (epochMs <= 0L) return "—"
        return Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .toLocalDateTime()
            .format(dateTimeFormatter)
    }

    fun monthNameRu(month: Int): String = ruMonths[(month - 1).coerceIn(0, 11)]

    fun formatMonthTitle(yearMonth: YearMonth): String =
        "${monthNameRu(yearMonth.monthValue)} ${yearMonth.year}"

    fun shortDayOfWeek(date: LocalDate): String = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "Пн"
        DayOfWeek.TUESDAY -> "Вт"
        DayOfWeek.WEDNESDAY -> "Ср"
        DayOfWeek.THURSDAY -> "Чт"
        DayOfWeek.FRIDAY -> "Пт"
        DayOfWeek.SATURDAY -> "Сб"
        DayOfWeek.SUNDAY -> "Вс"
    }

    fun isWeekend(date: LocalDate): Boolean =
        date.dayOfWeek.value == 6 || date.dayOfWeek.value == 7

    fun formatHours(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    fun formatMoney(value: Double, currency: String = "zł"): String {
        val formatted = if (value % 1.0 == 0.0) {
            String.format(Locale("ru", "RU"), "%,.0f", value)
        } else {
            String.format(Locale("ru", "RU"), "%,.2f", value)
        }
        return if (currency.isBlank()) formatted else "$formatted $currency"
    }

    fun parseFlexibleDouble(raw: String): Double? {
        val normalized = raw.trim().replace(" ", "").replace(',', '.')
        if (normalized.isEmpty()) return null
        return normalized.toDoubleOrNull()
    }
}
