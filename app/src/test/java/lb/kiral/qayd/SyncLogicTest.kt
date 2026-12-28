package lb.kiral.qayd

import lb.kiral.qayd.data.PendingMutation
import lb.kiral.qayd.data.SyncLogic
import lb.kiral.qayd.data.SyncState
import lb.kiral.qayd.data.SyncStore
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The pure rules of the sync: what gets queued, the wire shape, and how a pull is folded in. */
class SyncLogicTest {

    private fun customer(id: String = "c1", rev: Long = 0L) =
        Customer(id = id, name = "أحمد", phone = "96170000001", notes = "", createdAt = 100L, promiseDate = "2027-01-10", accountNo = 3, rev = rev)

    private fun entry(id: String = "e1", rev: Long = 0L) =
        Entry(id = id, customerId = "c1", kind = EntryKind.DEBT, amount = 125000L, currency = Currency.USD, date = "2026-12-02", note = "جهاز", createdAt = 200L, category = "أجهزة", rev = rev)

    private fun wireCustomer(id: String, name: String, rev: Long, deleted: Boolean = false, accountNo: Int = 1) = JSONObject().apply {
        put("id", id); put("name", name); put("phone", ""); put("notes", ""); put("promise_date", "")
        put("account_no", accountNo); put("rev", rev); put("deleted", deleted)
    }

    private fun wireEntry(id: String, customerId: String, amount: Long, rev: Long, deleted: Boolean = false) = JSONObject().apply {
        put("id", id); put("customer_id", customerId); put("kind", "debt"); put("amount", amount)
        put("currency", "USD"); put("date", "2026-12-02"); put("note", ""); put("category", "")
        put("rev", rev); put("deleted", deleted)
    }

    private fun pull(rev: Long, customers: List<JSONObject> = emptyList(), entries: List<JSONObject> = emptyList()) = JSONObject().apply {
        put("rev", rev); put("has_more", false); put("next_since", JSONObject.NULL)
        put("shop", JSONObject().apply { put("name", "محل"); put("categories", JSONArray(listOf("أجهزة"))); put("rate_lbp_per_usd", 89000); put("rev", rev) })
        put("customers", JSONArray(customers)); put("entries", JSONArray(entries))
    }

    @Test
    fun payloadsUseTheContractFieldNames() {
        val c = SyncLogic.customerPayload(customer())
        assertEquals("أحمد", c.getString("name"))
        assertEquals("96170000001", c.getString("phone"))
        assertEquals("2027-01-10", c.getString("promise_date"))
        assertEquals(3, c.getInt("account_no"))

        val e = SyncLogic.entryPayload(entry())
        assertEquals("c1", e.getString("customer_id"))
        assertEquals("debt", e.getString("kind"))
        assertEquals(125000L, e.getLong("amount"))
        assertEquals("USD", e.getString("currency"))
        assertEquals("أجهزة", e.getString("category"))
    }

    @Test
    fun aNewerEditReplacesTheQueuedOneAndKeepsTheOriginalBaseRevision() {
        val first = SyncLogic.enqueueUpsert(emptyList(), "customer", "c1", 4L, JSONObject().put("name", "أول"))
        val second = SyncLogic.enqueueUpsert(first, "customer", "c1", 5L, JSONObject().put("name", "تاني"))
        val third = SyncLogic.enqueueUpsert(second, "entry", "e1", 0L, JSONObject().put("amount", 100))

        assertEquals(2, third.size)
        val queued = third.first { it.id == "c1" }
        assertEquals(4L, queued.baseRev)
        assertEquals("تاني", queued.data!!.getString("name"))
    }

    @Test
    fun deletingARecordTheServerNeverSawJustDropsItsQueue() {
        val queued = SyncLogic.enqueueUpsert(emptyList(), "entry", "e1", 0L, JSONObject())
        val after = SyncLogic.enqueueDelete(queued, "entry", "e1", 0L)
        assertTrue(after.isEmpty())

        val synced = SyncLogic.enqueueDelete(emptyList(), "entry", "e2", 7L)
        assertEquals(1, synced.size)
        assertEquals("delete", synced.first().op)
        assertEquals(7L, synced.first().baseRev)
        assertNull(synced.first().data)
    }

