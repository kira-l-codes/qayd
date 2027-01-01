package lb.kiral.qayd.data

import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.Product
import lb.kiral.qayd.ReminderLog
import lb.kiral.qayd.ProductUnit
import lb.kiral.qayd.Sale
import lb.kiral.qayd.SaleKind
import lb.kiral.qayd.SaleStatus
import lb.kiral.qayd.Variant
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import org.json.JSONArray
import org.json.JSONObject

/** One local change waiting to reach the server. */
data class PendingMutation(
    val type: String,          // customer | entry
    val op: String,            // upsert | delete
    val id: String,
    val baseRev: Long,         // the revision the change was written against; 0 for a record the server never saw
    val data: JSONObject? = null,
    /**
     * The shop this change belongs to. A change made under one shop is never sent to another: the
     * queue is filtered against the signed-in shop before anything is pushed.
     */
    val shop: String = "",
    /** How many times sending this change has failed on the way to the server. */
    val attempts: Int = 0,
    /** The first moment it is worth trying again; 0 means now. */
    val nextTryAt: Long = 0L,
    /** Why it is not sent, when the last try failed. */
    val problem: String? = null
)

/**
 * A push the server refused because someone else wrote the record first: the phone keeps its own
 * version here, next to the server's, so the owner can look at both and put his back on purpose.
 */
data class SyncConflict(
    val type: String,          // customer | entry | shop
    val id: String,
    val local: JSONObject?,    // what the phone wanted to write
    val server: JSONObject?,   // what the server holds instead
    val at: Long = 0L
)

/** What the phone remembers about its server link. The ledger itself still lives in qayd.json. */
data class SyncState(
    val baseUrl: String = DEFAULT_BASE_URL,
    val token: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val role: String = "",
    val shopName: String = "",
    /** The shop this phone is linked to. The local ledger belongs to this id and to no other. */
    val shopId: String = "",
    /** The shop's own switch for the variant control: a display choice, never a data rule. */
    val variantsEnabled: Boolean = false,
    /**
     * What this user may do with a sale, when the server says. Null means the server has not said,
     * and the app falls back to the role: the owner may, an employee may not.
     */
    val canDiscount: Boolean? = null,
    val canCredit: Boolean? = null,
    val canManageProducts: Boolean? = null,
    val lastRev: Long = 0L,
    val lastSyncAt: Long = 0L,
    /** The shop's own revision the phone last applied its settings from, so an old page never wins. */
    val shopRev: Long = 0L,
    val pending: List<PendingMutation> = emptyList(),
    /** Pushes the server answered with a conflict, kept until the owner re-applies or dismisses them. */
    val conflicts: List<SyncConflict> = emptyList()
) {
    val signedIn: Boolean get() = token.isNotBlank()
    val isEmployee: Boolean get() = role == "employee"

    companion object {
        const val DEFAULT_BASE_URL = "https://qayd.ispnet.online"
    }
}

/** The settings a pull's `shop` block carries, with "no opinion" kept apart from "empty". */
data class ShopFacts(
    val name: String,
    val categories: List<String>?,
    val rate: Long?,
    val rev: Long,
    val variantsEnabled: Boolean = false,
    val canDiscount: Boolean? = null,
    val canCredit: Boolean? = null,
    /** The number customers call, and the shop's own words per stage. */
    val phone: String = "",
    val reminderTemplates: Map<String, String> = emptyMap()
)

/** The server calls the sync uses, kept behind an interface so tests need no network. */
interface SyncTransport {
    suspend fun login(baseUrl: String, email: String, password: String, deviceName: String): JSONObject

    /**
     * Who the token belongs to and what it may do. The server sends the permissions here and on
     * login, so a grant made on the dashboard reaches the phone without signing in again.
     */
    suspend fun me(baseUrl: String, token: String): JSONObject = JSONObject()
    suspend fun pull(baseUrl: String, token: String, since: Long): JSONObject
    suspend fun push(baseUrl: String, token: String, mutations: JSONArray): JSONObject

    /** Revokes this device's token on the server; the phone forgets the session either way. */
    suspend fun logout(baseUrl: String, token: String) {}
}

/** A non-2xx answer from the server; [code] is 0 when the address itself is wrong. */
class SyncHttpException(val code: Int, message: String) : Exception(message)

