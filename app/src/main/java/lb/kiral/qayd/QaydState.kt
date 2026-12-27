package lb.kiral.qayd

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lb.kiral.qayd.data.Backup
import lb.kiral.qayd.data.Store
import lb.kiral.qayd.ui.ThemeMode
import lb.kiral.qayd.update.UpdateCheck
import java.util.UUID

/** The three places the app can be in, one tap apart on the floating bar. */
enum class Tab { HOME, CUSTOMERS, DEBTS, REPORTS }

/** Where an entry screen was opened from, so saving returns him to the list he came from. */
enum class EntryOrigin { CUSTOMER, DEBTS, HOME }

sealed interface Route {
    val depth: Int

    data object Home : Route {
        override val depth: Int get() = 0
    }

    data class Customer(val id: String) : Route {
        override val depth: Int get() = 1
    }

    data class Form(
        val customerId: String,
        val kind: EntryKind,
        val entryId: String? = null,
        val origin: EntryOrigin = EntryOrigin.CUSTOMER
    ) : Route {
        override val depth: Int get() = 2
    }

    /** The account of one customer, ready to send. */
    data class Statement(val customerId: String) : Route {
        override val depth: Int get() = 2
    }

}

/**
 * Everything the screens read and change, in one place. The file on the phone is the truth: a change
 * is written first and only then shown, so what the shopkeeper sees is what he keeps.
 */
class QaydState(val store: Store) {

    var ledger by mutableStateOf(Ledger())
        private set

    var settings by mutableStateOf(Settings())
        private set

    var route by mutableStateOf<Route>(Route.Home)
    var tab by mutableStateOf(Tab.HOME)
    var currencyFilter by mutableStateOf<Currency?>(null)
    var customerFilter by mutableStateOf<String?>(null)
    var showCustomerPicker by mutableStateOf(false)
    var showFilterPicker by mutableStateOf(false)
    var pickerKind by mutableStateOf(EntryKind.DEBT)
    var query by mutableStateOf("")
    var searchOpen by mutableStateOf(false)
    var theme by mutableStateOf(ThemeMode.DARK)
    var update by mutableStateOf<UpdateCheck.Release?>(null)
    var updateProgress by mutableStateOf<Float?>(null)
    var message by mutableStateOf<String?>(null)

    var showNewCustomer by mutableStateOf(false)
    var showMenu by mutableStateOf(false)
    var showCustomerMenu by mutableStateOf(false)
    var editingCustomer by mutableStateOf<Customer?>(null)
    var deletingCustomer by mutableStateOf<Customer?>(null)
    var actionsForEntry by mutableStateOf<Entry?>(null)
    var deletingEntry by mutableStateOf<Entry?>(null)
    var dateSheetOpen by mutableStateOf(false)
    var showOverdue by mutableStateOf(false)
    var reportPeriod by mutableStateOf(ReportPeriod.MONTH)
    var showCategories by mutableStateOf(false)
    var showRate by mutableStateOf(false)
    var promiseSheetOpen by mutableStateOf(false)

    val customers: List<Customer> get() = ledger.customers
    val entries: List<Entry> get() = ledger.entries

    fun load() {
        ledger = store.loadLedger()
        numberTheCustomersWithoutOne()
        settings = store.loadSettings()
        theme = runCatching { ThemeMode.valueOf(settings.theme.uppercase()) }.getOrDefault(ThemeMode.DARK)
        if (store.damagedFiles().isNotEmpty()) {
            message = "تعذّر قراءة الملف، والبيانات محفوظة كما هي"
        } else if (store.recoveredFiles().isNotEmpty()) {
            message = "رجعت البيانات من النسخة الاحتياطية"
        }
    }

    fun customer(id: String): Customer? = customers.firstOrNull { it.id == id }
    fun entry(id: String): Entry? = entries.firstOrNull { it.id == id }

    fun back() {
        val current = route
        route = when (current) {
            is Route.Home -> Route.Home
            is Route.Customer -> Route.Home
            is Route.Statement -> Route.Customer(current.customerId)
            is Route.Form -> when (current.origin) {
                EntryOrigin.CUSTOMER -> Route.Customer(current.customerId)
                EntryOrigin.DEBTS -> {
                    tab = Tab.DEBTS
                    Route.Home
                }
                EntryOrigin.HOME -> {
                    tab = Tab.HOME
                    Route.Home
                }
            }
        }
    }

