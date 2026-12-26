package lb.kiral.qayd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Balances per currency, the totals of the whole file, and the order of one customer's timeline. */
class LedgerTest {

    private val ahmed = Customer("c1", "أحمد", createdAt = 3L)
    private val ali = Customer("c2", "علي", createdAt = 2L)
    private val sami = Customer("c3", "سامي", createdAt = 1L)

    private val entries = listOf(
        Entry("e1", "c1", EntryKind.DEBT, 30000L, Currency.USD, "2026-12-02"),
        Entry("e2", "c1", EntryKind.DEBT, 20000L, Currency.USD, "2026-12-10"),
        Entry("e3", "c1", EntryKind.PAYMENT, 10000L, Currency.USD, "2026-12-15"),
        Entry("e4", "c1", EntryKind.DEBT, 130000000L, Currency.LBP, "2026-12-18"),
        Entry("e5", "c1", EntryKind.PAYMENT, 70000000L, Currency.LBP, "2026-12-20"),
        Entry("e6", "c2", EntryKind.DEBT, 12000L, Currency.USD, "2026-12-21"),
        Entry("e7", "c3", EntryKind.DEBT, 5000L, Currency.USD, "2026-12-22"),
        Entry("e8", "c3", EntryKind.PAYMENT, 5000L, Currency.USD, "2026-12-23")
    )

    @Test
    fun balanceIsDebtsMinusPaymentsPerCurrency() {
        val balance = Balances.balance("c1", entries)
        assertEquals(40000L, balance.usd)
        assertEquals(60000000L, balance.lbp)
        assertEquals(50000L, balance.usdDebts)
        assertEquals(10000L, balance.usdPayments)
        assertEquals(130000000L, balance.lbpDebts)
        assertEquals(70000000L, balance.lbpPayments)
    }

    @Test
    fun oneCurrencyNeverLeaksIntoTheOther() {
        val balance = Balances.balance("c2", entries)
        assertEquals(12000L, balance.usd)
        assertEquals(0L, balance.lbp)
    }

    @Test
    fun aCustomerWhoPaidEverythingOwesNothing() {
        val balance = Balances.balance("c3", entries)
        assertEquals(0L, balance.usd)
        assertTrue(!balance.owesSomething)
    }

    @Test
    fun totalsAddEveryCustomerApartPerCurrency() {
        val totals = Balances.totals(listOf(ahmed, ali, sami), entries)
        assertEquals(52000L, totals.usd)
        assertEquals(60000000L, totals.lbp)
        assertEquals(2, totals.owing)
    }

    @Test
    fun anOverpaymentShowsAsANegativeBalance() {
        val extra = entries + Entry("e9", "c2", EntryKind.PAYMENT, 20000L, Currency.USD, "2026-12-24")
        val balance = Balances.balance("c2", extra)
        assertEquals(-8000L, balance.usd)
        assertTrue(!balance.owesSomething)
    }

    @Test
    fun timelineIsNewestFirstWithDebtsAndPaymentsTogether() {
        val timeline = Balances.timeline("c1", entries)
        assertEquals(listOf("e5", "e4", "e3", "e2", "e1"), timeline.map { it.id })
    }

    @Test
    fun sameDayFallsBackToWhenItWasWritten() {
        val sameDay = listOf(
            Entry("a", "c1", EntryKind.DEBT, 100L, Currency.USD, "2026-12-20", createdAt = 1L),
            Entry("b", "c1", EntryKind.PAYMENT, 100L, Currency.USD, "2026-12-20", createdAt = 2L)
        )
        assertEquals(listOf("b", "a"), Balances.timeline("c1", sameDay).map { it.id })
    }

    @Test
    fun theFileShowsTheDateOfTheLastDebtNotTheLastPayment() {
        assertEquals("2026-12-18", Balances.lastDebtDate("c1", entries))
        assertNull(Balances.lastDebtDate("missing", entries))
    }
}