/**
 * The rules of the sync, without any of the plumbing: what gets queued, and how a pull response is
 * folded into the phone's ledger. The contract is `contracts/api.md` in the server repo.
 */
object SyncLogic {

    /**
     * How long to wait before the next try: a second, then double, up to a minute, with a small
     * random spread so a shop's phones coming back after an outage do not all knock at once.
     */
    fun backoffMs(attempts: Int, spread: Double = Math.random()): Long {
        val step = (attempts - 1).coerceIn(0, 6)
        val base = (1000L shl step).coerceAtMost(MAX_WAIT_MS)
        return ((base * (0.85 + spread * 0.3)).toLong()).coerceIn(1000L, MAX_WAIT_MS)
    }

    /** The changes that are due now, in queue order. A fresh change is due at once. */
    fun readyToSend(pending: List<PendingMutation>, now: Long): List<PendingMutation> =
        pending.filter { it.nextTryAt <= now }

    /** When the queue next deserves a try, or 0 when there is nothing waiting. */
    fun nextTryAt(pending: List<PendingMutation>): Long = pending.minOfOrNull { it.nextTryAt } ?: 0L

    /**
     * A failed try leaves the change in the queue with one more attempt on it and a later moment to
     * try again, so one bad connection never loses a movement.
     */
    fun afterFailure(
        pending: List<PendingMutation>,
        tried: Set<String>,
        now: Long,
        problem: String,
        spread: Double = Math.random()
    ): List<PendingMutation> = pending.map { m ->
        if (m.id in tried) {
            val attempts = m.attempts + 1
            m.copy(attempts = attempts, nextTryAt = now + backoffMs(attempts, spread), problem = problem)
        } else {
            m
        }
    }

    fun productPayload(p: Product): JSONObject = JSONObject().apply {
        put("name", p.name.take(120))
        put("sku", p.sku.take(64))
        put("barcode", p.barcode.take(64))
        put("unit", p.unit.wire)
        put("category", p.category.take(64))
        put("price_usd", p.priceUsd)
        put("price_lbp", p.priceLbp)
        put("cost_usd", p.costUsd)
        put("cost_lbp", p.costLbp)
        put("track_stock", p.trackStock)
        put("archived", p.archived)
    }

    fun variantPayload(v: Variant): JSONObject = JSONObject().apply {
        put("product_id", v.productId)
        put("name", v.name.take(80))
        // Always an object, never an array: the server was fixed for this and will not take [].
        put("options", runCatching { JSONObject(v.options.ifBlank { "{}" }) }.getOrDefault(JSONObject()))
        put("sku", v.sku.take(64))
        put("barcode", v.barcode.take(64))
        put("price_usd", v.priceUsd ?: JSONObject.NULL)
        put("price_lbp", v.priceLbp ?: JSONObject.NULL)
        put("cost_usd", v.costUsd ?: JSONObject.NULL)
        put("cost_lbp", v.costLbp ?: JSONObject.NULL)
    }

    fun customerPayload(c: Customer): JSONObject = JSONObject().apply {
        // Cut to what the server takes, so a long note is saved rather than refused.
        put("name", c.name.take(120))
        put("phone", c.phone.take(32))
        put("notes", c.notes.take(2000))
        put("promise_date", c.promiseDate)
        put("account_no", c.accountNo)
        // Only when it is set: an employee may not touch the flag, and a key that is absent leaves
        // the server's own value alone. Clearing it is its own mutation, below.
        if (c.disputedAt.isNotBlank()) put("disputed_at", c.disputedAt)
    }

    /** The customer as he is, with the disputed flag cleared on purpose. */
    fun customerPayloadWithClearedDispute(c: Customer): JSONObject =
        customerPayload(c).put("disputed_at", "")

    /** One reminder this phone sent, so the dashboard and the other phones know it went out. */
    fun reminderPayload(r: ReminderLog, message: String = ""): JSONObject = JSONObject().apply {
        put("customer_id", r.customerId)
        put("stage", r.stage)
        put("sent_at", r.sentAt)
        if (message.isNotBlank()) put("message", message.take(2000))
    }

    fun entryPayload(e: Entry): JSONObject = JSONObject().apply {
        put("customer_id", e.customerId)
        put("kind", e.kind.name.lowercase())
        put("amount", e.amount)
        put("currency", e.currency.name)
        put("date", e.date)
        put("note", e.note.take(1000))
        put("category", e.category.take(64))
    }

