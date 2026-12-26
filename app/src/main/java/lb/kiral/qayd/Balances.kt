package lb.kiral.qayd

/**
 * The arithmetic of the file: what one customer owes, what the whole shop is owed, and the order
 * the timeline is read in. Currencies are counted apart and never added to each other.
 */
object Balances {

    data class Totals(val usd: Long, val lbp: Long, val owing: Int)

    data class CustomerBalance(
        val usd: Long,
        val lbp: Long,
        val usdDebts: Long,
        val usdPayments: Long,
        val lbpDebts: Long,
        val lbpPayments: Long
    ) {
        val owesSomething: Boolean get() = usd > 0 || lbp > 0
    }

    fun balance(customerId: String, entries: List<Entry>): CustomerBalance {
        var usdDebts = 0L
        var usdPayments = 0L
        var lbpDebts = 0L
        var lbpPayments = 0L
        for (entry in entries) {
            if (entry.customerId != customerId) continue
            when (entry.currency) {
                Currency.USD -> if (entry.kind == EntryKind.DEBT) usdDebts += entry.amount else usdPayments += entry.amount
                Currency.LBP -> if (entry.kind == EntryKind.DEBT) lbpDebts += entry.amount else lbpPayments += entry.amount
            }
        }
        return CustomerBalance(
            usd = usdDebts - usdPayments,
            lbp = lbpDebts - lbpPayments,
            usdDebts = usdDebts,
            usdPayments = usdPayments,
            lbpDebts = lbpDebts,
            lbpPayments = lbpPayments
        )
    }

    /**
     * The customers who promised a day and let it pass while still owing something. A promise lives
     * on the customer's own record; the money is what those customers still owe, counted apart in
     * each currency.
     */
    data class Overdue(
        val customers: List<Customer>,
        val usd: Long,
        val lbp: Long
    ) {
        val count: Int get() = customers.size
        val isEmpty: Boolean get() = customers.isEmpty()
    }

    fun overdue(customers: List<Customer>, entries: List<Entry>, today: String): Overdue {
        val late = ArrayList<Customer>()
        var usd = 0L
        var lbp = 0L
        for (customer in customers) {
            val promise = customer.promiseDate
            if (promise.isBlank() || promise >= today) continue
            val balance = balance(customer.id, entries)
            if (balance.usd <= 0L && balance.lbp <= 0L) continue
            late += customer
            if (balance.usd > 0L) usd += balance.usd
            if (balance.lbp > 0L) lbp += balance.lbp
        }
        // The longest wait first: that is the one to chase.
        return Overdue(late.sortedBy { it.promiseDate }, usd = usd, lbp = lbp)
    }

    /** How many days past his promise a customer is, or 0 when he is not late. */
    fun daysLate(promiseDate: String, today: String): Long {
        val promise = QDate.parse(promiseDate) ?: return 0L
        val now = QDate.parse(today) ?: return 0L
        return java.time.temporal.ChronoUnit.DAYS.between(promise, now).coerceAtLeast(0L)
    }

    /** The whole file: the two totals, and how many customers still owe something. */
    fun totals(customers: List<Customer>, entries: List<Entry>): Totals {
        var usd = 0L
        var lbp = 0L
        var owing = 0
        for (customer in customers) {
            val balance = balance(customer.id, entries)
            usd += balance.usd
            lbp += balance.lbp
            if (balance.owesSomething) owing++
        }
        return Totals(usd = usd, lbp = lbp, owing = owing)
    }

    /** One timeline per customer, newest first: a debt and a payment sit next to each other. */
    fun timeline(customerId: String, entries: List<Entry>): List<Entry> =
        entries.filter { it.customerId == customerId }
            .sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.createdAt })

    /** The date of the customer's newest debt, which is what the file shows on the row. */
    fun lastDebtDate(customerId: String, entries: List<Entry>): String? =
        entries.filter { it.customerId == customerId && it.kind == EntryKind.DEBT }
            .maxWithOrNull(compareBy<Entry> { it.date }.thenBy { it.createdAt })
            ?.date
}
