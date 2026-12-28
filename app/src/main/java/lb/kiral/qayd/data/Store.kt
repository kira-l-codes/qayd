package lb.kiral.qayd.data

import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import lb.kiral.qayd.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Everything lives in plain JSON files in the app's own folder on the phone: no account, no server.
 * A write never overwrites a file it could not read, keeps the previous copy as `.bak`, and puts the
 * new file in place with a rename, so a crash mid-write cannot leave a half-written file behind.
 */
class Store(val dir: File) {

    private val ledgerFile = File(dir, "qayd.json")
    private val settingsFile = File(dir, "settings.json")

    /** Files read from their `.bak` this run, so the screen can say the data came back from a copy. */
    private val recovered = mutableSetOf<String>()

    /** Files that exist but neither they nor their `.bak` can be read: writing over them loses data. */
    private val damaged = mutableSetOf<String>()

    /** Files written by a newer version of the app: not ours to read, and not ours to replace. */
    private val newer = mutableSetOf<String>()

    fun recoveredFiles(): Set<String> = recovered.toSet()
    fun damagedFiles(): Set<String> = damaged.toSet()
    fun newerFiles(): Set<String> = newer.toSet()

    init {
        if (!dir.exists()) dir.mkdirs()
    }

    // ------------------------------------------------------------------ ledger

    fun loadLedger(): Ledger {
        val text = readText(ledgerFile) ?: return Ledger()
        val root = runCatching { JSONObject(text) }.getOrNull()
        if (root == null) {
            damaged += ledgerFile.name
            return Ledger()
        }
        val format = root.optInt("format", FORMAT)
        if (format > FORMAT) {
            newer += ledgerFile.name
            return Ledger()
        }
        return runCatching {
            Ledger(
                customers = customersFrom(root.optJSONArray("customers")),
                entries = entriesFrom(root.optJSONArray("entries"))
            ).ordered()
        }.getOrElse {
            damaged += ledgerFile.name
            Ledger()
        }
    }

    fun saveLedger(ledger: Ledger): Boolean = writeText(ledgerFile, ledgerToJson(ledger))

    /**
     * Writes the file even when what was there could not be read: the unreadable file is moved aside
     * as `qayd.json.damaged-<time>` first, so nothing is thrown away and the import can still rescue
     * a phone whose file got damaged.
     */
    fun recoverWith(ledger: Ledger): Boolean {
        if (ledgerFile.exists()) {
            val aside = File(ledgerFile.parentFile, "qayd.json.damaged-${System.currentTimeMillis()}")
            runCatching { ledgerFile.copyTo(aside, overwrite = true) }
        }
        damaged.remove(ledgerFile.name)
        newer.remove(ledgerFile.name)
        ledgerFile.delete()
        return writeText(ledgerFile, ledgerToJson(ledger))
    }

    fun ledgerToJson(ledger: Ledger): String {
        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("app", "qayd")
        val customers = JSONArray()
        for (customer in ledger.customers) customers.put(customerToJson(customer))
        val entries = JSONArray()
        for (entry in ledger.entries) entries.put(entryToJson(entry))
        root.put("customers", customers)
        root.put("entries", entries)
        return root.toString()
    }

    // ---------------------------------------------------------------- settings

    fun loadSettings(): Settings {
        val text = readText(settingsFile) ?: return Settings()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return Settings()
        return Settings(
            theme = root.optString("theme", "dark"),
            lastExportAt = root.optLong("lastExportAt", 0L),
            dismissedUpdate = root.optString("dismissedUpdate", ""),
            categories = categoriesFrom(root.optJSONArray("categories")),
            lastCategory = root.optString("lastCategory", ""),
            rateLbpPerUsd = root.optLong("rateLbpPerUsd", 0L),
            serverUrl = root.optString("serverUrl", Settings().serverUrl).ifBlank { Settings().serverUrl }
        )
    }

    fun saveSettings(settings: Settings): Boolean {
        val root = JSONObject()
        root.put("theme", settings.theme)
        root.put("lastExportAt", settings.lastExportAt)
        root.put("dismissedUpdate", settings.dismissedUpdate)
        val categories = JSONArray()
        for (category in settings.categories) categories.put(category)
        root.put("categories", categories)
        root.put("lastCategory", settings.lastCategory)
        root.put("rateLbpPerUsd", settings.rateLbpPerUsd)
        root.put("serverUrl", settings.serverUrl)
        return writeText(settingsFile, root.toString())
    }