    /**
     * A sale rides whole: its lines and its payments travel inside the one mutation, and the server
     * does the arithmetic. No subtotal or total is sent, so a disagreement cannot arise from a
     * rounding of ours; what the receipt shows is what the lines add up to.
     */
    fun salePayload(s: Sale): JSONObject = JSONObject().apply {
        put("kind", s.kind.wire)
        put("currency", s.currency.name)
        if (s.customerId.isNotBlank()) put("customer_id", s.customerId)
        put("date", s.date)
        put("discount", s.discount)
        val items = JSONArray()
        for (item in s.items) {
            items.put(JSONObject().apply {
                put("product_id", item.productId)
                put("variant_id", item.variantId ?: JSONObject.NULL)
                put("name", item.name.take(120))
                put("unit", item.unit.wire)
                put("unit_price", item.unitPrice)
                put("quantity", item.quantity)
            })
        }
        put("items", items)
        val payments = JSONArray()
        for (payment in s.payments) {
            payments.put(JSONObject().apply {
                put("method", payment.method.wire)
                put("amount", payment.amount)
                put("currency", payment.currency.name)
            })
        }
        put("payments", payments)
    }

    /**
     * A void is its own mutation: the receipt stays where it is and the server reverses what it
     * wrote. It carries the revision the sale holds now, because the server refuses a stale one.
     */
    fun enqueueVoid(
        pending: List<PendingMutation>,
        saleId: String,
        baseRev: Long,
        shop: String = ""
    ): List<PendingMutation> =
        pending.filterNot { it.id == saleId } + PendingMutation("sale", "void", saleId, baseRev, null, shop)

    /**
     * A newer local change replaces the older queued one for the same record; the base revision stays
     * the one the record had when the first of these edits happened.
     */
    fun enqueueUpsert(
        pending: List<PendingMutation>,
        type: String,
        id: String,
        baseRev: Long,
        data: JSONObject,
        shop: String = ""
    ): List<PendingMutation> {
        val existing = pending.firstOrNull { it.id == id }
        val keepBase = existing?.baseRev ?: baseRev
        return pending.filterNot { it.id == id } + PendingMutation(type, "upsert", id, keepBase, data, shop)
    }

    /** A record the server never saw is just forgotten; a synced one queues a delete. */
    fun enqueueDelete(
        pending: List<PendingMutation>,
        type: String,
        id: String,
        baseRev: Long,
        shop: String = ""
    ): List<PendingMutation> {
        val rest = pending.filterNot { it.id == id }
        if (baseRev <= 0L) return rest
        return rest + PendingMutation(type, "delete", id, baseRev, null, shop)
    }

    /**
     * Deleting a customer removes every queued change of his (the server cascades the entries), and
     * queues a customer delete only when the server has seen him.
     */
    fun enqueueCustomerDelete(
        pending: List<PendingMutation>,
        customerId: String,
        baseRev: Long,
        entryIds: List<String>,
        shop: String = ""
    ): List<PendingMutation> {
        val rest = pending.filterNot { it.id == customerId || (it.type == "entry" && it.id in entryIds) }
        if (baseRev <= 0L) return rest
        return rest + PendingMutation("customer", "delete", customerId, baseRev, null, shop)
    }

    /** The part of the queue that belongs to the signed-in shop; anything else is dropped. */
    fun forShop(pending: List<PendingMutation>, shopId: String): List<PendingMutation> =
        pending.filter { it.shop.isBlank() || it.shop == shopId }

    /** The shop settings the phone may write: the categories, the rate, the number and the words. */
    fun shopPayload(categories: List<String>, rate: Long, phone: String, templates: Map<String, String>): JSONObject =
        JSONObject().apply {
            put("categories", JSONArray(categories))
            put("rate_lbp_per_usd", if (rate > 0L) rate else JSONObject.NULL)
            put("phone", phone.trim().take(32))
            val words = JSONObject()
            for (stage in listOf("alert", "first", "firm", "final")) {
                val text = templates[stage]?.trim().orEmpty()
                // An empty key means "back to the app's default", which is how the server reads it.
                words.put(stage, if (text.isEmpty()) "" else text.take(1000))
            }
            put("reminder_templates", words)
        }

