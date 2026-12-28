package lb.kiral.qayd.data

import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import org.json.JSONArray
import org.json.JSONObject

/**
 * A backup is one JSON file the shopkeeper can keep anywhere: on his phone, on a card, in a chat with
 * himself. Importing never throws anything away: records are matched by id, so what is already here is
 * kept and what is new is added.
 */
object Backup {

    data class Imported(
        val customersAdded: Int,
        val customersSkipped: Int,
        val entriesAdded: Int,
        val entriesSkipped: Int
    ) {
        val total: Int get() = customersAdded + entriesAdded
    }

    fun exportJson(ledger: Ledger, now: Long, store: Store): String {
        val root = JSONObject(store.ledgerToJson(ledger))
        root.put("exportedAt", now)
        return root.toString()
    }

    /** Null when the text is not a Qayd file, or one written by a newer version. */
    fun parse(text: String): Ledger? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (root.optString("app") != "qayd") return null
        if (root.optInt("format", Store.FORMAT) > Store.FORMAT) return null
        val customers = root.optJSONArray("customers") ?: JSONArray()
        val entries = root.optJSONArray("entries") ?: JSONArray()
        val parsedCustomers = runCatching { customersFrom(customers) }.getOrNull() ?: return null
        val parsedEntries = runCatching { entriesFrom(entries) }.getOrNull() ?: return null
        return Ledger(parsedCustomers, parsedEntries).ordered()
    }

    /**
     * Importing only ever adds. A record already on the phone is left exactly as it is, so bringing
     * an older copy back cannot undo a newer debt or payment; a file with nothing new changes nothing.
     */
    fun merge(current: Ledger, incoming: Ledger): Pair<Ledger, Imported> {
        val customerIds = current.customers.map { it.id }.toSet()
        val entryIds = current.entries.map { it.id }.toSet()
        val newCustomers = incoming.customers.filterNot { it.id in customerIds }
        val newEntries = incoming.entries.filterNot { it.id in entryIds }

        // An entry whose customer is not on the phone would be invisible: bring his card across too.
        val known = customerIds + newCustomers.map { it.id }
        val parents = newEntries.map { it.customerId }.distinct()
            .filterNot { it in known }
            .mapNotNull { id -> incoming.customers.firstOrNull { it.id == id } }

        val merged = Ledger(current.customers + newCustomers + parents, current.entries + newEntries).ordered()
        return merged to Imported(
            customersAdded = newCustomers.size + parents.size,
            customersSkipped = incoming.customers.size - newCustomers.size,
            entriesAdded = newEntries.size,
            entriesSkipped = incoming.entries.size - newEntries.size
        )
    }

    private fun customersFrom(array: JSONArray): List<Customer> {
        val list = ArrayList<Customer>(array.length())
        for (index in 0 until array.length()) {
            val row = array.getJSONObject(index)
            val id = row.optString("id")
            if (id.isBlank()) error("customer without an id")
            list += Customer(
                id = id,
                name = row.optString("name"),
                phone = row.optString("phone"),
                notes = row.optString("notes"),
                createdAt = row.optLong("createdAt", 0L),
                promiseDate = row.optString("promiseDate"),
                accountNo = row.optInt("accountNo", 0),
                rev = row.optLong("rev", 0L)
            )
        }
        return list
    }

    private fun entriesFrom(array: JSONArray): List<Entry> {
        val list = ArrayList<Entry>(array.length())
        for (index in 0 until array.length()) {
            val row = array.getJSONObject(index)
            val id = row.optString("id")
            val customerId = row.optString("customerId")
            if (id.isBlank() || customerId.isBlank()) error("entry without an id")
            list += Entry(
                id = id,
                customerId = customerId,
                kind = EntryKind.valueOf(row.optString("kind", EntryKind.DEBT.name)),
                amount = row.optLong("amount", 0L),
                currency = Currency.valueOf(row.optString("currency", Currency.USD.name)),
                date = row.optString("date"),
                note = row.optString("note"),
                createdAt = row.optLong("createdAt", 0L),
                category = row.optString("category"),
                rev = row.optLong("rev", 0L)
            )
        }
        return list
    }
}
