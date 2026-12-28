package lb.kiral.qayd.data

import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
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
    val data: JSONObject? = null
)

/** What the phone remembers about its server link. The ledger itself still lives in qayd.json. */
data class SyncState(
    val baseUrl: String = DEFAULT_BASE_URL,
    val token: String = "",
    val userName: String = "",
    val userEmail: String = "",
    val role: String = "",
    val shopName: String = "",
    val lastRev: Long = 0L,
    val lastSyncAt: Long = 0L,
    val pending: List<PendingMutation> = emptyList()
) {
    val signedIn: Boolean get() = token.isNotBlank()
    val isEmployee: Boolean get() = role == "employee"

    companion object {
        const val DEFAULT_BASE_URL = "https://qayd.ispnet.online"
    }
}

/** The server calls the sync uses, kept behind an interface so tests need no network. */
interface SyncTransport {
    suspend fun login(baseUrl: String, email: String, password: String, deviceName: String): JSONObject
    suspend fun pull(baseUrl: String, token: String, since: Long): JSONObject
    suspend fun push(baseUrl: String, token: String, mutations: JSONArray): JSONObject
}

/** A non-2xx answer from the server; [code] is 0 when the address itself is wrong. */
class SyncHttpException(val code: Int, message: String) : Exception(message)

/**
 * The rules of the sync, without any of the plumbing: what gets queued, and how a pull response is
 * folded into the phone's ledger. The contract is `contracts/api.md` in the server repo.
 */
object SyncLogic {

    fun customerPayload(c: Customer): JSONObject = JSONObject().apply {
        put("name", c.name)
        put("phone", c.phone)
        put("notes", c.notes)
        put("promise_date", c.promiseDate)
        put("account_no", c.accountNo)
    }

    fun entryPayload(e: Entry): JSONObject = JSONObject().apply {
        put("customer_id", e.customerId)
        put("kind", e.kind.name.lowercase())
        put("amount", e.amount)
        put("currency", e.currency.name)
        put("date", e.date)
        put("note", e.note)
        put("category", e.category)
    }

    /**
     * A newer local change replaces the older queued one for the same record; the base revision stays
     * the one the record had when the first of these edits happened.
     */
    fun enqueueUpsert(
        pending: List<PendingMutation>,
        type: String,
        id: String,
        baseRev: Long,
        data: JSONObject
    ): List<PendingMutation> {
        val existing = pending.firstOrNull { it.id == id }
        val keepBase = existing?.baseRev ?: baseRev
        return pending.filterNot { it.id == id } + PendingMutation(type, "upsert", id, keepBase, data)
    }

    /** A record the server never saw is just forgotten; a synced one queues a delete. */
    fun enqueueDelete(
        pending: List<PendingMutation>,
        type: String,
        id: String,
        baseRev: Long
    ): List<PendingMutation> {
        val rest = pending.filterNot { it.id == id }
        if (baseRev <= 0L) return rest
        return rest + PendingMutation(type, "delete", id, baseRev, null)
    }

    /**
     * Deleting a customer removes every queued change of his (the server cascades the entries), and
     * queues a customer delete only when the server has seen him.
     */
    fun enqueueCustomerDelete(
        pending: List<PendingMutation>,
        customerId: String,
        baseRev: Long,
        entryIds: List<String>
    ): List<PendingMutation> {
        val rest = pending.filterNot { it.id == customerId || (it.type == "entry" && it.id in entryIds) }
        if (baseRev <= 0L) return rest
        return rest + PendingMutation("customer", "delete", customerId, baseRev, null)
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
                rev = rev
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
                rev = rev
            )
            if (index >= 0) entries[index] = entry else entries.add(entry)
        }

        return Ledger(customers = customers, entries = entries).ordered()
    }
}