    /** What the user block says this account may do, with "the server did not say" kept apart. */
    data class UserFacts(
        val canManageProducts: Boolean? = null,
        val canDiscount: Boolean? = null,
        val canCredit: Boolean? = null
    )

    fun userFacts(user: JSONObject?): UserFacts {
        if (user == null) return UserFacts()
        return UserFacts(
            canManageProducts = if (user.has("can_manage_products")) user.optBoolean("can_manage_products", false) else null,
            canDiscount = if (user.has("can_discount")) user.optBoolean("can_discount", false) else null,
            canCredit = if (user.has("can_credit")) user.optBoolean("can_credit", false) else null
        )
    }

    /**
     * The settings block of a pull. A missing or null rate means "keep the one I have"; an empty
     * category list is a real value, because the owner may have deleted every category.
     */
    fun shopFacts(shop: JSONObject): ShopFacts = ShopFacts(
        name = shop.optString("name", ""),
        categories = shop.optJSONArray("categories")?.let { array ->
            (0 until array.length()).mapNotNull { array.optString(it).trim().ifEmpty { null } }
        },
        rate = if (shop.has("rate_lbp_per_usd") && !shop.isNull("rate_lbp_per_usd")) shop.optLong("rate_lbp_per_usd", 0L) else null,
        rev = shop.optLong("rev", 0L),
        variantsEnabled = shop.optBoolean("variants_enabled", false),
        canDiscount = if (shop.has("can_discount")) shop.optBoolean("can_discount", false) else null,
        canCredit = if (shop.has("can_credit")) shop.optBoolean("can_credit", false) else null,
        phone = shop.optString("phone"),
        reminderTemplates = shop.optJSONObject("reminder_templates")?.let { words ->
            val out = LinkedHashMap<String, String>()
            for (key in words.keys()) {
                val text = words.optString(key).trim()
                if (text.isNotEmpty()) out[key] = text
            }
            out
        } ?: emptyMap()
    )

    /**
     * The revision a change is sent against is the one the record holds now, not the one it held when
     * the change was written: a push that landed in between moved it, and sending the old one would
     * be refused as a stale revision the app itself caused.
     */
    fun withCurrentRevs(ledger: Ledger, pending: List<PendingMutation>): List<PendingMutation> = pending.map { m ->
        if (m.op != "upsert") return@map m
        val now = when (m.type) {
            "customer" -> ledger.customers.firstOrNull { it.id == m.id }?.rev
            "entry" -> ledger.entries.firstOrNull { it.id == m.id }?.rev
            "sale" -> ledger.sales.firstOrNull { it.id == m.id }?.rev
            "reminder" -> ledger.reminders.firstOrNull { it.id == m.id }?.rev
            else -> null
        } ?: return@map m
        if (now == m.baseRev) m else m.copy(baseRev = now)
    }

    /**
     * The queue in the order the server must see it: a customer before the movements that belong to
     * him, so a movement is never refused because its customer had not been created yet.
     */
    fun orderedForPush(pending: List<PendingMutation>): List<PendingMutation> {
        val first = pending.filter { it.type == "shop" || it.type == "customer" || it.type == "product" }
        // A sale's lines point at a product and a variant, and a credit sale at a customer, so it
        // follows all three; a movement the sale derives follows the sale.
        val then = pending.filter { it.type == "entry" || it.type == "variant" || it.type == "sale" || it.type == "reminder" }
        return first + then
    }

    /** Which record a mutation depends on: a movement needs its customer, a variant its product. */
    fun parentOf(m: PendingMutation): String? = when (m.type) {
        "entry" -> m.data?.optString("customer_id").orEmpty().ifBlank { null }
        "variant" -> m.data?.optString("product_id").orEmpty().ifBlank { null }
        // A credit sale needs its customer first; a cash sale has none and needs nothing.
        "sale" -> m.data?.optString("customer_id").orEmpty().ifBlank { null }
        "reminder" -> m.data?.optString("customer_id").orEmpty().ifBlank { null }
        else -> null
    }

