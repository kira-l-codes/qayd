package lb.kiral.qayd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The money maths the whole app rests on: reading what he types, and writing it back. */
class MoneyTest {

    @Test
    fun readsGroupedAmounts() {
        assertEquals(130000000L, Money.parse("1,300,000"))
        assertEquals(30000L, Money.parse("300"))
        assertEquals(0L, Money.parse("0"))
    }

    @Test
    fun readsDecimals() {
        assertEquals(1250L, Money.parse("12.5"))
        assertEquals(1255L, Money.parse("12.55"))
        assertEquals(5L, Money.parse("0.05"))
        assertEquals(1250L, Money.parse("12,50".replace(',', '.')))
    }

    @Test
    fun refusesWhatIsNotMoney() {
        assertNull(Money.parse(""))
        assertNull(Money.parse("   "))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse("12.345"))
        assertNull(Money.parse("1.2.3"))
        assertNull(Money.parse("-5"))
    }

    @Test
    fun writesLiraWithSeparators() {
        assertEquals("1,300,000", Money.format(130000000L, Currency.LBP))
        assertEquals("999,999,999", Money.format(99999999900L, Currency.LBP))
        assertEquals("700", Money.format(70000L, Currency.LBP))
    }

    @Test
    fun writesDollarsAndCents() {
        assertEquals("1,234.56", Money.format(123456L, Currency.USD))
        assertEquals("12.5", Money.format(1250L, Currency.USD))
        assertEquals("12", Money.format(1200L, Currency.USD))
    }

    @Test
    fun displaysEachCurrencyItsOwnWay() {
        assertEquals("$1,300", Money.display(130000L, Currency.USD))
        assertEquals("1,300,000 ل.ل", Money.display(130000000L, Currency.LBP))
    }

    @Test
    fun displaysANegativeBalance() {
        assertEquals("-$12.5", Money.display(-1250L, Currency.USD))
        assertEquals("-1,000 ل.ل", Money.display(-100000L, Currency.LBP))
    }

    @Test
    fun groupsWhatIsBeingTyped() {
        assertEquals("1,300,000", Money.formatInput("1300000"))
        assertEquals("1,300,000.5", Money.formatInput("1300000.5"))
        assertEquals("0.", Money.formatInput("."))
        assertEquals("", Money.formatInput(""))
    }

    @Test
    fun editingAnAmountKeepsItsValue() {
        for (amount in listOf(0L, 5L, 1250L, 1200L, 130000000L, 99999999900L)) {
            assertEquals(amount, Money.parse(Money.editText(amount)))
        }
    }

    @Test
    fun refusesAmountsTooLargeToHold() {
        assertNull(Money.parse("99999999999999999999"))
    }
}
