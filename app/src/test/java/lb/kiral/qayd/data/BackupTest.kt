package lb.kiral.qayd.data

import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A backup goes out as one file, and comes back without throwing anything away. */
class BackupTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = Store(folder.newFolder())

    private fun ledger() = Ledger(
        customers = listOf(
            Customer("c1", "أحمد", "70123456", "", 3L),
            Customer("c2", "علي", "", "", 2L)
        ),
        entries = listOf(
            Entry("e1", "c1", EntryKind.DEBT, 30000L, Currency.USD, "2026-12-02", "", 5L),
            Entry("e2", "c2", EntryKind.DEBT, 130000000L, Currency.LBP, "2026-12-18", "بطارية", 6L)
        )
    )

    @Test
    fun aBackupReadsBackAsTheSameFile() {
        val text = Backup.exportJson(ledger(), 1700000000000L, store())
        val parsed = Backup.parse(text)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.customers.size)
        assertEquals(2, parsed.entries.size)
        assertEquals("بطارية", parsed.entries.first { it.id == "e2" }.note)
        assertEquals(Currency.LBP, parsed.entries.first { it.id == "e2" }.currency)
    }

    @Test
    fun aFileThatIsNotOursIsRefused() {
        assertNull(Backup.parse("{\"customers\":[]}"))
        assertNull(Backup.parse("hello"))
        assertNull(Backup.parse("{\"format\":99,\"app\":\"qayd\",\"customers\":[],\"entries\":[]}"))
    }

    @Test
    fun importingAddsWhatIsMissingAndKeepsWhatIsHere() {
        val here = ledger()
        val incoming = Ledger(
            customers = listOf(
                Customer("c1", "أحمد صبّاح", "70123456", "قهوة", 3L),
                Customer("c3", "مروان", "", "", 1L)
            ),
            entries = listOf(
                Entry("e1", "c1", EntryKind.DEBT, 30000L, Currency.USD, "2026-12-02", "", 5L),
                Entry("e3", "c3", EntryKind.DEBT, 240000000L, Currency.LBP, "2026-12-22", "", 7L)
            )
        )
        val (merged, counts) = Backup.merge(here, incoming)
        assertEquals(3, merged.customers.size)
        assertEquals(3, merged.entries.size)
        assertEquals(1, counts.customersAdded)
        assertEquals(1, counts.customersSkipped)
        assertEquals(1, counts.entriesAdded)
        assertEquals(1, counts.entriesSkipped)
        // What is already on the phone keeps its own words.
        assertEquals("أحمد", merged.customers.first { it.id == "c1" }.name)
    }

    @Test
    fun importingTheSameFileTwiceChangesNothing() {
        val here = ledger()
        val (merged, counts) = Backup.merge(here, ledger())
        assertEquals(0, counts.total)
        assertEquals(here.customers.size, merged.customers.size)
    }

    @Test
    fun importingAnOlderCopyDoesNotUndoNewerAmounts() {
        val here = ledger().copy(
            entries = listOf(Entry("e1", "c1", EntryKind.DEBT, 45000L, Currency.USD, "2026-12-02", "", 5L))
        )
        val older = ledger()
        val (merged, counts) = Backup.merge(here, older)
        assertEquals(45000L, merged.entries.first { it.id == "e1" }.amount)
        // e2 is not on the phone yet, so it is the one thing the older copy still brings.
        assertEquals(1, counts.entriesAdded)
    }

    @Test
    fun aLooseEntryBringsItsCustomerWithIt() {
        val here = Ledger(customers = emptyList(), entries = emptyList())
        val incoming = ledger()
        val (merged, counts) = Backup.merge(here, incoming)
        assertEquals(2, counts.customersAdded)
        assertEquals(2, counts.entriesAdded)
        assertEquals(2, merged.customers.size)
    }
}
