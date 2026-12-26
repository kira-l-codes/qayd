package lb.kiral.qayd.data

import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The file on the phone: it comes back exactly as it was written, and a damaged one is never overwritten. */
class StoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun store(dir: File = folder.newFolder()) = Store(dir)

    private fun sample(): Ledger = Ledger(
        customers = listOf(
            Customer("c1", "أحمد صبّاح", "70123456", "قهوة", 3L),
            Customer("c2", "علي حسن", "", "", 2L)
        ),
        entries = listOf(
            Entry("e1", "c1", EntryKind.DEBT, 30000L, Currency.USD, "2026-12-02", "بضاعة", 5L),
            Entry("e2", "c1", EntryKind.PAYMENT, 70000000L, Currency.LBP, "2026-12-20", "", 6L)
        )
    )

    @Test
    fun whatIsSavedComesBackTheSame() {
        val store = store()
        assertTrue(store.saveLedger(sample()))
        val loaded = store.loadLedger()
        assertEquals(2, loaded.customers.size)
        assertEquals(2, loaded.entries.size)
        assertEquals("أحمد صبّاح", loaded.customers.first { it.id == "c1" }.name)
        assertEquals("70123456", loaded.customers.first { it.id == "c1" }.phone)
        val payment = loaded.entries.first { it.id == "e2" }
        assertEquals(Currency.LBP, payment.currency)
        assertEquals(EntryKind.PAYMENT, payment.kind)
        assertEquals(70000000L, payment.amount)
        assertEquals("2026-12-20", payment.date)
    }

    @Test
    fun theCustomersAreReadNewestFirst() {
        val store = store()
        store.saveLedger(sample())
        assertEquals(listOf("c1", "c2"), store.loadLedger().customers.map { it.id })
    }

    @Test
    fun thePreviousCopyIsKeptAndUsedWhenTheFileBreaks() {
        val dir = folder.newFolder()
        val store = Store(dir)
        store.saveLedger(sample())
        store.saveLedger(sample().copy(customers = sample().customers + Customer("c3", "مروان", createdAt = 1L)))
        assertTrue(File(dir, "qayd.json.bak").exists())

        // A crash that left half a file behind: the copy from before the last write comes back.
        File(dir, "qayd.json").writeText("{\"format\":1,\"app\":\"qayd\",\"customers\":[")
        val recovered = Store(dir)
        val loaded = recovered.loadLedger()
        assertEquals(2, loaded.customers.size)
        assertTrue(recovered.recoveredFiles().contains("qayd.json"))
    }

    @Test
    fun aFileThatCannotBeReadIsNeverOverwritten() {
        val dir = folder.newFolder()
        File(dir, "qayd.json").writeText("this is not our file")
        val store = Store(dir)
        assertEquals(0, store.loadLedger().customers.size)
        assertTrue(store.damagedFiles().contains("qayd.json"))
        assertFalse(store.saveLedger(sample()))
        assertEquals("this is not our file", File(dir, "qayd.json").readText())
    }

    @Test
    fun aFileFromANewerVersionIsLeftAlone() {
        val dir = folder.newFolder()
        File(dir, "qayd.json").writeText("{\"format\":99,\"app\":\"qayd\",\"customers\":[],\"entries\":[]}")
        val store = Store(dir)
        store.loadLedger()
        assertTrue(store.newerFiles().contains("qayd.json"))
        assertFalse(store.saveLedger(sample()))
        assertTrue(File(dir, "qayd.json").readText().contains("\"format\":99"))
    }

    @Test
    fun settingsSurviveARestart() {
        val store = store()
        store.saveSettings(lb.kiral.qayd.Settings(theme = "oled", lastExportAt = 1234L))
        val loaded = store.loadSettings()
        assertEquals("oled", loaded.theme)
        assertEquals(1234L, loaded.lastExportAt)
    }

    @Test
    fun anEmptyStoreReadsAsAnEmptyFile() {
        val loaded = store().loadLedger()
        assertEquals(0, loaded.customers.size)
        assertEquals(0, loaded.entries.size)
    }
}
