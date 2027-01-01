package lb.kiral.qayd

import androidx.test.ext.junit.runners.AndroidJUnit4
import lb.kiral.qayd.data.Store
import lb.kiral.qayd.data.SyncLogic
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * The reminder fields crossing the wire: the disputed flag, the shop's number and words, and the
 * log row that says a stage already went out. Read from the pull, written to the queue.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ReminderSyncTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun shop(role: String = "owner"): QaydState {
        val state = QaydState(Store(File(folder.newFolder(), "qayd")))
        state.load()
        state.seedSession(
            baseUrl = "https://qayd.test",
            userName = "علي",
            shopName = "محل الهواتف",
            conflicts = emptyList(),
            role = role
        )
        state.addCustomer("أحمد", "96170000001", "")
        state.seedQueue(emptyList())
        return state
    }

    // ---- the disputed flag

    @Test
    fun theOwnerMarksACustomerDisputedAndTheFlagGoesUpWithTheCustomer() {
        val state = shop()
        val customer = state.customers.first()
        assertTrue(state.setDisputed(customer.id, true))

        val marked = state.customer(customer.id)!!
        assertTrue(marked.disputedAt.isNotBlank())
        val queued = state.sync.pending.single { it.type == "customer" && it.id == customer.id }
        assertEquals("upsert", queued.op)
        assertTrue(queued.data!!.getString("disputed_at").isNotBlank())
        assertEquals(listOf(customer.id), state.disputedCustomers.map { it.id })
    }

    @Test
    fun clearingTheFlagSaysSoOutLoudInsteadOfLeavingTheKeyOut() {
        val state = shop()
        val customer = state.customers.first()
        state.setDisputed(customer.id, true)
        assertTrue(state.setDisputed(customer.id, false))

        assertEquals("", state.customer(customer.id)!!.disputedAt)
        val queued = state.sync.pending.single { it.type == "customer" && it.id == customer.id }
        // A missing key would leave the server's flag alone, so the clear is written explicitly.
        assertTrue(queued.data!!.has("disputed_at"))
        assertEquals("", queued.data!!.getString("disputed_at"))
        assertTrue(state.disputedCustomers.isEmpty())
    }

    @Test
    fun anEmployeeCannotMarkACustomerDisputed() {
        val state = shop(role = "employee")
        val customer = state.customers.first()
        assertFalse(state.setDisputed(customer.id, true))
        assertTrue(state.customer(customer.id)!!.disputedAt.isBlank())
        assertTrue(state.sync.pending.none { it.type == "customer" && it.data?.has("disputed_at") == true })
    }

    @Test
    fun anOrdinaryCustomerEditNeverCarriesTheFlag() {
        val state = shop()
        val customer = state.customers.first()
        state.updateCustomer(customer.copy(name = "أحمد صبّاح"))
        val queued = state.sync.pending.single { it.type == "customer" && it.id == customer.id }
        assertFalse(queued.data!!.has("disputed_at"))
    }

    // ---- the reminder log

    @Test
    fun sendingAReminderWritesTheRowAndQueuesItWithThePhonesOwnId() {
        val state = shop()
        val customer = state.customers.first()
        val log = state.logReminder(customer.id, ReminderStage.FIRM, "نص الرسالة")

        assertEquals(1, state.reminderLog.size)
        assertEquals(ReminderStage.FIRM.wire, log.stage)
        assertEquals(customer.id, log.customerId)
        assertNotNull(state.lastReminderAt(customer.id, ReminderStage.FIRM))
        assertNull(state.lastReminderAt(customer.id, ReminderStage.FINAL))

        val queued = state.sync.pending.single { it.type == "reminder" }
        assertEquals(log.id, queued.id)
        assertEquals(customer.id, queued.data!!.getString("customer_id"))
        assertEquals("firm", queued.data!!.getString("stage"))
        assertEquals("نص الرسالة", queued.data!!.getString("message"))
    }

    @Test
    fun theServerAnsweringTheReminderTwiceLeavesOneRow() {
        val state = shop()
        val customer = state.customers.first()
        val log = state.logReminder(customer.id, ReminderStage.ALERT, "نص")

        val pull = JSONObject().apply {
            put("rev", 9)
            put("customers", JSONArray())
            put("entries", JSONArray())
            put("products", JSONArray())
            put("variants", JSONArray())
            put("sales", JSONArray())
            put("reminders", JSONArray(listOf(JSONObject().apply {
                put("id", log.id)
                put("customer_id", customer.id)
                put("kind", "reminder")
                put("stage", "alert")
                put("channel", "whatsapp")
                put("sent_at", "2027-01-01T17:30:00+02:00")
                put("amount_usd", 12000)
                put("amount_lbp", 0)
                put("rev", 9)
            })))
        }
        var ledger = SyncLogic.applyPull(state.ledger, pull, now = 1000L)
        ledger = SyncLogic.applyPull(ledger, pull, now = 2000L)
        assertEquals(1, ledger.reminders.size)
        assertEquals(9L, ledger.reminders.single().rev)
        // The server's stamp is the one the line reads.
        assertTrue(ledger.reminders.single().sentAt.startsWith("2027-01-01"))
    }

    // ---- what the pull brings down

    @Test
    fun thePullBringsTheDisputedFlagTheNumberAndTheShopsOwnWords() {
        val state = shop()
        val customer = state.customers.first()
        val pull = JSONObject().apply {
            put("rev", 20)
            put("shop", JSONObject().apply {
                put("name", "محل الهواتف")
                put("phone", "70123456")
                put("categories", JSONArray(listOf("أجهزة")))
                put("variants_enabled", false)
                put("rate_lbp_per_usd", 89000)
                put("reminder_templates", JSONObject().apply {
                    put("firm", "نص المحل الحازم {الاسم} {المبلغ} {التاريخ} {رقم المحل}")
                    put("alert", "")
                })
                put("rev", 20)
            })
            put("customers", JSONArray(listOf(JSONObject().apply {
                put("id", customer.id)
                put("name", "أحمد")
                put("phone", "96170000001")
                put("notes", "")
                put("promise_date", "2026-12-20")
                put("disputed_at", "2027-01-01T09:00:00+02:00")
                put("account_no", 1)
                put("rev", 20)
                put("deleted", false)
            })))
            put("entries", JSONArray())
            put("products", JSONArray())
            put("variants", JSONArray())
            put("sales", JSONArray())
            put("reminders", JSONArray())
        }
        val ledger = SyncLogic.applyPull(state.ledger, pull, now = 1000L)
        assertEquals("2027-01-01T09:00:00+02:00", ledger.customers.single().disputedAt)

        val facts = SyncLogic.shopFacts(pull.getJSONObject("shop"))
        assertEquals("70123456", facts.phone)
        assertEquals("نص المحل الحازم {الاسم} {المبلغ} {التاريخ} {رقم المحل}", facts.reminderTemplates["firm"])
        // An empty stage is "no words of my own", which is not the same as a stage that was not sent.
        assertFalse(facts.reminderTemplates.containsKey("alert"))
    }

    // ---- the shop's words

    @Test
    fun theShopsOwnWordsWinAndBlankPutsTheDefaultBack() {
        val state = shop()
        assertEquals(ReminderStage.FIRM.template, state.templateFor(ReminderStage.FIRM))

        state.saveStageTemplate(ReminderStage.FIRM, "كلمات المحل")
        assertEquals("كلمات المحل", state.templateFor(ReminderStage.FIRM))
        val queued = state.sync.pending.single { it.type == "shop" }
        assertEquals("كلمات المحل", queued.data!!.getJSONObject("reminder_templates").getString("firm"))
        assertEquals("70123456".length, 8)

        state.saveStageTemplate(ReminderStage.FIRM, "  ")
        assertEquals(ReminderStage.FIRM.template, state.templateFor(ReminderStage.FIRM))
    }

    @Test
    fun theShopPayloadCarriesTheNumberAndAllFourStages() {
        val data = SyncLogic.shopPayload(
            categories = listOf("أجهزة"),
            rate = 89000L,
            phone = " 70123456 ",
            templates = mapOf("firm" to "كلمات")
        )
        assertEquals("70123456", data.getString("phone"))
        val words = data.getJSONObject("reminder_templates")
        assertEquals("كلمات", words.getString("firm"))
        assertEquals("", words.getString("alert"))
        assertEquals(4, words.length())
    }

    // ---- the queue's order

    @Test
    fun aReminderGoesUpAfterItsCustomerAndKnowsWhoItBelongsTo() {
        val reminder = lb.kiral.qayd.data.PendingMutation(
            type = "reminder",
            op = "upsert",
            id = "r1",
            baseRev = 0L,
            data = JSONObject().put("customer_id", "c1")
        )
        val customer = lb.kiral.qayd.data.PendingMutation(
            type = "customer",
            op = "upsert",
            id = "c1",
            baseRev = 0L,
            data = JSONObject()
        )
        assertEquals(listOf("customer", "reminder"), SyncLogic.orderedForPush(listOf(reminder, customer)).map { it.type })
        assertEquals("c1", SyncLogic.parentOf(reminder))
    }
}
