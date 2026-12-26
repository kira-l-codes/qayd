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