    /** Saving lands back where he started: his card, or the list he was reading. */
    fun finishEntry(customerId: String, origin: EntryOrigin) {
        when (origin) {
            EntryOrigin.CUSTOMER -> route = Route.Customer(customerId)
            EntryOrigin.DEBTS -> {
                tab = Tab.DEBTS
                route = Route.Home
            }
            EntryOrigin.HOME -> {
                tab = Tab.HOME
                route = Route.Home
            }
        }
    }

    private fun persist(next: Ledger) {
        val ordered = next.ordered()
        if (store.saveLedger(ordered)) {
            ledger = ordered
        } else {
            message = "ما انحفظت التغييرات"
        }
    }

    fun addCustomer(name: String, phone: String, notes: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val customer = Customer(
            id = UUID.randomUUID().toString(),
            name = clean,
            phone = phone.trim(),
            notes = notes.trim(),
            createdAt = System.currentTimeMillis(),
            accountNo = nextAccountNo()
        )
        persist(ledger.copy(customers = ledger.customers + customer))
        message = "أُضيف الزبون"
        return true
    }

    /** The next number in the book: one past the highest ever given, so a number is never reused. */
    private fun nextAccountNo(): Int = (customers.maxOfOrNull { it.accountNo } ?: 0) + 1

    /**
     * A customer from before the numbers existed gets his on the first launch that sees him: the
     * oldest customer first, each taking the lowest number nobody holds. It is written once and then
     * never changes, so a statement he has already sent still matches his card.
     */
    private fun numberTheCustomersWithoutOne() {
        if (customers.none { it.accountNo <= 0 }) return
        val taken = customers.map { it.accountNo }.filter { it > 0 }.toMutableSet()
        var next = 1
        val numbered = customers
            .sortedWith(compareBy<Customer> { it.createdAt }.thenBy { it.id })
            .map { customer ->
                if (customer.accountNo > 0) return@map customer
                while (next in taken) next++
                taken += next
                customer.copy(accountNo = next)
            }
        persist(ledger.copy(customers = numbered))
    }

    fun updateCustomer(customer: Customer) {
        persist(ledger.copy(customers = ledger.customers.map { if (it.id == customer.id) customer else it }))
        message = "حُفظ التعديل"
    }

    fun deleteCustomer(id: String) {
        persist(
            Ledger(
                customers = ledger.customers.filterNot { it.id == id },
                entries = ledger.entries.filterNot { it.customerId == id }
            )
        )
        if (route is Route.Customer && (route as Route.Customer).id == id) route = Route.Home
        message = "حُذف الزبون"
    }

    fun saveEntry(
        customerId: String,
        kind: EntryKind,
        amount: Long,
        currency: Currency,
        date: String,
        note: String,
        entryId: String? = null,
        category: String = ""
    ): Boolean {
        if (amount <= 0L) return false
        val existing = entryId?.let { entry(it) }
        val saved = Entry(
            id = existing?.id ?: UUID.randomUUID().toString(),
            customerId = customerId,
            kind = kind,
            amount = amount,
            currency = currency,
            date = date,
            note = note.trim(),
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            category = category.trim()
        )
        persist(ledger.copy(entries = ledger.entries.filterNot { it.id == saved.id } + saved))
        if (saved.category.isNotBlank()) rememberCategory(saved.category)
        message = when {
            existing != null -> "حُفظ التعديل"
            kind == EntryKind.DEBT -> "سُجّل الدين"
            else -> "سُجّلت الدفعة"
        }
        return true
    }

    fun deleteEntry(id: String) {
        persist(ledger.copy(entries = ledger.entries.filterNot { it.id == id }))
        message = "حُذفت الحركة"
    }

    /** The day he promised to pay by, or blank to take the promise back. */
    fun setPromise(customerId: String, date: String) {
        val customer = customer(customerId) ?: return
        persist(ledger.copy(customers = ledger.customers.map { if (it.id == customerId) customer.copy(promiseDate = date) else it }))
        message = if (date.isBlank()) "أُزيل الوعد" else "حُفظ الوعد"
    }

    fun rememberCategory(name: String) {
        if (name.isBlank() || settings.lastCategory == name) return
        settings = settings.copy(lastCategory = name)
        store.saveSettings(settings)
    }

