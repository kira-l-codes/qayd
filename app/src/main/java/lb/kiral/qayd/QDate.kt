package lb.kiral.qayd

import java.time.LocalDate

/** Dates are written as numbers only: 26/12/2026, never a month name. */
object QDate {

    fun todayIso(): String = LocalDate.now().toString()

    fun parse(iso: String): LocalDate? = runCatching { LocalDate.parse(iso) }.getOrNull()

    /** "2026-12-26" -> "26/12/2026". Anything unreadable is shown as it came. */
    fun format(iso: String): String {
        val date = parse(iso) ?: return iso
        val day = date.dayOfMonth.toString().padStart(2, '0')
        val month = date.monthValue.toString().padStart(2, '0')
        return "$day/$month/${date.year}"
    }

    fun iso(year: Int, month: Int, day: Int): String =
        LocalDate.of(year, month, day).toString()

    /** The timestamp the file shows next to a backup, as a date. */
    fun stamp(millis: Long): String {
        if (millis <= 0L) return ""
        val date = java.time.Instant.ofEpochMilli(millis)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
        return format(date.toString())
    }
}