    @Test
    fun deletingACustomerClearsItsEntriesAndQueuesOneDeleteOnlyWhenSynced() {
        val pending = listOf(
            PendingMutation("customer", "upsert", "c1", 2L, JSONObject()),
            PendingMutation("entry", "upsert", "e1", 0L, JSONObject()),
            PendingMutation("entry", "upsert", "e2", 3L, JSONObject()),
            PendingMutation("entry", "upsert", "e9", 1L, JSONObject())
        )

        val synced = SyncLogic.enqueueCustomerDelete(pending, "c1", 2L, listOf("e1", "e2"))
        assertEquals(2, synced.size)
        assertTrue(synced.any { it.type == "entry" && it.id == "e9" })
        val delete = synced.first { it.type == "customer" }
        assertEquals("delete", delete.op)
        assertEquals(2L, delete.baseRev)

        val neverSynced = SyncLogic.enqueueCustomerDelete(pending, "c1", 0L, listOf("e1", "e2"))
        assertEquals(1, neverSynced.size)
        assertEquals("e9", neverSynced.first().id)
    }

    @Test
    fun mutationsArrayCarriesTypeOpIdBaseRevAndData() {
        val pending = listOf(
            PendingMutation("customer", "upsert", "c1", 0L, JSONObject().put("name", "أحمد")),
            PendingMutation("entry", "delete", "e1", 5L, null)
        )
        val array = SyncLogic.mutationsArray(pending)
        assertEquals(2, array.length())
        assertEquals("customer", array.getJSONObject(0).getString("type"))
        assertEquals("upsert", array.getJSONObject(0).getString("op"))
        assertEquals("أحمد", array.getJSONObject(0).getJSONObject("data").getString("name"))
        assertEquals("entry", array.getJSONObject(1).getString("type"))
        assertEquals("delete", array.getJSONObject(1).getString("op"))
        assertEquals(5L, array.getJSONObject(1).getLong("base_rev"))
        assertFalse(array.getJSONObject(1).has("data"))
    }

    @Test
    fun aPullAddsNewRecordsAndReplacesOldRevisions() {
        val ledger = Ledger(customers = listOf(customer("c1", rev = 1L)), entries = emptyList())

        val merged = SyncLogic.applyPull(
            ledger,
            pull(
                rev = 5,
                customers = listOf(wireCustomer("c1", "اسم من السيرفر", 4, accountNo = 9), wireCustomer("c2", "جديد", 5)),
                entries = listOf(wireEntry("e1", "c1", 50000, 3))
            ),
            now = 999L
        )

        val c1 = merged.customers.first { it.id == "c1" }
        assertEquals("اسم من السيرفر", c1.name)
        assertEquals(4L, c1.rev)
        assertEquals(9, c1.accountNo)
        assertEquals(100L, c1.createdAt) // the local creation time is kept
        assertTrue(merged.customers.any { it.id == "c2" && it.rev == 5L })
        assertEquals(1, merged.entries.size)
        assertEquals(50000L, merged.entries.first().amount)
        assertEquals(3L, merged.entries.first().rev)
    }

    @Test
    fun anOlderOrEqualServerRevisionDoesNotOverwriteTheLocalRecord() {
        val local = Customer(id = "c1", name = "محلي", rev = 6L)
        val ledger = Ledger(customers = listOf(local), entries = emptyList())

        val merged = SyncLogic.applyPull(ledger, pull(rev = 6, customers = listOf(wireCustomer("c1", "قديم", 6))), now = 999L)

        assertEquals("محلي", merged.customers.first().name)
        assertEquals(6L, merged.customers.first().rev)
    }