    // ------------------------------------------------------------------ internals

    /** A file written before categories existed has none of them: it gets the shop's first list. */
    private fun categoriesFrom(array: JSONArray?): List<String> {
        if (array == null) return Settings.DEFAULT_CATEGORIES
        val list = ArrayList<String>(array.length())
        for (index in 0 until array.length()) {
            val name = array.optString(index).trim()
            if (name.isNotEmpty()) list += name
        }
        return list
    }

    private fun customersFrom(array: JSONArray?): List<Customer> {
        if (array == null) return emptyList()
        val list = ArrayList<Customer>(array.length())
        for (index in 0 until array.length()) {
            val row = array.getJSONObject(index)
            val id = row.optString("id")
            val name = row.optString("name")
            if (id.isBlank()) error("customer without an id")
            list += Customer(
                id = id,
                name = name,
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

    private fun entriesFrom(array: JSONArray?): List<Entry> {
        if (array == null) return emptyList()
        val list = ArrayList<Entry>(array.length())
        for (index in 0 until array.length()) {
            val row = array.getJSONObject(index)
            val id = row.optString("id")
            val customerId = row.optString("customerId")
            if (id.isBlank() || customerId.isBlank()) error("entry without an id")
            val kind = EntryKind.valueOf(row.optString("kind", EntryKind.DEBT.name))
            val currency = Currency.valueOf(row.optString("currency", Currency.USD.name))
            list += Entry(
                id = id,
                customerId = customerId,
                kind = kind,
                amount = row.optLong("amount", 0L),
                currency = currency,
                date = row.optString("date"),
                note = row.optString("note"),
                createdAt = row.optLong("createdAt", 0L),
                category = row.optString("category"),
                rev = row.optLong("rev", 0L)
            )
        }
        return list
    }

    private fun customerToJson(customer: Customer): JSONObject = JSONObject().apply {
        put("id", customer.id)
        put("name", customer.name)
        put("phone", customer.phone)
        put("notes", customer.notes)
        put("createdAt", customer.createdAt)
        put("promiseDate", customer.promiseDate)
        put("accountNo", customer.accountNo)
        put("rev", customer.rev)
    }

    private fun entryToJson(entry: Entry): JSONObject = JSONObject().apply {
        put("id", entry.id)
        put("customerId", entry.customerId)
        put("kind", entry.kind.name)
        put("amount", entry.amount)
        put("currency", entry.currency.name)
        put("date", entry.date)
        put("note", entry.note)
        put("createdAt", entry.createdAt)
        put("category", entry.category)
        put("rev", entry.rev)
    }

    /** Reads the file, and its `.bak` when the file itself cannot be read. */
    private fun readText(file: File): String? {
        val direct = runCatching { file.takeIf { it.exists() }?.readText() }.getOrNull()
        if (direct != null && runCatching { JSONObject(direct) }.isSuccess) return direct
        val backup = File(file.parentFile, file.name + ".bak")
        val fromBackup = runCatching { backup.takeIf { it.exists() }?.readText() }.getOrNull()
        if (fromBackup != null && runCatching { JSONObject(fromBackup) }.isSuccess) {
            recovered += file.name
            return fromBackup
        }
        if (file.exists() && direct != null) damaged += file.name
        return null
    }

    private fun writeText(file: File, text: String): Boolean {
        if (file.name in damaged || file.name in newer) return false
        val temp = File(file.parentFile, file.name + ".tmp")
        val backup = File(file.parentFile, file.name + ".bak")
        val backupTemp = File(file.parentFile, file.name + ".bak.tmp")
        return try {
            temp.writeText(text)
            if (file.exists() && parses(file)) {
                backupTemp.writeBytes(file.readBytes())
                if (!backupTemp.renameTo(backup)) error("the previous file could not be kept")
            }
            if (!temp.renameTo(file)) error("the new file could not be put in place")
            true
        } catch (t: Throwable) {
            temp.delete()
            backupTemp.delete()
            false
        }
    }

    private fun parses(file: File): Boolean =
        runCatching { JSONObject(file.readText()) }.isSuccess

    companion object {
        const val FORMAT = 1
    }
}