    fun addCategory(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        if (settings.categories.any { it == clean }) return false
        settings = settings.copy(categories = settings.categories + clean)
        store.saveSettings(settings)
        message = "أُضيفت الفئة"
        return true
    }

    /** Renaming carries the movements with it, so no debt is left under a name he no longer keeps. */
    fun renameCategory(from: String, to: String): Boolean {
        val clean = to.trim()
        if (clean.isEmpty() || from == clean) return false
        if (settings.categories.any { it == clean }) return false
        settings = settings.copy(
            categories = settings.categories.map { if (it == from) clean else it },
            lastCategory = if (settings.lastCategory == from) clean else settings.lastCategory
        )
        store.saveSettings(settings)
        persist(ledger.copy(entries = ledger.entries.map { if (it.category == from) it.copy(category = clean) else it }))
        message = "حُفظت الفئة"
        return true
    }

    /** Taking a category out of the list leaves the debts that already carry it untouched. */
    fun deleteCategory(name: String) {
        settings = settings.copy(
            categories = settings.categories.filterNot { it == name },
            lastCategory = if (settings.lastCategory == name) "" else settings.lastCategory
        )
        store.saveSettings(settings)
        message = "حُذفت الفئة"
    }

    /** What every category carries over the chosen period: how many debts, and how much. */
    fun reportByCategory(period: ReportPeriod = ReportPeriod.ALL): List<CategoryReport> =
        Reports.byCategory(
            Reports.inPeriod(ledger.entries, period, QDate.todayIso()),
            settings.categories
        )

    /** The rate is his own, kept on the phone; nothing fetches it from anywhere. */
    fun setRate(liraPerDollar: Long) {
        settings = settings.copy(rateLbpPerUsd = if (liraPerDollar > 0L) liraPerDollar else 0L)
        store.saveSettings(settings)
        message = if (settings.rateLbpPerUsd > 0L) "حُفظ سعر الصرف" else "أُزيل سعر الصرف"
    }

    /** The two balances as one approximate dollar figure, or null when he has not set a rate. */
    fun approximateUsd(usd: Long, lbp: Long): Long? =
        Money.approximateUsd(usd, lbp, settings.rateLbpPerUsd)

    fun chooseTheme(mode: ThemeMode) {
        theme = mode
        settings = settings.copy(theme = mode.name.lowercase())
        store.saveSettings(settings)
    }

    fun dismissUpdate(version: String) {
        settings = settings.copy(dismissedUpdate = version)
        store.saveSettings(settings)
        update = null
    }

    suspend fun refreshUpdate() {
        val release = withContext(Dispatchers.IO) { UpdateCheck.latest() } ?: return
        if (UpdateCheck.isNewer(release.tag, BuildConfig.VERSION_NAME) && settings.dismissedUpdate != release.tag) {
            update = release
        }
    }

    fun exportTo(context: Context, uri: Uri): Boolean {
        val text = Backup.exportJson(ledger, System.currentTimeMillis(), store)
        val written = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: error("no stream")
        }.isSuccess
        if (written) {
            settings = settings.copy(lastExportAt = System.currentTimeMillis())
            store.saveSettings(settings)
            message = "تم تصدير النسخة"
        } else {
            message = "ما قدرنا نصدّر الملف"
        }
        return written
    }

    fun importFrom(context: Context, uri: Uri): Boolean {
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        val incoming = text?.let { Backup.parse(it) }
        if (incoming == null) {
            message = "الملف ليس نسخة من قيد"
            return false
        }
        val (merged, counts) = Backup.merge(ledger, incoming)
        if (store.damagedFiles().isNotEmpty() || store.newerFiles().isNotEmpty()) {
            if (store.recoverWith(merged)) {
                ledger = merged.ordered()
                message = "تم استرجاع الملف من النسخة"
            } else {
                message = "ما قدرنا نكتب الملف"
                return false
            }
        } else {
            persist(merged)
        }
        message = when {
            counts.total == 0 && counts.entriesSkipped + counts.customersSkipped > 0 -> "لا جديد في الملف"
            counts.total == 0 -> "الملف فاضي"
            else -> "تم الاستيراد: ${counts.total} جديد"
        }
        return true
    }
}


/** One line of the category report: a category, how many debts, and what they come to. */
data class CategoryReport(
    val name: String,
    val count: Int,
    val usd: Long,
    val lbp: Long
)
