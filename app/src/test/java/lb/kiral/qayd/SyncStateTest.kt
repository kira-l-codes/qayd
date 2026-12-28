package lb.kiral.qayd

import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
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
import org.junit.Assert.assertNull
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
        val pulls = mutableListOf<Long>()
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
            pulls += since
            pullError?.let { throw it }
            return pullResponse(since)
        }

        val logoutCalls = mutableListOf<String>()

        override suspend fun logout(baseUrl: String, token: String) {
            logoutCalls += token
        }
    }

    /**
     * Waits the way the app does: a change that just failed waits its backoff, and the app's own
     * retry timer brings the queue back. Nothing is pressed here.
     */
    private suspend fun waitForQueueToDrain(state: QaydState, timeoutMs: Long = 20_000L) {
        val deadline = System.currentTimeMillis() + timeoutMs
        // The queue emptying and the sync finishing are two different moments; the message is
        // written by the one that finishes, so wait for both.
        while ((state.sync.pending.isNotEmpty() || state.syncing) && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(100)
        }
        kotlinx.coroutines.delay(200)
    }

    /**
     * A server that behaves like the real one: a revision per record from the shop's counter, a
     * create with base_rev 0, the same payload twice is a no-op, a stale base_rev is a conflict, and
     * an entry needs its customer to exist. Slow on demand, so a burst can overlap a push.
     */
    private inner class FaithfulServer(private val pushDelayMs: Long = 0L) : SyncTransport {
        val records = LinkedHashMap<String, JSONObject>()
        val refused = mutableListOf<String>()
        val conflicted = mutableListOf<String>()
        var shopRev = 0L
        var pushCalls = 0
        var failPush = false
        val batches = mutableListOf<List<String>>()

        private fun wire(type: String, id: String, data: JSONObject, rev: Long): JSONObject =
            JSONObject(data.toString()).put("id", id).put("rev", rev).put("type", type)

        override suspend fun login(baseUrl: String, email: String, password: String, deviceName: String): JSONObject =
            FakeTransport().loginResult

        override suspend fun push(baseUrl: String, token: String, mutations: JSONArray): JSONObject {
            pushCalls += 1
            if (pushDelayMs > 0) kotlinx.coroutines.delay(pushDelayMs)
            if (failPush) throw RuntimeException("offline")
            val results = JSONArray()
            val ids = mutableListOf<String>()
            for (i in 0 until mutations.length()) {
                val m = mutations.getJSONObject(i)
                val id = m.getString("id")
                ids += id
                val base = m.getLong("base_rev")
                val type = m.getString("type")
                if (type == "entry" && m.getJSONObject("data").optLong("amount", 0L) < 1L) {
                    refused += id
                    results.put(
                        JSONObject().put("id", id).put("status", "rejected")
                            .put("error", "الكمية غير صحيحة").put("message", "الكمية غير صحيحة")
                    )
                    continue
                }
                // The real server refuses an entry whose customer is not there yet.
                if (type == "entry") {
                    val customerId = m.getJSONObject("data").optString("customer_id")
                    if (!records.containsKey(customerId)) {
                        refused += id
                        results.put(
                            JSONObject().put("id", id).put("status", "rejected")
                                .put("error", "الزبون غير موجود").put("message", "الزبون غير موجود")
                        )
                        continue
                    }
                }
                val existing = records[id]
                when {
                    existing == null -> {
                        if (base > 0L) {
                            conflicted += id
                            results.put(JSONObject().put("id", id).put("status", "conflict").put("reason", "deleted_elsewhere"))
                        } else {
                            shopRev += 1
                            val record = wire(type, id, m.getJSONObject("data"), shopRev)
                            records[id] = record
                            results.put(JSONObject().put("id", id).put("status", "applied").put("record", record))
                        }
                    }
                    else -> {
                        val same = existing.toString() == wire(type, id, m.getJSONObject("data"), existing.getLong("rev")).toString()
                        when {
                            same -> results.put(JSONObject().put("id", id).put("status", "applied").put("record", existing))
                            base != existing.getLong("rev") -> {
                                conflicted += id
                                results.put(JSONObject().put("id", id).put("status", "conflict").put("reason", "stale_revision").put("record", existing))
                            }
                            else -> {
                                shopRev += 1
                                val record = wire(type, id, m.getJSONObject("data"), shopRev)
                                records[id] = record
                                results.put(JSONObject().put("id", id).put("status", "applied").put("record", record))
                            }
                        }
                    }
                }
            }
            batches += ids
            return JSONObject().put("results", results)
        }

        override suspend fun pull(baseUrl: String, token: String, since: Long): JSONObject {
            val customers = records.values.filter { it.getString("type") == "customer" && it.getLong("rev") > since }
            val entries = records.values.filter { it.getString("type") == "entry" && it.getLong("rev") > since }
            return pullResponse(rev = shopRev, shop = shopJson(shopRev), customers = customers, entries = entries)
        }

        override suspend fun logout(baseUrl: String, token: String) = Unit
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
            val row = mutations.getJSONObject(i)
            results.put(
                JSONObject().apply {
                    put("id", row.getString("id"))
                    put("status", status)
                    // The real server answers with the record it wrote, revision included.
                    put(
                        "record",
                        JSONObject(row.optJSONObject("data")?.toString() ?: "{}").apply {
                            put("id", row.getString("id"))
                            put("rev", (i + 1).toLong())
                        }
                    )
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
    fun editsMadeWithNoSessionAreKeptForTheNextSync() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertFalse(state.signedIn)

        // Made before there is any account: still queued, and still there after a restart.
        state.addCustomer("أحمد", "96170000001", "")
        val id = state.customers.first().id
        state.saveEntry(id, EntryKind.DEBT, 7000L, Currency.USD, "2026-12-02", "")

        assertEquals(2, state.sync.pending.size)
        assertEquals(2, SyncStore(dir).load().pending.size)

        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        fake.pullResponse = { since ->
            if (since == 0L) {
                pullResponse(
                    rev = 1,
                    shop = shopJson(1),
                    customers = listOf(wireCustomer(id, "أحمد", 1)),
                    entries = listOf(wireEntry(state.entries.first().id, id, 7000L, 1))
                )
            } else {
                pullResponse(rev = 1, shop = shopJson(1))
            }
        }
        state.syncNow(announce = false)

        val pushedIds = fake.pushed.flatMap { batch -> (0 until batch.length()).map { batch.getJSONObject(it).getString("id") } }
        assertTrue(pushedIds.contains(id))
        assertEquals(1L, state.customer(id)!!.rev)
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
        state.backgroundSync?.join()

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
        state.backgroundSync?.join()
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
        state.backgroundSync?.join()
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
        state.backgroundSync?.join()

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
        state.backgroundSync?.join()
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
        state.backgroundSync?.join()
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id

        fake.pushError = RuntimeException("offline")
        state.syncNow(announce = false)

        assertEquals(1, state.sync.pending.size)
        assertEquals("أحمد", state.customer(id)!!.name)
        assertFalse(state.syncing)
        // Offline is not news: nothing is shown, the change waits and goes by itself.
        assertNull(state.message)
        assertEquals("أحمد", Store(dir).loadLedger().customers.first().name)
        assertEquals(1, SyncStore(dir).load().pending.size)

        // When the network comes back the same queue goes through, on the app's own retry timer.
        fake.pushError = null
        fake.pullResponse = { pullResponse(rev = 1, shop = shopJson(1), customers = listOf(wireCustomer(id, "أحمد", 1))) }
        waitForQueueToDrain(state)
        assertTrue(state.sync.pending.isEmpty())
        assertEquals(1L, state.customer(id)!!.rev)
    }

    @Test
    fun aRefusedMutationIsKeptWithItsReasonAndTheRestStillLands() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        state.addCustomer("أحمد", "", "")
        val customerId = state.customers.first().id
        state.saveEntry(customerId, EntryKind.DEBT, 5000L, Currency.USD, "2026-12-02", "")
        val entryId = state.entries.first().id
        assertEquals(2, state.sync.pending.size)

        // The employee may not delete the entry; the customer write in the same batch still lands.
        fake.pushResponse = { mutations ->
            val results = JSONArray()
            for (i in 0 until mutations.length()) {
                val row = mutations.getJSONObject(i)
                val refused = row.getString("type") == "entry"
                results.put(
                    JSONObject().apply {
                        put("id", row.getString("id"))
                        put("status", if (refused) "rejected" else "applied")
                        if (refused) put("reason", "forbidden")
                        if (!refused) put("record", JSONObject().apply { put("id", row.getString("id")); put("rev", 3); put("account_no", 7) })
                    }
                )
            }
            JSONObject().put("results", results)
        }
        fake.pullResponse = { pullResponse(rev = 3, shop = shopJson(3)) }
        state.syncNow(announce = false)

        // The customer went up. The refused entry is still on the phone, with the server's reason on
        // it and a later moment to try again: a refusal is never a silent deletion.
        assertEquals(1, state.sync.pending.size)
        val kept = state.sync.pending.first()
        assertEquals(entryId, kept.id)
        assertNotNull(kept.problem)
        // One refusal is silent: the app keeps it and tries again by itself.
        assertNull(state.syncProblem)
        assertEquals(1, state.customers.size)
        assertEquals(1, state.entries.size)

        // A whole-request 403 is a disabled account, not a refused mutation: the queue stays.
        state.updateCustomer(state.customer(customerId)!!.copy(name = "اسم جديد"))
        fake.pushError = SyncHttpException(403, "Forbidden")
        state.syncNow(announce = false)
        assertTrue(state.sync.pending.size >= 2)
        assertTrue(state.signedIn)
    }

    @Test
    fun anEmployeeSessionIsMarkedAsSuch() = runBlocking {
        val fake = FakeTransport()
        fake.loginResult.getJSONObject("user").put("role", "employee")
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "employee@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertTrue(state.isEmployee)
    }

    @Test
    fun signOutForgetsTheSessionAndTheShop() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id
        fake.pullResponse = { since ->
            if (since == 0L) pullResponse(rev = 1, shop = shopJson(1), customers = listOf(wireCustomer(id, "أحمد", 1)))
            else pullResponse(rev = 1, shop = shopJson(1))
        }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertEquals(1, state.customers.size)

        state.signOut()

        assertEquals(listOf("tok-1"), fake.logoutCalls)
        assertFalse(state.signedIn)
        assertFalse(state.isEmployee)
        // The shop leaves the phone with the session: nothing of it stays behind.
        assertTrue(state.sync.pending.isEmpty())
        assertTrue(state.customers.isEmpty())
        assertEquals("", SyncStore(dir).load().token)
        assertTrue(Store(dir).loadLedger().customers.isEmpty())
    }

    // ---------------------------------------------------------------- the nine items of issue #1

    @Test
    fun shopSettingsAreAppliedOnlyWhenTheServerRevisionIsNewer() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        fake.pullResponse = { pullResponse(rev = 5, shop = shopJson(5)) }
        state.syncNow(announce = false)
        assertEquals(5L, state.sync.shopRev)
        assertEquals(listOf("أجهزة", "قطع"), state.settings.categories)
        assertTrue(state.message.orEmpty().contains("إعدادات المحل"))

        // A page that arrives late, with an older shop revision, must not put the old list back.
        fake.pullResponse = {
            pullResponse(
                rev = 6,
                shop = JSONObject().apply {
                    put("name", "محل الهواتف"); put("categories", JSONArray(listOf("قديم"))); put("rate_lbp_per_usd", 1); put("rev", 4)
                }
            )
        }
        state.syncNow(announce = false)
        assertEquals(5L, state.sync.shopRev)
        assertEquals(listOf("أجهزة", "قطع"), state.settings.categories)
        assertEquals(89000L, state.settings.rateLbpPerUsd)
    }

    @Test
    fun editingTheSettingsPushesAShopMutationWithTheRevisionThePhoneHolds() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        fake.pullResponse = { pullResponse(rev = 5, shop = shopJson(5)) }
        state.syncNow(announce = false)
        assertEquals(5L, state.sync.shopRev)

        state.addCategory("سلفة")

        val queued = state.sync.pending.single()
        assertEquals("shop", queued.type)
        assertEquals("upsert", queued.op)
        assertEquals("shop", queued.id)
        assertEquals(5L, queued.baseRev)
        val cats = queued.data!!.getJSONArray("categories")
        assertTrue((0 until cats.length()).map { cats.getString(it) }.contains("سلفة"))
    }

    @Test
    fun aConflictKeepsTheOwnersVersionBesideTheServersAndSendsItBackOnDemand() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id
        fake.pullResponse = { pullResponse(rev = 1, shop = shopJson(1), customers = listOf(wireCustomer(id, "أحمد", 1))) }
        state.syncNow(announce = false)

        state.updateCustomer(state.customer(id)!!.copy(name = "اسمي أنا"))
        fake.pushResponse = { mutations ->
            JSONArray().let {
                JSONObject().put(
                    "results",
                    JSONArray(listOf(JSONObject().apply {
                        put("id", id); put("status", "conflict"); put("reason", "stale_revision")
                        put("record", JSONObject().apply { put("id", id); put("name", "اسم السيرفر"); put("rev", 9); put("account_no", 4) })
                    }))
                )
            }
        }
        fake.pullResponse = { pullResponse(rev = 9, shop = shopJson(9), customers = listOf(wireCustomer(id, "اسم السيرفر", 9, accountNo = 4))) }
        state.syncNow(announce = false)

        // The server's copy is what the ledger shows, and the owner's version is kept, not dropped.
        assertEquals("اسم السيرفر", state.customer(id)!!.name)
        val kept = state.sync.conflicts.single()
        assertEquals(id, kept.id)
        assertEquals("اسمي أنا", kept.local!!.getString("name"))
        assertEquals(9L, kept.server!!.getLong("rev"))

        state.reapplyConflict(0)
        assertTrue(state.sync.conflicts.isEmpty())
        val resent = state.sync.pending.single()
        assertEquals(9L, resent.baseRev)
        assertEquals("اسمي أنا", resent.data!!.getString("name"))
    }

    @Test
    fun thePushAnswerCarriesTheRevisionAndTheNumberTheServerGave() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        state.addCustomer("أحمد", "", "")
        val id = state.customers.first().id

        fake.pushResponse = { mutations ->
            val row = mutations.getJSONObject(0)
            JSONObject().put(
                "results",
                JSONArray(listOf(JSONObject().apply {
                    put("id", row.getString("id")); put("status", "applied"); put("reason", "renumbered")
                    put("record", JSONObject().apply { put("id", row.getString("id")); put("rev", 12); put("account_no", 42) })
                }))
            )
        }
        fake.pullResponse = { pullResponse(rev = 12, shop = shopJson(12)) }
        state.syncNow(announce = false)

        assertEquals(12L, state.customer(id)!!.rev)
        assertEquals(42, state.customer(id)!!.accountNo)
        assertEquals(42, Store(dir).loadLedger().customers.first().accountNo)
    }

    @Test
    fun aPlainHttpAddressIsRefusedBeforeAnythingIsSent() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)

        assertFalse(state.signIn("http://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertFalse(state.signedIn)
        assertEquals(0, fake.pushed.size)
        assertTrue(state.message.orEmpty().contains("https"))
    }

    @Test
    fun anEmptyCategoryListIsAppliedAndANullRateNeverWipesTheRateOnThePhone() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        state.setRate(95000L)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        fake.pullResponse = {
            pullResponse(
                rev = 8,
                shop = JSONObject().apply {
                    put("name", "محل الهواتف"); put("categories", JSONArray()); put("rate_lbp_per_usd", JSONObject.NULL); put("rev", 8)
                }
            )
        }
        state.syncNow(announce = false)

        assertTrue(state.settings.categories.isEmpty())
        assertEquals(95000L, state.settings.rateLbpPerUsd)
        assertEquals(8L, state.sync.shopRev)
    }

    // ---------------------------------------------------------------- the sign-in front door

    @Test
    fun theSessionSurvivesARelaunch() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        // A fresh state over the same files is what the app builds on the next launch.
        val again = newState(fake)
        assertTrue(again.signedIn)
        assertEquals("محل الهواتف", again.sync.shopName)
        assertEquals("owner", again.sync.role)
    }

    @Test
    fun aWrongPasswordSaysSoAndStaysOnTheSignInScreen() = runBlocking {
        val fake = FakeTransport()
        fake.loginError = SyncHttpException(401, "Unauthenticated.")
        val state = newState(fake)

        assertFalse(state.signIn("https://qayd.test", "owner@qayd.test", "wrong", "Pixel"))
        state.backgroundSync?.join()
        assertFalse(state.signedIn)
        assertEquals("الإيميل أو كلمة السر غير صحيحة", state.message)
    }

    @Test
    fun noNetworkAtSignInSaysSoInsteadOfSpinning() = runBlocking {
        val fake = FakeTransport()
        fake.loginError = RuntimeException("offline")
        val state = newState(fake)

        assertFalse(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertFalse(state.syncing)
        assertTrue(state.message.orEmpty().contains("ما قدرنا نوصل"))
    }

    @Test
    fun aRefusedTokenSendsHimBackToTheSignInScreen() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        state.addCustomer("أحمد", "", "")

        // Tokens never expire, so a 401 is the only signal the session is gone.
        fake.pushError = SyncHttpException(401, "Unauthenticated.")
        state.syncNow(announce = false)

        assertFalse(state.signedIn)
        assertEquals("", SyncStore(dir).load().token)
    }

    // ---------------------------------------------------------------- the shop owns the data

    /** Signs in, puts one customer and one debt on the phone, and syncs them up. */
    private suspend fun seedShopA(fake: FakeTransport, state: QaydState): Pair<String, String> {
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        state.addCustomer("زبون المحل الأول", "96170000001", "")
        val customerId = state.customers.first().id
        state.saveEntry(customerId, EntryKind.DEBT, 30000L, Currency.USD, "2026-12-02", "")
        val entryId = state.entries.first().id
        fake.pullResponse = { since ->
            if (since == 0L) {
                pullResponse(
                    rev = 7,
                    shop = shopJson(7),
                    customers = listOf(wireCustomer(customerId, "زبون المحل الأول", 6)),
                    entries = listOf(wireEntry(entryId, customerId, 30000L, 7))
                )
            } else {
                pullResponse(rev = 7, shop = shopJson(7))
            }
        }
        state.syncNow(announce = false)
        assertEquals(7L, state.sync.lastRev)
        return customerId to entryId
    }

    @Test
    fun signingOutForgetsEverythingTheShopLeftOnThePhone() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        seedShopA(fake, state)
        state.setRate(95000L)
        state.addCategory("سلفة")

        state.signOut()

        assertTrue(state.customers.isEmpty())
        assertTrue(state.entries.isEmpty())
        assertTrue(Store(dir).loadLedger().customers.isEmpty())
        assertTrue(Store(dir).loadLedger().entries.isEmpty())
        // The cursor, the identity and what came from the shop's settings go too.
        assertEquals(0L, state.sync.lastRev)
        assertEquals("", state.sync.shopId)
        assertEquals("", state.sync.shopName)
        assertEquals(0L, state.settings.rateLbpPerUsd)
        assertEquals(Settings.DEFAULT_CATEGORIES, state.settings.categories)
        assertEquals(0L, SyncStore(dir).load().lastRev)
        assertFalse(state.signedIn)
    }

    @Test
    fun aSecondShopNeverSeesTheFirstShopsRows() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        val (customerA, entryA) = seedShopA(fake, state)
        state.signOut()

        // The same phone, a different shop.
        fake.loginResult.getJSONObject("shop").put("id", "s2")
        fake.loginResult.getJSONObject("shop").put("name", "محل عدنان")
        val sinceSeen = mutableListOf<Long>()
        fake.pushed.clear()
        fake.pullResponse = { since ->
            sinceSeen += since
            pullResponse(rev = 2, shop = shopJson(2), customers = listOf(wireCustomer("b1", "زبون المحل التاني", 2)))
        }
        assertTrue(state.signIn("https://qayd.test", "other@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        // Nothing of A went up, nothing of A is on screen, and B was pulled from zero.
        val pushedIds = fake.pushed.flatMap { batch -> (0 until batch.length()).map { batch.getJSONObject(it).getString("id") } }
        assertFalse(pushedIds.contains(customerA))
        assertFalse(pushedIds.contains(entryA))
        assertEquals(listOf(0L), sinceSeen.take(1))
        assertFalse(state.customers.any { it.id == customerA })
        assertFalse(state.entries.any { it.id == entryA })
        assertEquals("s2", state.sync.shopId)
        assertTrue(state.customers.any { it.id == "b1" })
        assertEquals(2L, state.sync.lastRev)
    }

    @Test
    fun goingBackToTheFirstShopBringsItsDataFromTheServer() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        val (customerA, _) = seedShopA(fake, state)
        state.signOut()

        fake.loginResult.getJSONObject("shop").put("id", "s2")
        fake.pullResponse = { pullResponse(rev = 2, shop = shopJson(2), customers = listOf(wireCustomer("b1", "زبون المحل التاني", 2))) }
        assertTrue(state.signIn("https://qayd.test", "other@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        state.signOut()

        // Back to A: the rows come down from the server, not from a leftover copy on the phone.
        fake.loginResult.getJSONObject("shop").put("id", "s1")
        fake.pullResponse = { since ->
            if (since == 0L) {
                pullResponse(rev = 9, shop = shopJson(9), customers = listOf(wireCustomer(customerA, "زبون المحل الأول", 8)))
            } else {
                pullResponse(rev = 9, shop = shopJson(9))
            }
        }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        assertEquals("s1", state.sync.shopId)
        assertEquals(listOf(customerA), state.customers.map { it.id })
        assertEquals(8L, state.customer(customerA)!!.rev)
        assertEquals(9L, state.sync.lastRev)
    }

    @Test
    fun aPhoneKilledBetweenLogoutAndLoginFindsNothingOfTheShop() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        seedShopA(fake, state)
        state.signOut()

        // A fresh state over the same files is the app after a kill.
        val again = newState(fake)
        assertTrue(again.customers.isEmpty())
        assertTrue(again.entries.isEmpty())
        assertFalse(again.signedIn)
        assertEquals("", again.sync.shopId)
        assertEquals(0L, again.sync.lastRev)
    }

    @Test
    fun aPhoneThatWasNeverLinkedKeepsItsOwnDataForTheFirstShopItJoins() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        state.addCustomer("زبون قبل الربط", "", "")
        val id = state.customers.first().id

        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        // First link: what he wrote before he had an account goes up to the shop he chose.
        val pushedIds = fake.pushed.flatMap { batch -> (0 until batch.length()).map { batch.getJSONObject(it).getString("id") } }
        assertTrue(pushedIds.contains(id))
        assertTrue(state.customers.any { it.id == id })
    }

    // ---------------------------------------------------------------- the pull after sign-in

    @Test
    fun signingInPullsAtOnceEvenWhenTheCallersCoroutineDies() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since ->
            pullResponse(
                rev = 4,
                shop = shopJson(4),
                customers = listOf(wireCustomer("k1", "زبون من السيرفر", 4)),
                entries = listOf(wireEntry("ke1", "k1", 1500L, 4))
            )
        }

        // The login screen is gone the instant sign-in succeeds; its scope dies with it, and that
        // used to take the pull down too. Sign in from a scope we then cancel.
        val screenScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        val signIn: kotlinx.coroutines.Deferred<Boolean> = screenScope.async { state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel") }
        assertTrue(signIn.await())
        screenScope.cancel()

        state.backgroundSync?.join()

        assertEquals(0L, fake.pulls.first())
        assertEquals(listOf("k1"), state.customers.map { it.id })
        assertEquals(1, state.entries.size)
        assertEquals(4L, state.sync.lastRev)
        assertNull(state.syncProblem)
    }


    // ------------------------------------------------- the change pushes itself, with no restart

    @Test
    fun aChangeIsPushedWithoutLeavingAndReopeningTheApp() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since -> pullResponse(rev = since, shop = shopJson(since)) }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        val batchesBefore = fake.pushed.size

        // He writes a debt and stays on the screen. Nothing else is pressed.
        assertTrue(state.addCustomer("سمير", "96170000002", ""))
        val customerId = state.customers.first().id
        assertTrue(state.saveEntry(customerId, EntryKind.DEBT, 45000L, Currency.USD, "2026-12-02", "", category = "أجهزة"))
        val entryId = state.entries.first().id
        state.backgroundSync?.join()

        val sent = fake.pushed.drop(batchesBefore).flatMap { batch ->
            (0 until batch.length()).map { batch.getJSONObject(it).getString("id") }
        }
        assertTrue(sent.contains(customerId))
        assertTrue(sent.contains(entryId))
        assertTrue(state.sync.pending.isEmpty())
        assertNull(state.syncProblem)
    }

    @Test
    fun aChangeMadeOfflineGoesUpWhenTheNetworkComesBack() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since -> pullResponse(rev = since, shop = shopJson(since)) }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        // No network: the change stays queued and says so.
        fake.pushError = RuntimeException("offline")
        assertTrue(state.addCustomer("نادر", "96170000003", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()
        assertTrue(state.customers.any { it.id == customerId })
        assertTrue(state.sync.pending.any { it.id == customerId })
        assertNull(state.syncProblem)

        // The network comes back: the network callback calls exactly this, and the retry timer follows.
        fake.pushError = null
        state.autoSync().join()
        waitForQueueToDrain(state)
        assertTrue(state.sync.pending.isEmpty())
        assertNull(state.syncProblem)
        assertTrue(
            fake.pushed.any { batch -> (0 until batch.length()).any { batch.getJSONObject(it).getString("id") == customerId } }
        )
    }

    // -------------------------------------------------- a failed change waits, then goes on its own

    @Test
    fun aFailedChangeWaitsThenGoesUpOnItsOwnWithNoPress() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since -> pullResponse(rev = since, shop = shopJson(since)) }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        fake.pushError = RuntimeException("offline")
        assertTrue(state.addCustomer("سامر", "96170000006", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()

        // The change is still his, one attempt further on, and says on its row that it has not gone.
        val queued = state.sync.pending.first { it.id == customerId }
        // At least one try failed; a slow machine may already have started the next one.
        assertTrue(queued.attempts >= 1)
        assertTrue(queued.nextTryAt > 0L)
        assertNotNull(queued.problem)
        // Nothing claims success while the change has not reached the server.
        assertFalse(state.message.orEmpty().contains("تم الحفظ بنجاح"))

        // The network comes back. Nothing is pressed: the app's own retry timer goes.
        fake.pushError = null
        val deadline = System.currentTimeMillis() + 15_000L
        while (state.sync.pending.isNotEmpty() && System.currentTimeMillis() < deadline) {
            kotlinx.coroutines.delay(200)
        }
        assertTrue(state.sync.pending.isEmpty())
        assertNull(state.syncProblem)
        assertEquals("تم الحفظ بنجاح", state.message)
        assertTrue(
            fake.pushed.any { batch -> (0 until batch.length()).any { batch.getJSONObject(it).getString("id") == customerId } }
        )
    }

    @Test
    fun theSamePushSentTwiceCarriesTheSameIdAndTheSameContents() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since -> pullResponse(rev = since, shop = shopJson(since)) }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        // The answer never comes back: the phone cannot tell "never arrived" from "arrived, reply
        // lost", so it sends the identical change again. Same id, same contents, so the server's
        // replay rule makes the second one a no-op instead of a second debt.
        fake.pushError = RuntimeException("tunnel")
        assertTrue(state.addCustomer("رامي", "96170000007", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()
        val firstTry = fake.pushed.last().getJSONObject(0)

        fake.pushError = null
        state.autoSync().join()
        waitForQueueToDrain(state)

        val sentAgain = fake.pushed.drop(fake.pushed.size - 1).flatMap { batch -> (0 until batch.length()).map { batch.getJSONObject(it) } }
            .firstOrNull { it.getString("id") == customerId }
            ?: fake.pushed.flatMap { batch -> (0 until batch.length()).map { batch.getJSONObject(it) } }
                .last { it.getString("id") == customerId }
        assertEquals(customerId, sentAgain.getString("id"))
        assertEquals(firstTry.getJSONObject("data").toString(), sentAgain.getJSONObject("data").toString())
        assertEquals(0L, sentAgain.getLong("base_rev"))
        assertTrue(state.sync.pending.isEmpty())
    }

    @Test
    fun a401KeepsTheQueueAndItDrainsAfterHeSignsInAgain() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since -> pullResponse(rev = since, shop = shopJson(since)) }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        fake.pushError = SyncHttpException(401, "Unauthenticated.")
        assertTrue(state.addCustomer("جورج", "96170000008", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()

        assertFalse(state.signedIn)
        assertTrue(state.sync.pending.any { it.id == customerId })

        // Signing in again drains it, and the row stops saying it is only on the phone.
        fake.pushError = null
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertTrue(state.sync.pending.isEmpty())
        assertEquals("تم الحفظ بنجاح", state.message)
    }

    // --------------------------------------------- more than one movement, offline and in a burst

    // ---------------------------------------- a refused change is kept, and the lost debt comes back

    @Test
    fun aRefusedChangeStaysInTheQueueWithTheServersReason() = runBlocking {
        val server = FaithfulServer()
        val dir2 = java.nio.file.Files.createTempDirectory("qaydrefused").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), server)
        state.load()
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertTrue(state.addCustomer("زبون", "96170000017", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()

        val bad = Entry(
            id = "e-bad", customerId = customerId, kind = EntryKind.DEBT, amount = 0L, currency = Currency.USD,
            date = "2026-12-28", note = "", createdAt = 1L, rev = 0L
        )
        state.seedQueue(listOf(lb.kiral.qayd.data.PendingMutation("entry", "upsert", "e-bad", 0L, lb.kiral.qayd.data.SyncLogic.entryPayload(bad), "")))
        state.syncNow(announce = false)

        val kept = state.sync.pending.firstOrNull { it.id == "e-bad" }
        assertNotNull(kept)
        assertEquals("الكمية غير صحيحة", kept!!.problem)

        val good = bad.copy(amount = 500L)
        state.seedQueue(listOf(lb.kiral.qayd.data.PendingMutation("entry", "upsert", "e-bad", 0L, lb.kiral.qayd.data.SyncLogic.entryPayload(good), "")))
        state.syncNow(announce = false)
        assertTrue(state.sync.pending.isEmpty())
        assertNotNull(server.records["e-bad"])
        dir2.deleteRecursively()
        Unit
    }

    @Test
    fun aLocalRecordTheServerDoesNotHaveIsQueuedAndPushedAgain() = runBlocking {
        val server = FaithfulServer()
        val dir2 = java.nio.file.Files.createTempDirectory("qaydreconcile").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), server)
        state.load()
        assertTrue(state.addCustomer("سليم", "96170000013", ""))
        val customerId = state.customers.first().id
        assertTrue(state.saveEntry(customerId, EntryKind.DEBT, 6000L, Currency.USD, "2026-12-28", "الدين الضايع"))
        state.seedSession("https://qayd.test", "صاحب المحل", "محل الهواتف", emptyList())
        state.seedQueue(emptyList())
        assertEquals(0, state.sync.pending.size)

        state.autoSync().join()
        waitForQueueToDrain(state, timeoutMs = 10_000L)

        assertNotNull(server.records[customerId])
        val onServer = server.records.values.filter { it.getString("type") == "entry" }
        assertEquals(1, onServer.size)
        assertTrue(state.sync.pending.isEmpty())
        dir2.deleteRecursively()
        Unit
    }

    @Test
    fun theCustomerTheDebtAndThePaymentOfTodayAllReachTheServer() = runBlocking {
        val server = FaithfulServer()
        val dir2 = java.nio.file.Files.createTempDirectory("qaydtoday").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), server)
        state.load()
        assertTrue(state.addCustomer("كريم", "96170000014", ""))
        val customerId = state.customers.first().id
        assertTrue(state.saveEntry(customerId, EntryKind.DEBT, 60L, Currency.USD, "2026-12-28", "دين"))
        assertTrue(state.saveEntry(customerId, EntryKind.PAYMENT, 15L, Currency.USD, "2026-12-28", "دفعة"))

        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        waitForQueueToDrain(state, timeoutMs = 15_000L)

        assertNotNull(server.records[customerId])
        val entries = server.records.values.filter { it.getString("type") == "entry" }
        assertEquals(2, entries.size)
        assertEquals(75L, entries.sumOf { it.getLong("amount") })
        assertTrue(server.refused.isEmpty())
        assertTrue(server.conflicted.isEmpty())
        assertTrue(state.sync.pending.isEmpty())
        dir2.deleteRecursively()
        Unit
    }

    // ------------------------------------------------ speed: the network is back, so go now

    @Test
    fun twentyMovementsWaitingThirtySecondsDrainInOneRequestWhenTheNetworkReturns() = runBlocking {
        val server = FaithfulServer(pushDelayMs = 250L) // one slow mobile round trip per request
        val dir2 = java.nio.file.Files.createTempDirectory("qaydtwenty").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), server)
        state.load()
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertTrue(state.addCustomer("محمود", "96170000015", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()

        // Twenty movements made offline, all of them waiting out a long backoff.
        repeat(20) { i ->
            assertTrue(state.saveEntry(customerId, EntryKind.DEBT, 1000L + i, Currency.USD, "2026-12-0${(i % 9) + 1}", "حركة ${i + 1}"))
        }
        val waiting = state.sync.pending
        assertEquals(20, waiting.size)
        val now = System.currentTimeMillis()
        state.seedQueue(waiting.map { it.copy(attempts = 6, nextTryAt = now + 30_000L, problem = "ما في اتصال") })
        val earliestTry = state.sync.pending.minOf { it.nextTryAt } - now
        assertTrue("the queue really is waiting", earliestTry >= 29_000L)

        // The network comes back: the connectivity callback calls exactly this.
        server.failPush = false
        val callsBefore = server.pushCalls
        val started = System.currentTimeMillis()
        state.autoSync().join()
        waitForQueueToDrain(state, timeoutMs = 20_000L)
        val elapsed = System.currentTimeMillis() - started
        val requests = server.pushCalls - callsBefore

        assertTrue(state.sync.pending.isEmpty())
        assertEquals(20, server.records.values.count { it.getString("type") == "entry" })
        // One request carried all twenty, and the 30 seconds of backoff were not waited out.
        assertEquals(1, requests)
        assertTrue("drained in ${elapsed}ms", elapsed < 3_000L)
        println("drain: 20 movements, earliest wait ${earliestTry}ms, $requests request, ${elapsed}ms")
        dir2.deleteRecursively()
        Unit
    }

    @Test
    fun aChangeIsSentAgainstTheRevisionTheRecordHoldsNow() = runBlocking {
        val server = FaithfulServer()
        val dir2 = java.nio.file.Files.createTempDirectory("qaydrev").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), server)
        state.load()
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        assertTrue(state.addCustomer("منير", "96170000016", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()

        // A change queued against an old revision: the customer has moved on since it was written.
        state.updateCustomer(state.customer(customerId)!!.copy(name = "منير أبو علي"))
        state.seedQueue(state.sync.pending.map { it.copy(baseRev = 1L) })
        state.syncNow(announce = false)

        assertTrue(state.sync.pending.isEmpty())
        assertTrue(server.conflicted.isEmpty())
        assertEquals("منير أبو علي", server.records[customerId]!!.getString("name"))
        dir2.deleteRecursively()
        Unit
    }

    @Test
    fun fiveMovementsOnOneCustomerAllLandWhenTheNetworkComesBack() = runBlocking {
        val server = FaithfulServer()
        val dir2 = java.nio.file.Files.createTempDirectory("qaydfive").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), server)
        state.load()
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        assertTrue(state.addCustomer("حسام", "96170000010", ""))
        val customerId = state.customers.first().id
        state.backgroundSync?.join()

        // Five movements while the network is gone.
        server.failPush = true
        repeat(5) { i ->
            assertTrue(
                state.saveEntry(
                    customerId,
                    if (i % 2 == 0) EntryKind.DEBT else EntryKind.PAYMENT,
                    1000L * (i + 1),
                    Currency.USD,
                    "2026-12-0${i + 1}",
                    "حركة ${i + 1}"
                )
            )
        }
        val mine = state.entries.filter { it.customerId == customerId }
        assertEquals(5, mine.size)
        waitForQueueToDrain(state, timeoutMs = 1_500L)
        assertTrue(state.sync.pending.size >= 5)

        // The network comes back.
        server.failPush = false
        waitForQueueToDrain(state, timeoutMs = 30_000L)

        assertTrue(state.sync.pending.isEmpty())
        assertTrue(state.sync.conflicts.isEmpty())
        assertTrue(server.refused.isEmpty())
        assertTrue(server.conflicted.isEmpty())
        val onServer = server.records.values.filter { it.getString("type") == "entry" }
        assertEquals(5, onServer.size)
        assertEquals(5, onServer.map { it.getString("id") }.toSet().size)
        dir2.deleteRecursively()
        Unit
    }

    @Test
    fun twoMovementsOnTwoCustomersInOneBurstBothLand() = runBlocking {
        val server = FaithfulServer(pushDelayMs = 300L)
        val dir2 = java.nio.file.Files.createTempDirectory("qaydburst").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), server)
        state.load()
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        assertTrue(state.addCustomer("وليد", "96170000011", ""))
        assertTrue(state.addCustomer("نبيل", "96170000012", ""))
        val first = state.customers.first { it.name == "وليد" }.id
        val second = state.customers.first { it.name == "نبيل" }.id
        state.saveEntry(first, EntryKind.DEBT, 5000L, Currency.USD, "2026-12-02", "")
        // The second movement arrives while the first push is still on its way.
        kotlinx.coroutines.delay(450)
        state.saveEntry(second, EntryKind.DEBT, 7000L, Currency.USD, "2026-12-03", "")

        waitForQueueToDrain(state, timeoutMs = 30_000L)
        assertTrue(state.sync.pending.isEmpty())
        assertTrue(state.sync.conflicts.isEmpty())
        assertNull(state.syncProblem)
        val entriesOnServer = server.records.values.filter { it.getString("type") == "entry" }
        assertEquals(2, entriesOnServer.size)
        assertTrue(server.conflicted.isEmpty())
        dir2.deleteRecursively()
        Unit
    }

    @Test
    fun aChangeSaysNothingUntilTheServerTakesItAndThenOnlyThatItWasSaved() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since -> pullResponse(rev = since, shop = shopJson(since)) }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        // Offline: he sees nothing at all. No queue, no waiting, no technical word.
        fake.pushError = RuntimeException("offline")
        assertTrue(state.addCustomer("كريم", "96170000009", ""))
        assertNull(state.message)
        state.backgroundSync?.join()
        assertNull(state.message)

        // The server takes it: the one message he asked for, and only now.
        fake.pushError = null
        waitForQueueToDrain(state)
        assertEquals("تم الحفظ بنجاح", state.message)
        assertNull(state.syncProblem)
    }

    @Test
    fun theSettingsSyncAndTheAutomaticSyncPushAndPullTheSameWay() = runBlocking {
        val fake = FakeTransport()
        val state = newState(fake)
        fake.pullResponse = { since -> pullResponse(rev = since, shop = shopJson(since)) }
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()

        // The Settings button: push the queue, then pull.
        assertTrue(state.addCustomer("وليد", "96170000004", ""))
        val first = state.customers.first().id
        val pushesBefore = fake.pushed.size
        val pullsBefore = fake.pulls.size
        state.syncNowInBackground(announce = true).join()
        state.backgroundSync?.join()
        assertTrue(fake.pushed.size > pushesBefore)
        assertTrue(fake.pulls.size > pullsBefore)
        assertTrue(state.sync.pending.isEmpty())

        // The automatic door is the same work, not a lesser version of it.
        assertTrue(state.addCustomer("هيثم", "96170000005", ""))
        val second = state.customers.first { it.id != first }.id
        val pushesAfter = fake.pushed.size
        val pullsAfter = fake.pulls.size
        state.autoSync().join()
        state.backgroundSync?.join()
        assertTrue(fake.pushed.size > pushesAfter)
        assertTrue(fake.pulls.size > pullsAfter)
        assertTrue(state.sync.pending.isEmpty())
        assertTrue(
            fake.pushed.any { batch -> (0 until batch.length()).any { batch.getJSONObject(it).getString("id") == second } }
        )
    }

    @Test
    fun anEmptyShopAndAFailedPullDoNotLookTheSame() = runBlocking {
        val empty = FakeTransport()
        val quiet = newState(empty)
        empty.pullResponse = { pullResponse(rev = 0, shop = shopJson(0)) }
        assertTrue(quiet.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        quiet.backgroundSync?.join()
        quiet.backgroundSync?.join()
        assertTrue(quiet.customers.isEmpty())
        assertNull(quiet.syncProblem)

        val broken = FakeTransport()
        val dir2 = java.nio.file.Files.createTempDirectory("qaydstate2").toFile()
        val state = QaydState(Store(dir2), SyncStore(dir2), broken)
        state.load()
        broken.pullError = RuntimeException("offline")
        assertTrue(state.signIn("https://qayd.test", "owner@qayd.test", "pw", "Pixel"))
        state.backgroundSync?.join()
        // One failure is a blip and says nothing.
        assertNull(state.syncProblem)

        // Three failures in a row: now he is told, in plain words, that a movement has not gone.
        repeat(2) { state.syncNow(announce = false) }
        assertTrue(state.customers.isEmpty())
        assertNotNull(state.syncProblem)
        assertTrue(state.syncProblem!!.contains("ما وصلت حركة"))
        dir2.deleteRecursively()
        Unit
    }
}