    /** The mutations the server took: only these leave the queue. */
    fun appliedIds(results: JSONArray): Set<String> {
        val ids = LinkedHashSet<String>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            if (row.optString("status") == "applied") ids += row.optString("id")
        }
        return ids
    }

    /** The mutations the server kept its own copy of: they leave the queue as a conflict, not a loss. */
    fun conflictIds(results: JSONArray): Set<String> {
        val ids = LinkedHashSet<String>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            if (row.optString("status") == "conflict") ids += row.optString("id")
        }
        return ids
    }

    /** Why the server turned a mutation down, in its own words, per id. */
    fun refusedWithReasons(results: JSONArray): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            if (row.optString("status") != "rejected") continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            out[id] = row.optString("error").ifBlank { row.optString("message").ifBlank { "ما قبلها السيرفر" } }
        }
        return out
    }

    /**
     * A refused change is never thrown away. It stays in the queue with the server's reason on it and
     * a later moment to try again, so it can be fixed and sent, or shown to him until he decides.
     */
    fun markRefused(
        pending: List<PendingMutation>,
        reasons: Map<String, String>,
        now: Long,
        spread: Double = Math.random()
    ): List<PendingMutation> = pending.map { m ->
        val reason = reasons[m.id] ?: return@map m
        val attempts = m.attempts + 1
        m.copy(attempts = attempts, nextTryAt = now + backoffMs(attempts, spread), problem = reason)
    }

    /**
     * Every record the app cannot prove the server has goes back into the queue. A record with no
     * revision was never confirmed, so it is the phone's job to send it again rather than to hope it
     * arrived. Nothing that is already queued is queued twice.
     */
    fun reconcile(
        ledger: Ledger,
        pending: List<PendingMutation>,
        shopId: String,
        conflicts: List<SyncConflict> = emptyList()
    ): List<PendingMutation> {
        val queued = pending.map { it.id }.toSet()
        // A record the server already answered with its own copy is not missing: it is a conflict,
        // and re-queueing it would fight the same battle every sync.
        val kept = conflicts.map { it.id }.toSet()
        var out = pending
        // A sale that was rung up and voided before it ever reached the server is not sent at all:
        // the shop never made it. Its two derived rows stay local and net to nothing.
        val stillborn = ledger.sales.filter { it.rev <= 0L && it.status == SaleStatus.VOIDED }.map { it.id }.toSet()
        for (c in ledger.customers) {
            if (c.rev > 0L || c.id in queued || c.id in kept) continue
            out = out + PendingMutation("customer", "upsert", c.id, 0L, customerPayload(c), shopId)
        }
        for (e in ledger.entries) {
            if (e.rev > 0L || e.id in queued || e.id in kept) continue
            // A row a sale derives is never pushed: the server writes its own copy of it, with the
            // same derived id, so sending ours would be a second movement.
            if (e.saleId.isNotBlank()) continue
            out = out + PendingMutation("entry", "upsert", e.id, 0L, entryPayload(e), shopId)
        }
        for (p in ledger.products) {
            if (p.rev > 0L || p.id in queued || p.id in kept) continue
            out = out + PendingMutation("product", "upsert", p.id, 0L, productPayload(p), shopId)
        }
        for (v in ledger.variants) {
            if (v.rev > 0L || v.id in queued || v.id in kept) continue
            out = out + PendingMutation("variant", "upsert", v.id, 0L, variantPayload(v), shopId)
        }
        for (s in ledger.sales) {
            if (s.rev > 0L || s.id in queued || s.id in kept || s.id in stillborn) continue
            out = out + PendingMutation("sale", "upsert", s.id, 0L, salePayload(s), shopId)
        }
        for (r in ledger.reminders) {
            if (r.rev > 0L || r.id in queued || r.id in kept) continue
            out = out + PendingMutation("reminder", "upsert", r.id, 0L, reminderPayload(r), shopId)
        }
        return out
    }

    /** The ids the server answered at all: those leave the queue, whether applied, kept, or refused. */
    fun answeredIds(results: JSONArray): Set<String> {
        val ids = LinkedHashSet<String>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isNotBlank()) ids += id
        }
        return ids
    }

    /** The mutations the server turned down on their own, so the rest of the batch still lands. */
    fun refused(results: JSONArray): List<JSONObject> {
        val out = ArrayList<JSONObject>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            if (row.optString("status") == "rejected") out += row
        }
        return out
    }

    /** The losing versions of a push, one per conflict, with the record the server kept instead. */
    fun conflictsFrom(batch: List<PendingMutation>, results: JSONArray, now: Long): List<SyncConflict> {
        val out = ArrayList<SyncConflict>()
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            if (row.optString("status") != "conflict") continue
            val id = row.optString("id")
            val sent = batch.firstOrNull { it.id == id } ?: continue
            out += SyncConflict(
                type = sent.type,
                id = id,
                local = sent.data,
                server = row.optJSONObject("record"),
                at = now
            )
        }
        return out
    }

    /**
     * Takes the server's answer for what it wrote: the new revision of every record the push
     * touched, and the number the server gave a customer it had to renumber. Nothing waits for the
     * next pull to learn either.
     */
    fun adoptPushResults(ledger: Ledger, batch: List<PendingMutation>, results: JSONArray): Ledger {
        var customers = ledger.customers
        var entries = ledger.entries
        var products = ledger.products
        var variants = ledger.variants
        var sales = ledger.sales
        var reminders = ledger.reminders
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            // A conflict is the server's own record coming down on the next pull; adopting its
            // revision here would make the phone's own copy win and the server's never land.
            if (row.optString("status") != "applied") continue
            val id = row.optString("id")
            val record = row.optJSONObject("record") ?: continue
            val sent = batch.firstOrNull { it.id == id } ?: continue
            val rev = record.optLong("rev", 0L)
            if (rev <= 0L) continue
            when (sent.type) {
                "customer" -> customers = customers.map {
                    if (it.id != id) it
                    else it.copy(
                        rev = rev,
                        accountNo = if (record.has("account_no")) record.optInt("account_no", it.accountNo) else it.accountNo
                    )
                }
                "entry" -> entries = entries.map { if (it.id == id) it.copy(rev = rev) else it }
                "product" -> products = products.map { if (it.id == id) it.copy(rev = rev) else it }
                "variant" -> variants = variants.map { if (it.id == id) it.copy(rev = rev) else it }
                // An applied void comes back as the same sale with its status and revision moved;
                // taking both here means the receipt is final without waiting for a pull.
                "reminder" -> reminders = reminders.map { if (it.id == id) it.copy(rev = rev) else it }
                "sale" -> sales = sales.map {
                    if (it.id != id) it
                    else it.copy(
                        rev = rev,
                        status = SaleStatus.of(record.optString("status", it.status.wire)),
                        subtotal = if (record.has("subtotal")) record.optLong("subtotal", it.subtotal) else it.subtotal,
                        total = if (record.has("total")) record.optLong("total", it.total) else it.total,
                        voidedAt = if (record.has("voided_at") && !record.isNull("voided_at")) record.optString("voided_at") else it.voidedAt
                    )
                }
            }
        }
        return Ledger(customers = customers, entries = entries, products = products, variants = variants, sales = sales, reminders = reminders)
    }

    fun mutationsArray(pending: List<PendingMutation>): JSONArray {
        val array = JSONArray()
        for (m in pending) {
            val row = JSONObject().apply {
                put("type", m.type)
                put("op", m.op)
                put("id", m.id)
                put("base_rev", m.baseRev)
                if (m.data != null) put("data", m.data)
            }
            array.put(row)
        }
        return array
    }

    /**
     * Folds one pull page into the phone's ledger: a newer server record replaces the local one, a
     * missing one is added, and a tombstone removes the record (and the entries of a deleted customer).
     */
    fun applyPull(ledger: Ledger, pull: JSONObject, now: Long): Ledger {
        val customers = ledger.customers.toMutableList()
        val entries = ledger.entries.toMutableList()

        val remoteCustomers = pull.optJSONArray("customers") ?: JSONArray()
        for (i in 0 until remoteCustomers.length()) {
            val row = remoteCustomers.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            if (row.optBoolean("deleted", false)) {
                customers.removeAll { it.id == id }
                entries.removeAll { it.customerId == id }
                continue
            }
            val rev = row.optLong("rev", 0L)
            val index = customers.indexOfFirst { it.id == id }
            if (index >= 0 && customers[index].rev >= rev) continue
            val createdAt = if (index >= 0) customers[index].createdAt else now
            val customer = Customer(
                id = id,
                name = row.optString("name"),
                phone = row.optString("phone"),
                notes = row.optString("notes"),
                createdAt = createdAt,
                promiseDate = row.optString("promise_date"),
                accountNo = row.optInt("account_no", 0),
                rev = rev,
                disputedAt = if (row.has("disputed_at") && !row.isNull("disputed_at")) row.optString("disputed_at") else ""
            )
            if (index >= 0) customers[index] = customer else customers.add(customer)
        }

        val remoteEntries = pull.optJSONArray("entries") ?: JSONArray()
        for (i in 0 until remoteEntries.length()) {
            val row = remoteEntries.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            if (row.optBoolean("deleted", false)) {
                entries.removeAll { it.id == id }
                continue
            }
            val rev = row.optLong("rev", 0L)
            val index = entries.indexOfFirst { it.id == id }
            if (index >= 0 && entries[index].rev >= rev) continue
            val createdAt = if (index >= 0) entries[index].createdAt else now
            val currency = runCatching { Currency.valueOf(row.optString("currency", Currency.USD.name)) }.getOrDefault(Currency.USD)
            val kind = runCatching { EntryKind.valueOf(row.optString("kind", EntryKind.DEBT.name).uppercase()) }.getOrDefault(EntryKind.DEBT)
            val entry = Entry(
                id = id,
                customerId = row.optString("customer_id"),
                kind = kind,
                amount = row.optLong("amount", 0L),
                currency = currency,
                date = row.optString("date"),
                note = row.optString("note"),
                createdAt = createdAt,
                category = row.optString("category"),
                rev = rev,
                saleId = row.optString("sale_id"),
                saleItemsCount = row.optInt("sale_items_count", 0)
            )
            if (index >= 0) entries[index] = entry else entries.add(entry)
        }

        val products = ledger.products.toMutableList()
        val remoteProducts = pull.optJSONArray("products") ?: JSONArray()
        for (i in 0 until remoteProducts.length()) {
            val row = remoteProducts.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            if (row.optBoolean("deleted", false)) {
                products.removeAll { it.id == id }
                continue
            }
            val rev = row.optLong("rev", 0L)
            val index = products.indexOfFirst { it.id == id }
            if (index >= 0 && products[index].rev >= rev) continue
            val createdAt = if (index >= 0) products[index].createdAt else now
            val product = Product(
                id = id,
                name = row.optString("name"),
                sku = row.optString("sku"),
                barcode = row.optString("barcode"),
                unit = ProductUnit.of(row.optString("unit", "piece")),
                category = row.optString("category"),
                priceUsd = row.optLong("price_usd", 0L),
                priceLbp = row.optLong("price_lbp", 0L),
                costUsd = row.optLong("cost_usd", 0L),
                costLbp = row.optLong("cost_lbp", 0L),
                trackStock = row.optBoolean("track_stock", false),
                archived = row.optBoolean("archived", false),
                createdAt = createdAt,
                rev = rev
            )
            if (index >= 0) products[index] = product else products.add(product)
        }

        val variants = ledger.variants.toMutableList()
        val remoteVariants = pull.optJSONArray("variants") ?: JSONArray()
        for (i in 0 until remoteVariants.length()) {
            val row = remoteVariants.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            if (row.optBoolean("deleted", false)) {
                variants.removeAll { it.id == id }
                continue
            }
            val rev = row.optLong("rev", 0L)
            val index = variants.indexOfFirst { it.id == id }
            if (index >= 0 && variants[index].rev >= rev) continue
            val createdAt = if (index >= 0) variants[index].createdAt else now
            val variant = Variant(
                id = id,
                productId = row.optString("product_id"),
                name = row.optString("name"),
                options = row.optJSONObject("options")?.toString() ?: "{}",
                sku = row.optString("sku"),
                barcode = row.optString("barcode"),
                priceUsd = if (row.has("price_usd") && !row.isNull("price_usd")) row.optLong("price_usd") else null,
                priceLbp = if (row.has("price_lbp") && !row.isNull("price_lbp")) row.optLong("price_lbp") else null,
                costUsd = if (row.has("cost_usd") && !row.isNull("cost_usd")) row.optLong("cost_usd") else null,
                costLbp = if (row.has("cost_lbp") && !row.isNull("cost_lbp")) row.optLong("cost_lbp") else null,
                isDefault = row.optBoolean("is_default", false),
                createdAt = createdAt,
                rev = rev
            )
            if (index >= 0) variants[index] = variant else variants.add(variant)
        }

        val sales = ledger.sales.toMutableList()
        val remoteSales = pull.optJSONArray("sales") ?: JSONArray()
        for (i in 0 until remoteSales.length()) {
            val row = remoteSales.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            if (row.optBoolean("deleted", false)) {
                sales.removeAll { it.id == id }
                continue
            }
            val rev = row.optLong("rev", 0L)
            val index = sales.indexOfFirst { it.id == id }
            if (index >= 0 && sales[index].rev >= rev) continue
            val createdAt = if (index >= 0) sales[index].createdAt else now
            val items = ArrayList<lb.kiral.qayd.SaleItem>()
            val itemRows = row.optJSONArray("items") ?: JSONArray()
            for (j in 0 until itemRows.length()) {
                val line = itemRows.optJSONObject(j) ?: continue
                items += lb.kiral.qayd.SaleItem(
                    id = line.optString("id"),
                    saleId = line.optString("sale_id").ifBlank { id },
                    productId = line.optString("product_id"),
                    variantId = line.optString("variant_id").ifBlank { null },
                    name = line.optString("name"),
                    unit = ProductUnit.of(line.optString("unit", "piece")),
                    unitPrice = line.optLong("unit_price", 0L),
                    quantity = line.optLong("quantity", 1L),
                    lineTotal = line.optLong("line_total", 0L),
                    rev = line.optLong("rev", 0L)
                )
            }
            val payments = ArrayList<lb.kiral.qayd.SalePayment>()
            val paymentRows = row.optJSONArray("payments") ?: JSONArray()
            for (j in 0 until paymentRows.length()) {
                val pay = paymentRows.optJSONObject(j) ?: continue
                payments += lb.kiral.qayd.SalePayment(
                    id = pay.optString("id"),
                    saleId = pay.optString("sale_id").ifBlank { id },
                    method = lb.kiral.qayd.PaymentMethod.of(pay.optString("method", "cash")),
                    amount = pay.optLong("amount", 0L),
                    currency = runCatching { Currency.valueOf(pay.optString("currency", Currency.USD.name)) }.getOrDefault(Currency.USD),
                    rev = pay.optLong("rev", 0L)
                )
            }
            val sale = Sale(
                id = id,
                customerId = row.optString("customer_id"),
                userId = row.optString("user_id"),
                kind = SaleKind.of(row.optString("kind", "cash")),
                currency = runCatching { Currency.valueOf(row.optString("currency", Currency.USD.name)) }.getOrDefault(Currency.USD),
                subtotal = row.optLong("subtotal", 0L),
                discount = row.optLong("discount", 0L),
                total = row.optLong("total", 0L),
                status = SaleStatus.of(row.optString("status", "completed")),
                date = row.optString("date"),
                voidedAt = if (row.has("voided_at") && !row.isNull("voided_at")) row.optString("voided_at") else "",
                items = items,
                payments = payments,
                createdAt = createdAt,
                rev = rev
            )
            if (index >= 0) sales[index] = sale else sales.add(sale)
        }

        val reminders = ledger.reminders.toMutableList()
        val reminderRows = pull.optJSONArray("reminders") ?: JSONArray()
        for (i in 0 until reminderRows.length()) {
            val row = reminderRows.optJSONObject(i) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            if (row.optBoolean("deleted", false)) {
                reminders.removeAll { it.id == id }
                continue
            }
            val rev = row.optLong("rev", 0L)
            val index = reminders.indexOfFirst { it.id == id }
            if (index >= 0 && reminders[index].rev >= rev) continue
            val log = ReminderLog(
                id = id,
                customerId = row.optString("customer_id"),
                kind = row.optString("kind", "reminder"),
                stage = row.optString("stage"),
                channel = row.optString("channel", "whatsapp"),
                sentAt = row.optString("sent_at"),
                amountUsd = row.optLong("amount_usd", 0L),
                amountLbp = row.optLong("amount_lbp", 0L),
                rev = rev
            )
            if (index >= 0) reminders[index] = log else reminders.add(log)
        }

        return Ledger(customers = customers, entries = entries, products = products, variants = variants, sales = sales, reminders = reminders).ordered()
    }
}

/** The longest a change waits before another try. */
const val MAX_WAIT_MS = 60_000L
