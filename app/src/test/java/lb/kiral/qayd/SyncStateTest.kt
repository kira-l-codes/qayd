package lb.kiral.qayd

import kotlinx.coroutines.runBlocking
import lb.kiral.qayd.data.SyncHttpException
import lb.kiral.qayd.data.Store
import lb.kiral.qayd.data.SyncStore
import lb.kiral.qayd.data.SyncTransport
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The phone side of the sync, driven through a fake server: queue, push, pull, conflict, offline. */
class SyncStateTest {

    private val dir: File = Files.createTempDirectory("qaydstate").toFile()

    @After
    fun cleanup() {
        dir.deleteRecursively()
    }

    private inner class FakeTransport : SyncTransport {
        var loginResult: JSONObject = JSONObject().apply {
            put("token", "tok-1")
            put(
                "user",
                JSONObject().apply {
                    put("id", "u1"); put("name", "صاحب المحل"); put("email", "owner@qayd.test"); put("role", "owner")
                }
            )
            put(
                "shop",
                JSONObject().apply {
                    put("id", "s1"); put("name", "محل الهواتف")
                    put("categories", JSONArray()); put("rate_lbp_per_usd", 0); put("rev", 0)
                }
            )
        }
        var loginError: Exception? = null
        var pushError: Exception? = null
        var pullError: Exception? = null
        val pushed = mutableListOf<JSONArray>()
        var pushResponse: (JSONArray) -> JSONObject = { mutations -> applied(mutations) }
        var pullResponse: (Long) -> JSONObject = { since -> pullResponse(rev = since) }

        override suspend fun login(baseUrl: String, email: String, password: String, deviceName: String): JSONObject {
            loginError?.let { throw it }
            return loginResult
        }

        override suspend fun push(baseUrl: String, token: String, mutations: JSONArray): JSONObject {
            pushed += mutations
            pushError?.let { throw it }
            return pushResponse(mutations)
        }

        override suspend fun pull(baseUrl: String, token: String, since: Long): JSONObject {
            pullError?.let { throw it }
            return pullResponse(since)
        }
    }

    private fun newState(fake: FakeTransport): QaydState {
        val store = Store(dir)
        val state = QaydState(store, SyncStore(store.dir), fake)
        state.load()
        return state
    }

    private fun applied(mutations: JSONArray, status: String = "applied"): JSONObject {
        val results = JSONArray()
        for (i in 0 until mutations.length()) {
            results.put(
                JSONObject().apply {
                    put("id", mutations.getJSONObject(i).getString("id"))
                    put("status", status)
                }
            )
        }
        return JSONObject().put("results", results)
    }

    private fun pullResponse(
        rev: Long,
        shop: JSONObject? = null,
        customers: List<JSONObject> = emptyList(),
        entries: List<JSONObject> = emptyList()
    ) = JSONObject().apply {
        put("rev", rev)
        put("has_more", false)
        put("next_since", JSONObject.NULL)
        if (shop != null) put("shop", shop)
        put("customers", JSONArray(customers))
        put("entries", JSONArray(entries))
    }

    private fun shopJson(rev: Long) = JSONObject().apply {
        put("name", "محل الهواتف")
        put("categories", JSONArray(listOf("أجهزة", "قطع")))
        put("rate_lbp_per_usd", 89000)
        put("rev", rev)
    }

    private fun wireCustomer(id: String, name: String, rev: Long, accountNo: Int = 1, deleted: Boolean = false) =
        JSONObject().apply {
            put("id", id); put("name", name); put("phone", ""); put("notes", ""); put("promise_date", "")
            put("account_no", accountNo); put("rev", rev); put("deleted", deleted)
        }

    private fun wireEntry(id: String, customerId: String, amount: Long, rev: Long, deleted: Boolean = false) =
        JSONObject().apply {
            put("id", id); put("customer_id", customerId); put("kind", "debt"); put("amount", amount)
            put("currency", "USD"); put("date", "2026-12-02"); put("note", ""); put("category", "")
            put("rev", rev); put("deleted", deleted)
        }

    @Test
    fun editsWithoutASessionQueueNothing() {
        val state = newState(FakeTransport())
        state.addCustomer("أحمد", "96170000001", "")

        assertTrue(state.sync.pending.isEmpty())
        assertEquals(1, state.customers.size)
        assertFalse(state.signedIn)
    }

    @Test
    fun signInUploadsLocalDataFirstThenPullsServerRevisions() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        state.addCustomer("أحمد", "96170000001", "")
        val customerId = state.customers.first().id
        state.saveEntry(customerId, EntryKind.DEBT, 30000L, Currency.USD, "2026-12-02", "", category = "أجهزة")
        val entryId = state.entries.first().id

