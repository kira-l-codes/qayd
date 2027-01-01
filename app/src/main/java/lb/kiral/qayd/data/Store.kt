package lb.kiral.qayd.data

import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import lb.kiral.qayd.PaymentMethod
import lb.kiral.qayd.Product
import lb.kiral.qayd.ProductUnit
import lb.kiral.qayd.ReminderLog
import lb.kiral.qayd.Sale
import lb.kiral.qayd.SaleItem
import lb.kiral.qayd.SaleKind
import lb.kiral.qayd.SalePayment
import lb.kiral.qayd.SaleStatus
import lb.kiral.qayd.Variant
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
                entries = entriesFrom(root.optJSONArray("entries")),
                products = productsFrom(root.optJSONArray("products")),
                variants = variantsFrom(root.optJSONArray("variants")),
                sales = salesFrom(root.optJSONArray("sales")),
                reminders = remindersFrom(root.optJSONArray("reminders"))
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
        val products = JSONArray()
        for (product in ledger.products) products.put(productToJson(product))
        val variants = JSONArray()
        for (variant in ledger.variants) variants.put(variantToJson(variant))
        root.put("products", products)
        root.put("variants", variants)
        val sales = JSONArray()
        for (sale in ledger.sales) sales.put(saleToJson(sale))
        root.put("sales", sales)
        val reminders = JSONArray()
        for (reminder in ledger.reminders) reminders.put(reminderToJson(reminder))
        root.put("reminders", reminders)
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
            shopPhone = root.optString("shopPhone"),
            reminderTemplates = templatesFrom(root.optJSONObject("reminderTemplates")),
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
        root.put("shopPhone", settings.shopPhone)
        val templates = JSONObject()
        for ((stage, text) in settings.reminderTemplates) if (text.isNotBlank()) templates.put(stage, text)
        root.put("reminderTemplates", templates)
        root.put("serverUrl", settings.serverUrl)
        return writeText(settingsFile, root.toString())
    }

    // ------------------------------------------------------------------ internals

    /** A file written before categories existed has none of them: it gets the shop's first list. */
    private fun templatesFrom(root: JSONObject?): Map<String, String> {
        if (root == null) return emptyMap()
        val out = LinkedHashMap<String, String>()
        for (key in root.keys()) {
            val text = root.optString(key).trim()
            if (text.isNotEmpty()) out[key] = text
        }
        return out
    }

    private fun categoriesFrom(array: JSONArray?): List<String> {
        if (array == null) return Settings.DEFAULT_CATEGORIES
        val list = ArrayList<String>(array.length())
        for (index in 0 until array.length()) {
            val name = array.optString(index).trim()
            if (name.isNotEmpty()) list += name
        }
        return list
    }

    private fun productToJson(p: Product): JSONObject = JSONObject().apply {
        put("id", p.id)
        put("name", p.name)
        put("sku", p.sku)
        put("barcode", p.barcode)
        put("unit", p.unit.name)
        put("category", p.category)
        put("priceUsd", p.priceUsd)
        put("priceLbp", p.priceLbp)
        put("costUsd", p.costUsd)
        put("costLbp", p.costLbp)
        put("trackStock", p.trackStock)
        put("archived", p.archived)
        put("createdAt", p.createdAt)
        put("rev", p.rev)
    }

    private fun variantToJson(v: Variant): JSONObject = JSONObject().apply {
        put("id", v.id)
        put("productId", v.productId)
        put("name", v.name)
        put("options", v.options)
        put("sku", v.sku)
        put("barcode", v.barcode)
        v.priceUsd?.let { put("priceUsd", it) }
        v.priceLbp?.let { put("priceLbp", it) }
        v.costUsd?.let { put("costUsd", it) }
        v.costLbp?.let { put("costLbp", it) }
        put("isDefault", v.isDefault)
        put("createdAt", v.createdAt)
        put("rev", v.rev)
    }

    private fun productsFrom(array: JSONArray?): List<Product> {
        if (array == null) return emptyList()
        val list = ArrayList<Product>(array.length())
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            list += Product(
                id = id,
                name = row.optString("name"),
                sku = row.optString("sku"),
                barcode = row.optString("barcode"),
                unit = runCatching { ProductUnit.valueOf(row.optString("unit", ProductUnit.PIECE.name)) }.getOrDefault(ProductUnit.PIECE),
                category = row.optString("category"),
                priceUsd = row.optLong("priceUsd", 0L),
                priceLbp = row.optLong("priceLbp", 0L),
                costUsd = row.optLong("costUsd", 0L),
                costLbp = row.optLong("costLbp", 0L),
                trackStock = row.optBoolean("trackStock", false),
                archived = row.optBoolean("archived", false),
                createdAt = row.optLong("createdAt", 0L),
                rev = row.optLong("rev", 0L)
            )
        }
        return list
    }

    private fun variantsFrom(array: JSONArray?): List<Variant> {
        if (array == null) return emptyList()
        val list = ArrayList<Variant>(array.length())
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val id = row.optString("id")
            val productId = row.optString("productId")
            if (id.isBlank() || productId.isBlank()) continue
            list += Variant(
                id = id,
                productId = productId,
                name = row.optString("name"),
                options = row.optString("options").ifBlank { "{}" },
                sku = row.optString("sku"),
                barcode = row.optString("barcode"),
                priceUsd = if (row.has("priceUsd")) row.optLong("priceUsd") else null,
                priceLbp = if (row.has("priceLbp")) row.optLong("priceLbp") else null,
                costUsd = if (row.has("costUsd")) row.optLong("costUsd") else null,
                costLbp = if (row.has("costLbp")) row.optLong("costLbp") else null,
                isDefault = row.optBoolean("isDefault", false),
                createdAt = row.optLong("createdAt", 0L),
                rev = row.optLong("rev", 0L)
            )
        }
        return list
    }

    private fun reminderToJson(r: ReminderLog): JSONObject = JSONObject().apply {
        put("id", r.id)
        put("customerId", r.customerId)
        put("kind", r.kind)
        put("stage", r.stage)
        put("channel", r.channel)
        put("sentAt", r.sentAt)
        put("amountUsd", r.amountUsd)
        put("amountLbp", r.amountLbp)
        put("rev", r.rev)
    }

    private fun remindersFrom(array: JSONArray?): List<ReminderLog> {
        if (array == null) return emptyList()
        val list = ArrayList<ReminderLog>(array.length())
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val id = row.optString("id")
            val customerId = row.optString("customerId")
            if (id.isBlank() || customerId.isBlank()) continue
            list += ReminderLog(
                id = id,
                customerId = customerId,
                kind = row.optString("kind", "reminder"),
                stage = row.optString("stage"),
                channel = row.optString("channel", "whatsapp"),
                sentAt = row.optString("sentAt"),
                amountUsd = row.optLong("amountUsd", 0L),
                amountLbp = row.optLong("amountLbp", 0L),
                rev = row.optLong("rev", 0L)
            )
        }
        return list
    }

    private fun saleToJson(s: Sale): JSONObject = JSONObject().apply {
        put("id", s.id)
        put("customerId", s.customerId)
        put("userId", s.userId)
        put("kind", s.kind.name)
        put("currency", s.currency.name)
        put("subtotal", s.subtotal)
        put("discount", s.discount)
        put("total", s.total)
        put("status", s.status.name)
        put("date", s.date)
        put("voidedAt", s.voidedAt)
        put("createdAt", s.createdAt)
        put("rev", s.rev)
        val items = JSONArray()
        for (item in s.items) {
            items.put(JSONObject().apply {
                put("id", item.id)
                put("saleId", item.saleId)
                put("productId", item.productId)
                item.variantId?.let { put("variantId", it) }
                put("name", item.name)
                put("unit", item.unit.name)
                put("unitPrice", item.unitPrice)
                put("quantity", item.quantity)
                put("lineTotal", item.lineTotal)
                put("rev", item.rev)
            })
        }
        put("items", items)
        val payments = JSONArray()
        for (payment in s.payments) {
            payments.put(JSONObject().apply {
                put("id", payment.id)
                put("saleId", payment.saleId)
                put("method", payment.method.name)
                put("amount", payment.amount)
                put("currency", payment.currency.name)
                put("rev", payment.rev)
            })
        }
        put("payments", payments)
    }

    private fun salesFrom(array: JSONArray?): List<Sale> {
        if (array == null) return emptyList()
        val list = ArrayList<Sale>(array.length())
        for (index in 0 until array.length()) {
            val row = array.optJSONObject(index) ?: continue
            val id = row.optString("id")
            if (id.isBlank()) continue
            val items = ArrayList<SaleItem>()
            val itemRows = row.optJSONArray("items") ?: JSONArray()
            for (i in 0 until itemRows.length()) {
                val line = itemRows.optJSONObject(i) ?: continue
                items += SaleItem(
                    id = line.optString("id"),
                    saleId = line.optString("saleId").ifBlank { id },
                    productId = line.optString("productId"),
                    variantId = line.optString("variantId").ifBlank { null },
                    name = line.optString("name"),
                    unit = runCatching { ProductUnit.valueOf(line.optString("unit", ProductUnit.PIECE.name)) }.getOrDefault(ProductUnit.PIECE),
                    unitPrice = line.optLong("unitPrice", 0L),
                    quantity = line.optLong("quantity", 1L),
                    lineTotal = line.optLong("lineTotal", 0L),
                    rev = line.optLong("rev", 0L)
                )
            }
            val payments = ArrayList<SalePayment>()
            val paymentRows = row.optJSONArray("payments") ?: JSONArray()
            for (i in 0 until paymentRows.length()) {
                val pay = paymentRows.optJSONObject(i) ?: continue
                payments += SalePayment(
                    id = pay.optString("id"),
                    saleId = pay.optString("saleId").ifBlank { id },
                    method = PaymentMethod.of(pay.optString("method", "cash")),
                    amount = pay.optLong("amount", 0L),
                    currency = runCatching { Currency.valueOf(pay.optString("currency", Currency.USD.name)) }.getOrDefault(Currency.USD),
                    rev = pay.optLong("rev", 0L)
                )
            }
            list += Sale(
                id = id,
                customerId = row.optString("customerId"),
                userId = row.optString("userId"),
                kind = SaleKind.of(row.optString("kind", "cash")),
                currency = runCatching { Currency.valueOf(row.optString("currency", Currency.USD.name)) }.getOrDefault(Currency.USD),
                subtotal = row.optLong("subtotal", 0L),
                discount = row.optLong("discount", 0L),
                total = row.optLong("total", 0L),
                status = SaleStatus.of(row.optString("status", "completed")),
                date = row.optString("date"),
                voidedAt = row.optString("voidedAt"),
                items = items,
                payments = payments,
                createdAt = row.optLong("createdAt", 0L),
                rev = row.optLong("rev", 0L)
            )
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
                rev = row.optLong("rev", 0L),
                disputedAt = row.optString("disputedAt")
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
                rev = row.optLong("rev", 0L),
                saleId = row.optString("saleId"),
                saleItemsCount = row.optInt("saleItemsCount", 0)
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
        if (customer.disputedAt.isNotBlank()) put("disputedAt", customer.disputedAt)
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
        if (entry.saleId.isNotBlank()) put("saleId", entry.saleId)
        if (entry.saleItemsCount > 0) put("saleItemsCount", entry.saleItemsCount)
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