    @Test
    fun aDeletedCustomerTombstoneRemovesHimAndAllHisEntries() {
        val ledger = Ledger(
            customers = listOf(customer("c1"), customer("c2")),
            entries = listOf(
                Entry(id = "e1", customerId = "c1", kind = EntryKind.DEBT, amount = 100, currency = Currency.USD, date = "2026-12-02"),
                Entry(id = "e2", customerId = "c2", kind = EntryKind.DEBT, amount = 100, currency = Currency.USD, date = "2026-12-02")
            )
        )

        val merged = SyncLogic.applyPull(
            ledger,
            pull(rev = 7, customers = listOf(wireCustomer("c1", "", 6, deleted = true)), entries = listOf(wireEntry("e1", "c1", 100, 5, deleted = true))),
            now = 999L
        )

        assertEquals(listOf("c2"), merged.customers.map { it.id })
        assertEquals(listOf("e2"), merged.entries.map { it.id })
    }

    @Test
    fun aDeletedEntryTombstoneRemovesJustThatEntry() {
        val ledger = Ledger(
            customers = listOf(customer("c1")),
            entries = listOf(
                Entry(id = "e1", customerId = "c1", kind = EntryKind.DEBT, amount = 100, currency = Currency.USD, date = "2026-12-02"),
                Entry(id = "e2", customerId = "c1", kind = EntryKind.PAYMENT, amount = 50, currency = Currency.USD, date = "2026-12-03")
            )
        )

        val merged = SyncLogic.applyPull(ledger, pull(rev = 8, entries = listOf(wireEntry("e1", "c1", 100, 8, deleted = true))), now = 999L)

        assertEquals(listOf("e2"), merged.entries.map { it.id })
    }

    @Test
    fun syncStateRoundTripsThroughItsStoreFile() {
        val dir = Files.createTempDirectory("syncstore").toFile()
        val store = SyncStore(dir)
        val state = SyncState(
            baseUrl = "https://qayd.example",
            token = "12|abc",
            userName = "صاحب المحل",
            userEmail = "owner@shop.test",
            role = "owner",
            shopName = "محل الهواتف",
            lastRev = 42L,
            lastSyncAt = 1234L,
            pending = listOf(
                PendingMutation("customer", "upsert", "c1", 0L, JSONObject().put("name", "أحمد")),
                PendingMutation("entry", "delete", "e1", 41L, null)
            )
        )

        assertTrue(store.save(state))
        val loaded = store.load()

        assertEquals(state.copy(pending = loaded.pending), loaded)
        assertEquals(2, loaded.pending.size)
        assertEquals("أحمد", loaded.pending[0].data!!.getString("name"))
        assertEquals("delete", loaded.pending[1].op)
        assertEquals(41L, loaded.pending[1].baseRev)
        assertFalse(File(dir, "qayd.json").exists()) // never mixed with the ledger file
        dir.deleteRecursively()
    }

    @Test
    fun theWaitBetweenTriesGrowsAndIsCapped() {
        val waits = (1..8).map { SyncLogic.backoffMs(it, spread = 0.5) }
        assertEquals(listOf(1000L, 2000L, 4000L, 8000L, 16000L, 32000L, 60000L, 60000L), waits)
        // The spread moves it a little either way, and never past the cap or under a second.
        assertEquals(1000L, SyncLogic.backoffMs(1, spread = 0.0))
        assertEquals(1150L, SyncLogic.backoffMs(1, spread = 1.0))
        assertEquals(60_000L, SyncLogic.backoffMs(9, spread = 1.0))
    }

    @Test
    fun aLongFieldIsCutToWhatTheServerTakesInsteadOfBeingRefused() {
        val entry = Entry(
            id = "e1", customerId = "c1", kind = EntryKind.DEBT, amount = 100L, currency = Currency.USD,
            date = "2026-12-28", note = "ن".repeat(1500), createdAt = 1L, category = "ص".repeat(90)
        )
        val payload = SyncLogic.entryPayload(entry)
        assertEquals(1000, payload.getString("note").length)
        assertEquals(64, payload.getString("category").length)

        val customer = Customer(
            id = "c1", name = "ز".repeat(200), phone = "9".repeat(50), notes = "م".repeat(2500),
            createdAt = 1L, accountNo = 1
        )
        val c = SyncLogic.customerPayload(customer)
        assertEquals(120, c.getString("name").length)
        assertEquals(32, c.getString("phone").length)
        assertEquals(2000, c.getString("notes").length)
    }
}
