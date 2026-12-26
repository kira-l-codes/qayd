package lb.kiral.qayd

import java.time.YearMonth

/** The stretch of time a report is read over. */
enum class ReportPeriod(val labelAr: String) {
    MONTH("هذا الشهر"),
    QUARTER("آخر ٣ أشهر"),
    ALL("الكل");

    /** The first day the period covers, or null when it covers everything ever written. */
    fun startIso(today: String): String? {
        val date = QDate.parse(today) ?: return null
        return when (this) {
            MONTH -> date.withDayOfMonth(1).toString()
            QUARTER -> date.minusMonths(2).withDayOfMonth(1).toString()
            ALL -> null
        }
    }
}

/**
 * What the reports page is made of: what the shop is owed and what came in, which categories carry
 * the debts, who owes the most, and whether collection is keeping up month by month. Currencies are
 * counted apart everywhere, never added to each other.
 */
object Reports {

    data class Summary(
        val owedUsd: Long,
        val owedLbp: Long,
        val owingCount: Int,
        val collectedUsd: Long,
        val collectedLbp: Long
    )

    data class MonthLine(
        val month: YearMonth,
        val debtUsd: Long,
        val payUsd: Long,
        val debtLbp: Long,
        val payLbp: Long
    ) {
        val label: String get() = "${month.monthValue.toString().padStart(2, '0')}/${month.year}"
    }

    data class TopDebtor(val customer: Customer, val usd: Long, val lbp: Long)

    /** The movements inside the period, both debts and payments. */
    fun inPeriod(entries: List<Entry>, period: ReportPeriod, today: String): List<Entry> {
        val start = period.startIso(today) ?: return entries.filter { it.date <= today }
        return entries.filter { it.date >= start && it.date <= today }
    }

    /** What is owed now, and what was collected this month, whichever period is on screen. */
    fun summary(customers: List<Customer>, entries: List<Entry>, today: String): Summary {
        val totals = Balances.totals(customers, entries)
        val monthStart = ReportPeriod.MONTH.startIso(today)
        val collected = entries.filter {
            it.kind == EntryKind.PAYMENT && it.date <= today && (monthStart == null || it.date >= monthStart)
        }
        return Summary(
            owedUsd = totals.usd,
            owedLbp = totals.lbp,
            owingCount = totals.owing,
            collectedUsd = collected.filter { it.currency == Currency.USD }.sumOf { it.amount },
            collectedLbp = collected.filter { it.currency == Currency.LBP }.sumOf { it.amount }
        )
    }

    /** New debt against payments, month by month, oldest first. */
    fun months(entries: List<Entry>, today: String, count: Int = 6): List<MonthLine> {
        val date = QDate.parse(today) ?: return emptyList()
        val thisMonth = YearMonth.from(date)
        return (0 until count).map { back ->
            val month = thisMonth.minusMonths(back.toLong())
            val inside = entries.filter { entry ->
                QDate.parse(entry.date)?.let { YearMonth.from(it) } == month
            }
            val debts = inside.filter { it.kind == EntryKind.DEBT }
            val payments = inside.filter { it.kind == EntryKind.PAYMENT }
            MonthLine(
                month = month,
                debtUsd = debts.filter { it.currency == Currency.USD }.sumOf { it.amount },
                payUsd = payments.filter { it.currency == Currency.USD }.sumOf { it.amount },
                debtLbp = debts.filter { it.currency == Currency.LBP }.sumOf { it.amount },
                payLbp = payments.filter { it.currency == Currency.LBP }.sumOf { it.amount }
            )
        }.reversed()
            // Months before the shop wrote anything are not worth six empty rows.
            .dropWhile { it.debtUsd == 0L && it.payUsd == 0L && it.debtLbp == 0L && it.payLbp == 0L }
    }

    /** The customers who owe the most: dollars first, then lira, and never converted. */
    fun topDebtors(customers: List<Customer>, entries: List<Entry>, limit: Int = 5): List<TopDebtor> =
        customers.mapNotNull { customer ->
            val balance = Balances.balance(customer.id, entries)
            if (balance.usd <= 0L && balance.lbp <= 0L) {
                null
            } else {
                TopDebtor(customer, balance.usd.coerceAtLeast(0L), balance.lbp.coerceAtLeast(0L))
            }
        }
            .sortedWith(compareByDescending<TopDebtor> { it.usd }.thenByDescending { it.lbp })
            .take(limit)

    /** The debts of the period, grouped by the category they were given. */
    fun byCategory(entries: List<Entry>, categories: List<String>): List<CategoryReport> {
        val names = LinkedHashSet<String>(categories)
        for (entry in entries) if (entry.kind == EntryKind.DEBT && entry.category.isNotBlank()) names += entry.category
        val reports = ArrayList<CategoryReport>()
        for (name in names) {
            val debts = entries.filter { it.kind == EntryKind.DEBT && it.category == name }
            // A category with nothing in this period is not a line he has to read past.
            if (debts.isEmpty()) continue
            reports += CategoryReport(
                name = name,
                count = debts.size,
                usd = debts.filter { it.currency == Currency.USD }.sumOf { it.amount },
                lbp = debts.filter { it.currency == Currency.LBP }.sumOf { it.amount }
            )
        }
        val loose = entries.filter { it.kind == EntryKind.DEBT && it.category.isBlank() }
        if (loose.isNotEmpty()) {
            reports += CategoryReport(
                name = "",
                count = loose.size,
                usd = loose.filter { it.currency == Currency.USD }.sumOf { it.amount },
                lbp = loose.filter { it.currency == Currency.LBP }.sumOf { it.amount }
            )
        }
        return reports
    }
}
