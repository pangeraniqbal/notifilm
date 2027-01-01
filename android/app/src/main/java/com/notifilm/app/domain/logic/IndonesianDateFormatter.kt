package com.notifilm.app.domain.logic

import com.notifilm.app.domain.model.ReleaseDateInfo
import com.notifilm.app.domain.model.ReleasePrecision
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Deterministic Indonesian date & countdown formatter matching the Notifilm Design Guideline.
 * Uses explicit Indonesian names so output is 100% consistent across all Android OEM locales.
 */
object IndonesianDateFormatter {

    private val fullMonths = listOf(
        "Januari", "Februari", "Maret", "April", "Mei", "Juni",
        "Juli", "Agustus", "September", "Oktober", "November", "Desember",
    )

    private val shortMonths = listOf(
        "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
        "Jul", "Agu", "Sep", "Okt", "Nov", "Des",
    )

    fun fullMonthName(month: Int): String =
        fullMonths.getOrElse(month - 1) { "" }

    fun shortMonthName(month: Int): String =
        shortMonths.getOrElse(month - 1) { "" }

    fun shortDayOfWeek(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "Sen"
        DayOfWeek.TUESDAY -> "Sel"
        DayOfWeek.WEDNESDAY -> "Rab"
        DayOfWeek.THURSDAY -> "Kam"
        DayOfWeek.FRIDAY -> "Jum"
        DayOfWeek.SATURDAY -> "Sab"
        DayOfWeek.SUNDAY -> "Min"
    }

    fun toSafeLocalDate(date: ReleaseDateInfo): LocalDate? {
        val year = date.year ?: return null
        val month = date.month ?: return null
        val day = date.day ?: return null
        return runCatching { LocalDate.of(year, month, day) }.getOrNull()
    }

    /**
     * Format for Schedule section headers: e.g. "Januari 2027", "April 2027", "2028".
     */
    fun formatMonthGroupHeader(date: ReleaseDateInfo): String? = when (date.precision) {
        ReleasePrecision.EXACT_DATE, ReleasePrecision.MONTH_YEAR -> {
            val year = date.year ?: return null
            val month = date.month ?: return null
            "${fullMonthName(month)} $year"
        }
        ReleasePrecision.YEAR_ONLY -> date.year?.toString()
        ReleasePrecision.UNKNOWN -> null
    }

    /**
     * Format for Schedule item line: e.g. "Sab, 9 Jan" or "Tanggal menyusul".
     */
    fun formatScheduleDayPrefix(date: ReleaseDateInfo): String = when (date.precision) {
        ReleasePrecision.EXACT_DATE -> {
            val localDate = toSafeLocalDate(date)
            if (localDate != null) {
                "${shortDayOfWeek(localDate.dayOfWeek)}, ${localDate.dayOfMonth} ${shortMonthName(localDate.monthValue)}"
            } else {
                "Tanggal menyusul"
            }
        }
        ReleasePrecision.MONTH_YEAR, ReleasePrecision.YEAR_ONLY -> "Tanggal menyusul"
        ReleasePrecision.UNKNOWN -> "Belum ada tanggal"
    }

    /**
     * Compact release date for Home & Detail cards:
     * - Same year exact date: "9 Jan"
     * - Different year exact date: "9 Jan 2027"
     * - Month/Year: "April 2027"
     * - Year only: "2027"
     */
    fun formatCompactDate(
        date: ReleaseDateInfo,
        today: LocalDate = LocalDate.now(),
        alwaysIncludeYear: Boolean = false,
    ): String? = when (date.precision) {
        ReleasePrecision.EXACT_DATE -> {
            val localDate = toSafeLocalDate(date) ?: return null
            val base = "${localDate.dayOfMonth} ${shortMonthName(localDate.monthValue)}"
            if (alwaysIncludeYear || localDate.year != today.year) "$base ${localDate.year}" else base
        }
        ReleasePrecision.MONTH_YEAR -> {
            val year = date.year ?: return null
            val month = date.month ?: return null
            "${fullMonthName(month)} $year"
        }
        ReleasePrecision.YEAR_ONLY -> date.year?.toString()
        ReleasePrecision.UNKNOWN -> null
    }

    /**
     * Countdown badge persis seperti Desain Guideline: "Hari ini", "Besok", "8 hari", "±3 bln", "2028".
     */
    fun formatCountdownBadge(
        date: ReleaseDateInfo,
        nextEpisodeEpochSec: Long? = null,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String? {
        if (nextEpisodeEpochSec != null && nextEpisodeEpochSec > 0L) {
            val airingDate = Instant.ofEpochSecond(nextEpisodeEpochSec).atZone(zoneId).toLocalDate()
            val days = ChronoUnit.DAYS.between(today, airingDate)
            return formatDayDiff(days)
        }

        return when (date.precision) {
            ReleasePrecision.EXACT_DATE -> {
                val target = toSafeLocalDate(date) ?: return null
                val days = ChronoUnit.DAYS.between(today, target)
                formatDayDiff(days)
            }
            ReleasePrecision.MONTH_YEAR -> {
                val year = date.year ?: return null
                val month = date.month ?: return null
                val approxTarget = runCatching { LocalDate.of(year, month, 1) }.getOrNull() ?: return null
                val months = ChronoUnit.MONTHS.between(today.withDayOfMonth(1), approxTarget)
                when {
                    months <= 0 -> "Bulan ini"
                    months < 12 -> "±$months bln"
                    else -> "$year"
                }
            }
            ReleasePrecision.YEAR_ONLY -> {
                val year = date.year ?: return null
                val yearsDiff = year - today.year
                when {
                    yearsDiff <= 0 -> "Tahun ini"
                    else -> "$year"
                }
            }
            ReleasePrecision.UNKNOWN -> null
        }
    }

    private fun formatDayDiff(days: Long): String = when {
        days <= 0L -> "Hari ini"
        days == 1L -> "Besok"
        days <= 45L -> "$days hari"
        days < 365L -> {
            val approxMonths = ((days + 15L) / 30L).coerceAtLeast(1L)
            "±$approxMonths bln"
        }
        else -> {
            val approxYears = ((days + 180L) / 365L).coerceAtLeast(1L)
            "±$approxYears thn"
        }
    }
}