        fake.pullResponse = { since ->
            if (since == 0L) {
                pullResponse(
                    rev = 2,
                    shop = shopJson(2),
                    customers = listOf(wireCustomer(customerId, "أحمد", 1)),
                    entries = listOf(wireEntry(entryId, customerId, 30000L, 2))
                )
            } else {
                pullResponse(rev = 2, shop = shopJson(2))
            }
        }

        assertTrue(state.signIn("https://qayd.test/", "owner@qayd.test", "pw", "Pixel 8"))

        // Both local records went up as new records before anything was pulled.
        assertEquals(1, fake.pushed.size)
        val firstBatch = fake.pushed.first()
        assertEquals(2, firstBatch.length())
        val types = (0 until firstBatch.length()).map { firstBatch.getJSONObject(it).getString("type") }.toSet()
        assertEquals(setOf("customer", "entry"), types)
        for (i in 0 until firstBatch.length()) {
            assertEquals(0L, firstBatch.getJSONObject(i).getLong("base_rev"))
        }

        // Then the pull brought the server revisions back onto the phone's records.
        assertTrue(state.signedIn)
        assertFalse(state.isEmployee)
        assertEquals("محل الهواتف", state.sync.shopName)
        assertEquals("صاحب المحل", state.sync.userName)
        assertEquals(2L, state.sync.lastRev)
        assertTrue(state.sync.pending.isEmpty())
        assertEquals(1L, state.customer(customerId)!!.rev)
        assertEquals(2L, state.entry(entryId)!!.rev)
        assertEquals(1L, Store(dir).loadLedger().customers.first().rev)
        assertEquals(89000L, state.settings.rateLbpPerUsd)
        assertEquals(listOf("أجهزة", "قطع"), state.settings.categories)
        assertEquals("tok-1", SyncStore(dir).load().token)
    }

    @Test
    fun editsAfterSignInAreQueuedCoalescedAndPushed() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        assertEquals(0, fake.pushed.size) // nothing local: no records pushed on an empty sign-in

        state.addCustomer("علي", "96170000002", "")
        val id = state.customers.first().id
        assertEquals(1, state.sync.pending.size)
        assertEquals(0L, state.sync.pending.first().baseRev)

        state.updateCustomer(state.customer(id)!!.copy(name = "علي حسن"))
        state.setPromise(id, "2027-01-05")
        assertEquals(1, state.sync.pending.size)
        assertEquals("علي حسن", state.sync.pending.first().data!!.getString("name"))
        assertEquals("2027-01-05", state.sync.pending.first().data!!.getString("promise_date"))
        assertEquals(0L, state.sync.pending.first().baseRev)

        fake.pullResponse = { since ->
            if (since == 0L) {
                pullResponse(rev = 1, shop = shopJson(1), customers = listOf(wireCustomer(id, "علي حسن", 1)))
            } else {
                pullResponse(rev = 1, shop = shopJson(1))
            }
        }
        state.syncNow(announce = false)

        assertTrue(state.sync.pending.isEmpty())
        assertEquals(1L, state.customer(id)!!.rev)
        assertEquals(1L, state.sync.lastRev)

        // A second edit is queued against the revision the record now has.
        state.updateCustomer(state.customer(id)!!.copy(name = "علي حسن ٢"))
        assertEquals(1L, state.sync.pending.first().baseRev)
        val secondBatch = fake.pushed.last()
        assertEquals(1, secondBatch.length())
    }

    @Test
    fun deletingASyncedEntryQueuesADeleteAndATombstoneRemovesIt() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.addCustomer("علي", "", "")
        val customerId = state.customers.first().id
        state.saveEntry(customerId, EntryKind.DEBT, 10000L, Currency.USD, "2026-12-02", "")
        val entryId = state.entries.first().id

        fake.pullResponse = { since ->
            if (since == 0L) {
                pullResponse(
                    rev = 2,
                    shop = shopJson(2),
                    customers = listOf(wireCustomer(customerId, "علي", 1)),
                    entries = listOf(wireEntry(entryId, customerId, 10000L, 2))
                )
            } else {
                pullResponse(rev = 2, shop = shopJson(2))
            }
        }
        state.syncNow(announce = false)
        assertEquals(2L, state.entry(entryId)!!.rev)

        state.deleteEntry(entryId)
        val queued = state.sync.pending.single()
        assertEquals("entry", queued.type)
        assertEquals("delete", queued.op)
        assertEquals(2L, queued.baseRev)

        fake.pullResponse = { pullResponse(rev = 3, shop = shopJson(3), entries = listOf(wireEntry(entryId, customerId, 10000L, 3, deleted = true))) }
        state.syncNow(announce = false)

        assertTrue(state.sync.pending.isEmpty())
        assertFalse(state.entries.any { it.id == entryId })
        assertNotNull(state.customer(customerId))
        assertEquals(3L, state.sync.lastRev)
    }

    @Test
    fun deletingACustomerThatWasNeverSyncedJustDropsTheQueue() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))

        state.addCustomer("زبون", "", "")
        val id = state.customers.first().id
        state.saveEntry(id, EntryKind.DEBT, 5000L, Currency.USD, "2026-12-02", "")
        assertEquals(2, state.sync.pending.size)

        state.deleteCustomer(id)
        assertTrue(state.sync.pending.isEmpty())
        assertTrue(state.customers.isEmpty())
        assertTrue(state.entries.isEmpty())
    }

    @Test
    fun aConflictKeepsTheServerCopyAndSaysSo() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id

        fake.pullResponse = { since ->
            if (since == 0L) pullResponse(rev = 1, shop = shopJson(1), customers = listOf(wireCustomer(id, "أحمد", 1)))
            else pullResponse(rev = 1, shop = shopJson(1))
        }
        state.syncNow(announce = false)
        assertEquals(1L, state.customer(id)!!.rev)

        state.updateCustomer(state.customer(id)!!.copy(name = "اسمي أنا"))
        fake.pushResponse = { applied(it, status = "conflict") }
        fake.pullResponse = { pullResponse(rev = 2, shop = shopJson(2), customers = listOf(wireCustomer(id, "اسم السيرفر", 2))) }
        state.syncNow(announce = true)

        assertEquals("اسم السيرفر", state.customer(id)!!.name)
        assertEquals(2L, state.customer(id)!!.rev)
        assertTrue(state.sync.pending.isEmpty())
        assertTrue(state.message.orEmpty().contains("تعارض"))
        assertEquals(2L, state.sync.lastRev)
    }

    @Test
    fun anOfflinePushKeepsTheQueueAndTheLocalEdit() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id

        fake.pushError = RuntimeException("offline")
        state.syncNow(announce = false)

        assertEquals(1, state.sync.pending.size)
        assertEquals("أحمد", state.customer(id)!!.name)
        assertFalse(state.syncing)
        assertTrue(state.message.orEmpty().contains("ما في اتصال"))
        assertEquals("أحمد", Store(dir).loadLedger().customers.first().name)
        assertEquals(1, SyncStore(dir).load().pending.size)

        // When the network comes back the same queue goes through.
        fake.pushError = null
        fake.pullResponse = { pullResponse(rev = 1, shop = shopJson(1), customers = listOf(wireCustomer(id, "أحمد", 1))) }
        state.syncNow(announce = false)
        assertTrue(state.sync.pending.isEmpty())
        assertEquals(1L, state.customer(id)!!.rev)
    }

    @Test
    fun aForbiddenPushDropsTheQueueButKeepsTheLedger() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id

        fake.pushError = SyncHttpException(403, "Forbidden")
        state.syncNow(announce = false)

        assertTrue(state.sync.pending.isEmpty())
        assertEquals(1, state.customers.size)
        assertNotNull(state.customer(id))
        assertTrue(state.message.orEmpty().contains("صاحب المحل"))
        assertTrue(state.signedIn)
    }

    @Test
    fun anEmployeeSessionIsMarkedAsSuch() = runBlocking {
        val fake = FakeTransport()
        fake.loginResult.getJSONObject("user").put("role", "employee")
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "employee@qayd.test", "pw", "Pixel"))
        assertTrue(state.isEmployee)
    }

    @Test
    fun signOutForgetsTheSessionAndKeepsTheLedger() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id
        fake.pullResponse = { since ->
            if (since == 0L) pullResponse(rev = 1, shop = shopJson(1), customers = listOf(wireCustomer(id, "أحمد", 1)))
            else pullResponse(rev = 1, shop = shopJson(1))
        }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))

        state.signOut()

        assertFalse(state.signedIn)
        assertFalse(state.isEmployee)
        assertTrue(state.sync.pending.isEmpty())
        assertEquals(1, state.customers.size)
        assertEquals("", SyncStore(dir).load().token)
        assertEquals("أحمد", Store(dir).loadLedger().customers.first().name)

        // Edited while signed out, then linked again: the edit is queued against the revision the
        // record already has, so it is applied unless the server has a newer copy.
        state.updateCustomer(state.customer(id)!!.copy(name = "بعد الخروج"))
        assertTrue(state.sync.pending.isEmpty())
        fake.pushed.clear()
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))

        val resent = fake.pushed.first().getJSONObject(0)
        assertEquals("customer", resent.getString("type"))
        assertEquals(1L, resent.getLong("base_rev"))
        assertEquals("بعد الخروج", resent.getJSONObject("data").getString("name"))
    }
}
