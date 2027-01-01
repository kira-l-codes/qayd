package lb.kiral.qayd

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import lb.kiral.qayd.data.Backup
import lb.kiral.qayd.data.PendingMutation
import lb.kiral.qayd.data.SaleIds
import lb.kiral.qayd.data.Store
import lb.kiral.qayd.data.SyncConflict
import lb.kiral.qayd.data.SyncHttp
import lb.kiral.qayd.data.SyncHttpException
import lb.kiral.qayd.data.SyncLogic
import lb.kiral.qayd.data.SyncState
import lb.kiral.qayd.data.SyncStore
import lb.kiral.qayd.data.SyncTransport
import lb.kiral.qayd.ui.ThemeMode
import lb.kiral.qayd.update.UpdateCheck
import org.json.JSONArray
import org.json.JSONObject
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

    /** What the shop sells, reachable from the menu. */
    data object Products : Route {
        override val depth: Int get() = 1
    }

    data class ProductForm(val id: String? = null) : Route {
        override val depth: Int get() = 2
    }

    /** The counter: picking what is being sold and how it is paid. */
    data object Till : Route {
        override val depth: Int get() = 1
    }

    /** Every receipt the shop wrote, newest first. */
    data object Sales : Route {
        override val depth: Int get() = 1
    }

    /** The debts worth a word, and the four stages of saying it. */
    data object Reminders : Route {
        override val depth: Int get() = 1
    }

    data class Receipt(val id: String) : Route {
        override val depth: Int get() = 2
    }
}

/**
 * Everything the screens read and change, in one place. The file on the phone is the truth: a change
 * is written first and only then shown, so what the shopkeeper sees is what he keeps.
 */
class QaydState(
    val store: Store,
    val syncStore: SyncStore = SyncStore(store.dir),
    private val transport: SyncTransport = SyncHttp
) {

    var ledger by mutableStateOf(Ledger())
        private set

    var settings by mutableStateOf(Settings())
        private set

    /** The server link: token, account, cursor and the mutations waiting to be pushed. */
    var sync by mutableStateOf(SyncState())
        private set

    var syncing by mutableStateOf(false)
        private set

    /**
     * Why the last sync did not finish, or null. An empty shop and a failed pull must never look
     * the same on screen, so the screen reads this and says it out loud.
     */
    var syncProblem by mutableStateOf<String?>(null)
        private set

    /**
     * Work that belongs to the app, not to a screen. The sign-in screen is gone the moment sign-in
     * succeeds, and with it the coroutine that pressed the button; the pull that follows sign-in
     * must not be cancelled with it.
     */
    private val work = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The pull started by sign-in or by the app opening, so a caller can wait for it if it wants. */
    internal var backgroundSync: Job? = null
        private set

    fun syncNowInBackground(announce: Boolean = false): Job {
        val job = work.launch { syncNow(announce) }
        backgroundSync = job
        return job
    }

    /**
     * One door for every automatic sync: the app opening, the app coming back to the front, the
     * network coming back. Each of them does exactly what the others do, and the Settings button
     * goes through the same call, so no trigger can ever do less than another.
     */
    fun autoSync(): Job {
        // The app is in front, or the network is back: the wait is over. Sitting out a backoff that
        // was armed while the phone was offline is what made a return to the network feel stuck.
        clearBackoff()
        return syncNowInBackground(announce = false)
    }

    private var pollJob: Job? = null

    /**
     * While the app is on screen it asks the server what is new every 30 seconds: a change made on
     * the dashboard should appear without him touching anything. Half a minute is short enough to
     * feel live in a shop and long enough that a phone left open is not talking to the server
     * constantly; each ask is one small request carrying a cursor. Nothing runs in the background.
     */
    fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = work.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                syncNow(announce = false)
            }
        }
    }

    /** The app left the front: stop asking until it comes back. */
    fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    /** Drops the queue's next-try times so everything waiting is due now. */
    private fun clearBackoff() {
        retryJob?.cancel()
        retryJob = null
        if (sync.pending.none { it.nextTryAt > 0L }) return
        sync = sync.copy(pending = sync.pending.map { it.copy(nextTryAt = 0L) })
        syncStore.save(sync)
    }

    private var pushSoonJob: Job? = null

    /** How many syncs in a row have failed; a single blip is not worth telling him about. */
    private var failuresInARow = 0

    /** The changes a failed request was carrying, so exactly those take the backoff. */
    private var inFlight: Set<String> = emptySet()

    private var retryJob: Job? = null

    /**
     * A change was just written to the phone. It goes up on its own, a moment after the last change
     * in a burst, instead of waiting for the app to be closed and opened again.
     */
    private fun syncSoon() {
        if (!sync.signedIn) return
        pushSoonJob?.cancel()
        pushSoonJob = work.launch {
            delay(PUSH_DELAY_MS)
            syncNow(announce = false)
        }
        backgroundSync = pushSoonJob
    }

    var showLogin by mutableStateOf(false)

    val signedIn: Boolean get() = sync.signedIn
    val isEmployee: Boolean get() = sync.isEmployee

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
    var showPhone by mutableStateOf(false)
    var showConflicts by mutableStateOf(false)
    var showServer by mutableStateOf(false)
    var promiseSheetOpen by mutableStateOf(false)

    val customers: List<Customer> get() = ledger.customers
    val entries: List<Entry> get() = ledger.entries
    val products: List<Product> get() = ledger.products
    val variants: List<Variant> get() = ledger.variants

    /** The shop's switch for the variant control: a display choice, never a data rule. */
    val variantsEnabled: Boolean get() = sync.variantsEnabled

    fun product(id: String): Product? = ledger.products.firstOrNull { it.id == id }
    fun variantsOf(productId: String): List<Variant> = ledger.variants.filter { it.productId == productId }

    /**
     * Writes a product on the phone and queues it, exactly like a customer. Prices are integers in
     * hundredths of their own currency; a product needs a name and at least one price. A barcode the
     * shop already uses is refused here, in his words, instead of being refused by the server later.
     */
    fun saveProduct(product: Product): Boolean {
        val clean = product.copy(
            name = product.name.trim().take(120),
            sku = product.sku.trim().take(64),
            barcode = product.barcode.trim().take(64),
            category = product.category.trim().take(64),
            priceUsd = product.priceUsd.coerceAtLeast(0L),
            priceLbp = product.priceLbp.coerceAtLeast(0L),
            costUsd = product.costUsd.coerceAtLeast(0L),
            costLbp = product.costLbp.coerceAtLeast(0L)
        )
        if (clean.name.isEmpty()) {
            message = "اسم المادة مطلوب"
            return false
        }
        if (clean.priceUsd <= 0L && clean.priceLbp <= 0L) {
            message = "حط سعر بالدولار أو بالليرة"
            return false
        }
        if (clean.barcode.isNotEmpty() && barcodeTaken(clean.barcode, clean.id)) {
            message = "الباركود مستعمل بمادة تانية"
            return false
        }
        val existing = product(clean.id)
        val saved = clean.copy(createdAt = existing?.createdAt ?: System.currentTimeMillis(), rev = existing?.rev ?: 0L)
        persist(
            ledger.copy(
                products = ledger.products.filterNot { it.id == saved.id } + saved
            )
        )
        queueUpsert("product", saved.id, saved.rev, SyncLogic.productPayload(saved))
        return true
    }

    /** A product is never destroyed: archiving it hides it, and un-archiving brings it back. */
    fun archiveProduct(id: String, archived: Boolean) {
        val existing = product(id) ?: return
        val saved = existing.copy(archived = archived)
        persist(ledger.copy(products = ledger.products.map { if (it.id == id) saved else it }))
        queueUpsert("product", id, saved.rev, SyncLogic.productPayload(saved))
    }

    fun saveVariant(variant: Variant): Boolean {
        val clean = variant.copy(name = variant.name.trim().take(80))
        if (clean.barcode.isNotEmpty() && barcodeTaken(clean.barcode, clean.id)) {
            message = "الباركود مستعمل بمادة تانية"
            return false
        }
        val existing = ledger.variants.firstOrNull { it.id == clean.id }
        val saved = clean.copy(createdAt = existing?.createdAt ?: System.currentTimeMillis(), rev = existing?.rev ?: 0L)
        persist(ledger.copy(variants = ledger.variants.filterNot { it.id == saved.id } + saved))
        queueUpsert("variant", saved.id, saved.rev, SyncLogic.variantPayload(saved))
        return true
    }

    /** The default variant cannot be deleted; the server says so too, so the app never offers it. */
    fun deleteVariant(id: String) {
        val doomed = ledger.variants.firstOrNull { it.id == id } ?: return
        if (doomed.isDefault) return
        persist(ledger.copy(variants = ledger.variants.filterNot { it.id == id }))
        queueDelete("variant", id, doomed.rev)
    }

    private fun barcodeTaken(barcode: String, exceptId: String): Boolean =
        ledger.products.any { it.barcode == barcode && it.id != exceptId } ||
            ledger.variants.any { it.barcode == barcode && it.id != exceptId }

    fun load() {
        ledger = store.loadLedger()
        numberTheCustomersWithoutOne()
        settings = store.loadSettings()
        sync = syncStore.load()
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
            is Route.Products -> Route.Home
            is Route.ProductForm -> Route.Products
            is Route.Till -> Route.Home
            is Route.Sales -> Route.Home
            is Route.Reminders -> Route.Home
            is Route.Receipt -> Route.Sales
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
        queueUpsert("customer", customer.id, 0L, SyncLogic.customerPayload(customer))
        message = savedOnThePhone()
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
        queueUpsert("customer", customer.id, customer.rev, SyncLogic.customerPayload(customer))
        message = savedOnThePhone()
    }

    fun deleteCustomer(id: String) {
        val doomed = customer(id)
        val doomedEntries = ledger.entries.filter { it.customerId == id }
        persist(
            Ledger(
                customers = ledger.customers.filterNot { it.id == id },
                entries = ledger.entries.filterNot { it.customerId == id }
            )
        )
        rememberPending {
            SyncLogic.enqueueCustomerDelete(it, id, doomed?.rev ?: 0L, doomedEntries.map { entry -> entry.id }, sync.shopId)
        }
        if (route is Route.Customer && (route as Route.Customer).id == id) route = Route.Home
        message = savedOnThePhone()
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
            category = category.trim(),
            rev = existing?.rev ?: 0L
        )
        persist(ledger.copy(entries = ledger.entries.filterNot { it.id == saved.id } + saved))
        queueUpsert("entry", saved.id, saved.rev, SyncLogic.entryPayload(saved))
        if (saved.category.isNotBlank()) rememberCategory(saved.category)
        message = savedOnThePhone()
        return true
    }

    fun deleteEntry(id: String) {
        val doomed = entry(id)
        persist(ledger.copy(entries = ledger.entries.filterNot { it.id == id }))
        queueDelete("entry", id, doomed?.rev ?: 0L)
        message = savedOnThePhone()
    }

    // ------------------------------------------------------------------ the till

    fun sale(id: String): Sale? = ledger.sales.firstOrNull { it.id == id }

    /** Newest first, which is how the sales list reads. */
    val sales: List<Sale> get() = ledger.sales

    /**
     * What the server says this account may do. The role is only a word on the screen: the three
     * flags decide the controls, and the server's refusal stays the real gate. Before the flags have
     * arrived, nothing is granted.
     */
    val canDiscount: Boolean get() = sync.canDiscount == true

    val canCredit: Boolean get() = sync.canCredit == true

    val canManageProducts: Boolean get() = sync.canManageProducts == true

    /** Voiding is the owner's by the contract, not by a flag: only he may, and only on the same day. */
    val canVoid: Boolean get() = !sync.isEmployee

    fun canVoid(sale: Sale): Boolean =
        canVoid && !sale.isVoided && sale.date == QDate.todayIso()

    /**
     * Rings up one receipt. The whole sale is written locally at once, with the debt a credit sale
     * owes, so the balances are right with no network; then the sale alone rides the silent queue.
     * The server owns the arithmetic, so nothing here decides what the total means — it copies the
     * lines as they were rung up and lets the server agree.
     */
    fun ringUpSale(
        kind: SaleKind,
        currency: Currency,
        customerId: String,
        discount: Long,
        lines: List<SaleLine>,
        method: PaymentMethod = PaymentMethod.CASH,
        date: String = QDate.todayIso()
    ): SaleResult {
        if (lines.isEmpty()) return SaleResult.Refused("ما في ولا صنف بالبيع")
        val subtotal = lines.sumOf { it.unitPrice * it.quantity }
        if (subtotal <= 0L) return SaleResult.Refused("البيع بلا مبلغ")
        if (discount < 0L || discount > subtotal) return SaleResult.Refused("الخصم أكبر من مجموع البيع")
        if (discount > 0L && !canDiscount) return SaleResult.Refused("الخصم متاح لصاحب المحل فقط.")
        if (kind == SaleKind.CREDIT) {
            if (!canCredit) return SaleResult.Refused("البيع بالدين متاح لصاحب المحل فقط.")
            if (customerId.isBlank()) return SaleResult.Refused("الزبون غير موجود")
            if (customer(customerId) == null) return SaleResult.Refused("الزبون غير موجود")
        } else if (customerId.isNotBlank() && customer(customerId) == null) {
            return SaleResult.Refused("الزبون غير موجود")
        }
        val total = subtotal - discount
        val saleId = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        val items = lines.map { line ->
            SaleItem(
                id = UUID.randomUUID().toString(),
                saleId = saleId,
                productId = line.productId,
                variantId = line.variantId,
                name = line.name,
                unit = line.unit,
                unitPrice = line.unitPrice,
                quantity = line.quantity,
                lineTotal = line.unitPrice * line.quantity
            )
        }
        val payments = if (kind == SaleKind.CASH) {
            listOf(SalePayment(id = UUID.randomUUID().toString(), saleId = saleId, method = method, amount = total, currency = currency))
        } else {
            emptyList()
        }
        val sale = Sale(
            id = saleId,
            customerId = customerId,
            userId = "",
            kind = kind,
            currency = currency,
            subtotal = subtotal,
            discount = discount,
            total = total,
            status = SaleStatus.COMPLETED,
            date = date,
            items = items,
            payments = payments,
            createdAt = createdAt
        )
        val nextEntries = if (kind == SaleKind.CREDIT) {
            ledger.entries + Entry(
                // The same id the server computes, so its copy merges into this row instead of
                // showing the debt twice.
                id = SaleIds.debtEntry(saleId),
                customerId = customerId,
                kind = EntryKind.DEBT,
                amount = total,
                currency = currency,
                date = date,
                note = "",
                createdAt = createdAt,
                saleId = saleId,
                saleItemsCount = items.size
            )
        } else {
            ledger.entries
        }
        persist(ledger.copy(sales = ledger.sales + sale, entries = nextEntries))
        queueUpsert("sale", sale.id, 0L, SyncLogic.salePayload(sale))
        message = null
        return SaleResult.Saved(sale)
    }

    /**
     * Voids a receipt: the sale stays where it is and the ledger gets the reversal the server would
     * write, with the id both sides compute, so the pull merges them. Voiding twice does nothing the
     * second time.
     */
    fun voidSale(id: String): SaleResult {
        val sale = sale(id) ?: return SaleResult.Refused("البيع غير موجود")
        if (sale.isVoided) return SaleResult.Saved(sale)
        if (!canVoid) return SaleResult.Refused("إلغاء البيع متاح لصاحب المحل فقط.")
        if (sale.date != QDate.todayIso()) return SaleResult.Refused("الإلغاء مسموح بنفس اليوم فقط")
        val voided = sale.copy(status = SaleStatus.VOIDED, voidedAt = QDate.todayIso())
        val nextEntries = if (sale.kind == SaleKind.CREDIT) {
            ledger.entries + Entry(
                id = SaleIds.voidEntry(sale.id),
                customerId = sale.customerId,
                kind = EntryKind.PAYMENT,
                amount = sale.total,
                currency = sale.currency,
                date = sale.date,
                note = "إلغاء بيع",
                createdAt = System.currentTimeMillis(),
                saleId = sale.id
            )
        } else {
            ledger.entries
        }
        persist(ledger.copy(
            sales = ledger.sales.map { if (it.id == sale.id) voided else it },
            entries = nextEntries
        ))
        if (sale.rev > 0L) {
            rememberPending { SyncLogic.enqueueVoid(it, sale.id, sale.rev, sync.shopId) }
        } else {
            // A sale the server never saw is simply dropped from the queue: the shop never made it.
            rememberPending { queued -> queued.filterNot { it.id == sale.id } }
        }
        message = null
        return SaleResult.Saved(voided)
    }

    // ------------------------------------------------------------------ reminders

    /** The messages this shop has sent, newest first. */
    val reminderLog: List<ReminderLog> get() = ledger.reminders

    /** The last time this customer was reminded at this stage, as the server recorded it. */
    fun lastReminderAt(customerId: String, stage: ReminderStage): String? =
        ledger.reminders
            .filter { it.customerId == customerId && it.kind == "reminder" && it.stage == stage.wire }
            .mapNotNull { it.sentAt.takeIf { text -> text.isNotBlank() } }
            .maxOrNull()

    /**
     * Records a reminder that has just gone out: written here at once so the line «انذكّر بهذه
     * المرحلة» is true on this phone, and queued so the dashboard and the other phones learn it
     * too. The id is the phone's, so a retry can never write the same reminder twice.
     */
    fun logReminder(customerId: String, stage: ReminderStage, message: String): ReminderLog {
        val log = ReminderLog(
            id = UUID.randomUUID().toString(),
            customerId = customerId,
            kind = "reminder",
            stage = stage.wire,
            channel = "whatsapp",
            sentAt = java.time.OffsetDateTime.now().toString(),
            amountUsd = Balances.balance(customerId, ledger.entries).usd,
            amountLbp = Balances.balance(customerId, ledger.entries).lbp
        )
        persist(ledger.copy(reminders = ledger.reminders + log))
        rememberPending { SyncLogic.enqueueUpsert(it, "reminder", log.id, 0L, SyncLogic.reminderPayload(log, message), sync.shopId) }
        return log
    }

    /** The owner's call: the customer says he paid, so the reminders stop until it is cleared. */
    fun setDisputed(customerId: String, disputed: Boolean): Boolean {
        val customer = customer(customerId) ?: return false
        if (sync.isEmployee) {
            message = "هذا الإجراء متاح لصاحب المحل فقط."
            return false
        }
        val stamp = if (disputed) java.time.OffsetDateTime.now().toString() else ""
        val updated = customer.copy(disputedAt = stamp)
        persist(ledger.copy(customers = ledger.customers.map { if (it.id == customerId) updated else it }))
        // Clearing it has to be said out loud, because a missing key leaves the server's flag alone.
        val payload = if (disputed) SyncLogic.customerPayload(updated) else SyncLogic.customerPayloadWithClearedDispute(updated)
        queueUpsert("customer", customerId, updated.rev, payload)
        message = if (disputed) "انعلّم الزبون معترض — ما بيوصله تذكير" else "انشال وسم معترض"
        return true
    }

    /** The customers whose reminders are stopped because they say the debt is settled. */
    val disputedCustomers: List<Customer> get() = customers.filter { it.disputedAt.isNotBlank() }

    /** The day he promised to pay by, or blank to take the promise back. */
    fun setPromise(customerId: String, date: String) {
        val customer = customer(customerId) ?: return
        val updated = customer.copy(promiseDate = date)
        persist(ledger.copy(customers = ledger.customers.map { if (it.id == customerId) updated else it }))
        queueUpsert("customer", customerId, updated.rev, SyncLogic.customerPayload(updated))
        message = savedOnThePhone()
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
        queueShop()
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
        queueShop()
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
        queueShop()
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
        queueShop()
        message = if (settings.rateLbpPerUsd > 0L) "حُفظ سعر الصرف" else "أُزيل سعر الصرف"
    }

    /** The number customers call, written once and dropped into every reminder. */
    fun setShopPhone(number: String) {
        settings = settings.copy(shopPhone = number.trim())
        store.saveSettings(settings)
        queueShop()
        message = "حُفظ رقم المحل"
    }

    /** The shop's own words for one stage; blank puts the app's default back. */
    fun saveStageTemplate(stage: ReminderStage, text: String) {
        val next = LinkedHashMap(settings.reminderTemplates)
        if (text.isBlank()) next.remove(stage.wire) else next[stage.wire] = text.trim()
        settings = settings.copy(reminderTemplates = next)
        store.saveSettings(settings)
        queueShop()
        message = if (text.isBlank()) "رجعت الكلمات الافتراضية" else "حُفظ النص"
    }

    /** The words in force for a stage: the shop's own, or the app's default which is the dashboard's. */
    fun templateFor(stage: ReminderStage): String =
        settings.reminderTemplates[stage.wire]?.takeIf { it.isNotBlank() } ?: stage.template

    /** The two balances as one approximate dollar figure, or null when he has not set a rate. */
    fun approximateUsd(usd: Long, lbp: Long): Long? =
        Money.approximateUsd(usd, lbp, settings.rateLbpPerUsd)

    /** The address the sign-in screen talks to: baked in, and changeable in Settings. */
    val serverUrl: String get() = settings.serverUrl

    fun setServerUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        if (clean.isEmpty()) return
        settings = settings.copy(serverUrl = clean)
        store.saveSettings(settings)
        sync = sync.copy(baseUrl = clean)
        syncStore.save(sync)
        message = "حُفظ عنوان السيرفر"
    }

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

    // ------------------------------------------------------------------ the server link

    /**
     * A change he made says nothing at all. The sync is his servant, not his job: no queue, no
     * waiting, no technical word. Only the server's answer speaks, and only to say it was saved.
     */
    private fun savedOnThePhone(): String? = null

    private fun rememberPending(update: (List<PendingMutation>) -> List<PendingMutation>) {
        // Kept even with no session: an edit made while signed out is pushed on the first sync after
        // the shop is linked again, instead of being undone by the next pull.
        sync = sync.copy(pending = update(sync.pending))
        syncStore.save(sync)
        syncSoon()
    }

    /**
     * The categories and the rate are the shop's settings, not the phone's: a change here is a
     * mutation like any other, so the dashboard and the other phones learn about it.
     */
    private fun queueShop() {
        if (!sync.signedIn) return
        val data = SyncLogic.shopPayload(
            categories = settings.categories,
            rate = settings.rateLbpPerUsd,
            phone = settings.shopPhone,
            templates = settings.reminderTemplates
        )
        queueUpsert("shop", "shop", sync.shopRev, data)
    }

    private fun queueUpsert(type: String, id: String, baseRev: Long, data: JSONObject) {
        rememberPending { SyncLogic.enqueueUpsert(it, type, id, baseRev, data, sync.shopId) }
    }

    private fun queueDelete(type: String, id: String, baseRev: Long) {
        rememberPending { SyncLogic.enqueueDelete(it, type, id, baseRev, sync.shopId) }
    }

    /**
     * Links the phone to the shop's server account. Everything already on the phone is queued as a
     * new record first, so the first sync saves local data before it pulls anything.
     */
    /**
     * Forgets every trace of the shop that was on this phone: its ledger, its cursor, the settings
     * that came from it, the queue and the conflicts. The address he chose to talk to stays, and so
     * does the theme, because neither belongs to a shop.
     */
    private fun forgetTheShop() {
        if (ledger.customers.isNotEmpty() || ledger.entries.isNotEmpty()) {
            store.saveLedger(Ledger())
            ledger = Ledger()
        }
        val fresh = Settings(
            theme = settings.theme,
            lastExportAt = settings.lastExportAt,
            dismissedUpdate = settings.dismissedUpdate,
            serverUrl = settings.serverUrl
        )
        if (fresh != settings) {
            store.saveSettings(fresh)
            settings = fresh
        }
        sync = SyncState(baseUrl = sync.baseUrl)
        syncStore.save(sync)
    }

    suspend fun signIn(baseUrl: String, email: String, password: String, deviceName: String): Boolean {
        if (syncing) return false
        // A password sent over a plain connection is a password given away on the way.
        if (!baseUrl.trim().startsWith("https://", ignoreCase = true)) {
            message = "لازم عنوان يبدأ بـ https:// — ما منبعت عنوان بلا تشفير"
            return false
        }
        syncing = true
        try {
            val response = transport.login(baseUrl, email, password, deviceName)
            val token = response.optString("token")
            if (token.isBlank()) {
                message = "ما قدرنا ندخل — جرّب مرة تانية"
                return false
            }
            val user = response.optJSONObject("user")
            val shop = response.optJSONObject("shop")
            val base = baseUrl.trim().trimEnd('/').ifBlank { SyncState.DEFAULT_BASE_URL }
            val shopId = shop?.optString("id").orEmpty()
            // The ledger on the phone belongs to the shop that was linked to it. Signing into a
            // different shop throws it away before anything is written, so nothing of one shop can
            // ever be pushed to, or shown under, another. A phone that was never linked keeps its
            // data: that is the shopkeeper's first entry, and it goes up to the shop he signs into.
            val previousShop = sync.shopId
            if (previousShop.isNotBlank() && shopId.isNotBlank() && previousShop != shopId) {
                forgetTheShop()
            }
            val pending = ArrayList<PendingMutation>()
            for (c in ledger.customers) pending += PendingMutation("customer", "upsert", c.id, c.rev, SyncLogic.customerPayload(c), shopId)
            for (e in ledger.entries) pending += PendingMutation("entry", "upsert", e.id, e.rev, SyncLogic.entryPayload(e), shopId)
            if (base != settings.serverUrl) {
                settings = settings.copy(serverUrl = base)
                store.saveSettings(settings)
            }
            sync = SyncState(
                baseUrl = base,
                token = token,
                userName = user?.optString("name") ?: "",
                userEmail = user?.optString("email") ?: email.trim(),
                role = user?.optString("role") ?: "employee",
                canDiscount = SyncLogic.userFacts(user).canDiscount,
                canCredit = SyncLogic.userFacts(user).canCredit,
                canManageProducts = SyncLogic.userFacts(user).canManageProducts,
                shopName = shop?.optString("name") ?: "",
                shopId = shopId,
                lastRev = 0L,
                pending = pending
            )
            syncStore.save(sync)
            showLogin = false
            message = "تم ربط المحل بالسيرفر"
        } catch (e: SyncHttpException) {
            message = when (e.code) {
                401 -> "الإيميل أو كلمة السر غير صحيحة"
                403 -> "هذا الحساب موقوف"
                429 -> "محاولات كثيرة — جرّب بعد شوي"
                else -> e.message ?: "ما قدرنا ندخل"
            }
            return false
        } catch (e: Exception) {
            message = "ما قدرنا نوصل للسيرفر — تأكد من النت"
            return false
        } finally {
            syncing = false
        }
        // Not on the caller's coroutine: the login screen leaves the composition the instant this
        // returns, and its scope would cancel the pull with it.
        syncNowInBackground(announce = false)
        return true
    }

    /** Forgets the server session; the ledger stays on the phone untouched. */
    suspend fun signOut() {
        stopPolling()
        retryJob?.cancel()
        retryJob = null
        pushSoonJob?.cancel()
        pushSoonJob = null
        val session = sync
        // The token is revoked on the server first, so a device that is gone stops counting there.
        if (session.signedIn) {
            runCatching { transport.logout(session.baseUrl, session.token) }
        }
        // Signing out takes the shop off the phone with it: the next person to sign in here must
        // not find a single row of it, and the first pull for them starts from zero.
        forgetTheShop()
        message = "تم تسجيل الخروج"
    }

    /** Puts the owner's version back on top of the server's copy, at the revision it holds now. */
    fun reapplyConflict(index: Int) {
        val conflict = sync.conflicts.getOrNull(index) ?: return
        val baseRev = conflict.server?.optLong("rev", 0L) ?: 0L
        val data = conflict.local ?: JSONObject()
        sync = sync.copy(
            pending = SyncLogic.enqueueUpsert(sync.pending, conflict.type, conflict.id, baseRev, data),
            conflicts = sync.conflicts.filterIndexed { i, _ -> i != index }
        )
        syncStore.save(sync)
        syncSoon()
        message = "رح تنعاد نسختك مع أول مزامنة"
    }

    /** Puts a ledger in place without a file, for the tests that start from a known phone. */
    internal fun seedLedgerForTest(ledger: Ledger) {
        this.ledger = ledger
    }

    /** Puts a queue in place without a network, for the screen tests. */
    /** Puts a reminder row in the log without a network, for the screen tests. */
    internal fun seedReminderForTest(customerId: String, stage: String, sentAt: String) {
        val log = ReminderLog(
            id = UUID.randomUUID().toString(),
            customerId = customerId,
            kind = "reminder",
            stage = stage,
            sentAt = sentAt,
            rev = 1L
        )
        ledger = ledger.copy(reminders = ledger.reminders + log)
    }

    internal fun seedQueue(queued: List<PendingMutation>) {
        sync = sync.copy(pending = queued)
        syncStore.save(sync)
    }

    /** Puts a session and its conflict list in place without a network, for the screen tests. */
    internal fun seedSession(
        baseUrl: String,
        userName: String,
        shopName: String,
        conflicts: List<SyncConflict>,
        role: String = "owner",
        canDiscount: Boolean? = null,
        canCredit: Boolean? = null,
        canManageProducts: Boolean? = null
    ) {
        // The owner is granted all three by the server; an employee only what is passed in here.
        val owner = role == "owner"
        sync = sync.copy(
            baseUrl = baseUrl,
            token = "tok-screen",
            userName = userName,
            shopName = shopName,
            role = role,
            conflicts = conflicts,
            canDiscount = canDiscount ?: owner,
            canCredit = canCredit ?: owner,
            canManageProducts = canManageProducts ?: owner
        )
        syncStore.save(sync)
    }

    /** Puts the account's permissions in place, as /me would, for the screen and sync tests. */
    internal fun seedPermissions(canDiscount: Boolean, canCredit: Boolean, canManageProducts: Boolean = false) {
        sync = sync.copy(
            canDiscount = canDiscount,
            canCredit = canCredit,
            canManageProducts = canManageProducts
        )
        syncStore.save(sync)
    }

    fun dismissConflict(index: Int) {
        if (index !in sync.conflicts.indices) return
        sync = sync.copy(conflicts = sync.conflicts.filterIndexed { i, _ -> i != index })
        syncStore.save(sync)
    }

    /**
     * Pushes the queued changes, then pulls everything new since the cursor and folds it into the
     * ledger. A conflict keeps the server's copy; nothing already on the phone is ever dropped.
     */
    suspend fun syncNow(announce: Boolean = true) = syncLock.withLock { runSync(announce) }

    /**
     * One sync at a time. A trigger that arrives while a sync is running waits for it and then runs
     * its own, so a change made in the middle of a sync is still pushed by the next one instead of
     * being dropped by the guard.
     */
    private val syncLock = Mutex()

    private suspend fun runSync(announce: Boolean) {
        val session = sync
        if (!session.signedIn) {
            if (announce) message = "ما أنت مربوط بالسيرفر — سجّل دخولك من القائمة"
            return
        }
        syncing = true
        syncProblem = null
        inFlight = emptySet()
        var conflicts = 0
        var rejected = 0
        var pushed = 0
        var shopNotice = false
        var failure: String? = null
        try {
            // What he may do is the server's to say, and a grant made on the dashboard must reach
            // this phone without him signing in again. A failed call leaves what we already hold.
            val me = runCatching { transport.me(sync.baseUrl, sync.token) }.getOrNull()
            if (me != null && sync.token == session.token) applyMe(me)
            // A change made under another shop is never sent to this one.
            val mine = SyncLogic.forShop(sync.pending, sync.shopId)
            if (mine.size != sync.pending.size) {
                sync = sync.copy(pending = mine)
                syncStore.save(sync)
            }
            // Anything the app cannot prove the server has goes back in the queue before sending.
            val reconciled = SyncLogic.reconcile(ledger, sync.pending, sync.shopId, sync.conflicts)
            if (reconciled != sync.pending) {
                sync = sync.copy(pending = reconciled)
                syncStore.save(sync)
            }
            // Each change goes up against the revision its record holds now.
            val current = SyncLogic.withCurrentRevs(ledger, sync.pending)
            if (current != sync.pending) {
                sync = sync.copy(pending = current)
                syncStore.save(sync)
            }
            while (sync.pending.isNotEmpty()) {
                // A change that already failed waits its backoff; a fresh one goes at once. Customers
                // go before the movements that belong to them.
                val due = SyncLogic.orderedForPush(SyncLogic.readyToSend(sync.pending, System.currentTimeMillis()))
                if (due.isEmpty()) break
                val batch = due.take(200)
                inFlight = batch.map { it.id }.toSet()
                val response = transport.push(sync.baseUrl, sync.token, SyncLogic.mutationsArray(batch))
                val results = response.optJSONArray("results") ?: JSONArray()
                val lost = SyncLogic.conflictsFrom(batch, results, System.currentTimeMillis())
                conflicts += lost.size
                rejected += SyncLogic.refused(results).size
                pushed += results.length()
                val adopted = SyncLogic.adoptPushResults(ledger, batch, results)
                if (adopted != ledger && store.saveLedger(adopted)) ledger = adopted
                // Only the mutations the server answered leave the queue: a refused one is dropped
                // on its own and the rest of the batch still lands. An unanswered one stays.
                // Only what the server took leaves the queue. A refused change stays, with the
                // server's reason on it, and is tried again after its wait: a debt is never dropped
                // because the server said no to it once.
                // Signing out (or into another shop) while a request was in the air must not be
                // undone by the answer that comes back afterwards.
                if (sync.token != session.token) return
                val answered = SyncLogic.appliedIds(results) + SyncLogic.conflictIds(results)
                val reasons = SyncLogic.refusedWithReasons(results)
                inFlight = emptySet()
                val remaining = SyncLogic.markRefused(
                    sync.pending.filterNot { it.id in answered },
                    reasons,
                    System.currentTimeMillis()
                )
                if (remaining == sync.pending) break
                sync = sync.copy(
                    pending = remaining,
                    conflicts = sync.conflicts + lost.filterNot { new -> sync.conflicts.any { it.type == new.type && it.id == new.id } }
                )
                syncStore.save(sync)
            }

            var since = sync.lastRev
            var latest = since
            while (true) {
                val pull = transport.pull(sync.baseUrl, sync.token, since)
                latest = pull.optLong("rev", latest)
                val merged = SyncLogic.applyPull(ledger, pull, System.currentTimeMillis())
                if (merged != ledger) {
                    if (store.saveLedger(merged)) {
                        ledger = merged
                    } else {
                        failure = "ما انحفظت التغييرات على الهاتف"
                        break
                    }
                }
                applyShop(pull.optJSONObject("shop"))?.let { shopNotice = true }
                val hasMore = pull.optBoolean("has_more", false)
                val next = pull.optLong("next_since", 0L)
                if (hasMore && next > since) since = next else break
            }

            if (sync.token != session.token) return
            if (failure == null) {
                failuresInARow = 0
                sync = sync.copy(lastRev = latest, lastSyncAt = System.currentTimeMillis())
                syncStore.save(sync)
                // «تم الحفظ بنجاح» is said only here, once the server has taken the change.
                if (announce || conflicts > 0 || rejected > 0 || shopNotice || pushed > 0) {
                    message = when {
                        shopNotice -> "تغيّرت إعدادات المحل من جهاز تاني"
                        conflicts > 0 -> "في تعديل تعارض مع جهاز تاني — نسختك محفوظة بـ«تعارض»"
                        rejected > 0 -> "في حركة ما قبلها السيرفر"
                        pushed > 0 && sync.pending.isEmpty() -> "تم الحفظ بنجاح"
                        else -> "تمت المزامنة"
                    }
                }
            }
        } catch (e: SyncHttpException) {
            failure = when (e.code) {
                401 -> "انتهت الجلسة — سجّل دخولك من جديد"
                403 -> "هذا الحساب موقوف — راجع صاحب المحل"
                else -> e.message ?: "خطأ من السيرفر"
            }
            // A whole-request 403 is a disabled account, not a refused mutation: the queue stays,
            // and a refused mutation is answered per mutation above.
            if (e.code == 401) {
                sync = sync.copy(token = "")
                syncStore.save(sync)
            }
        } catch (e: Exception) {
            failure = "ما في اتصال بالسيرفر — التعديلات محفوظة على الهاتف"
        } finally {
            syncing = false
            if (failure != null) {
                // The changes that were on their way keep their place, one attempt further on and
                // with a later moment to try again. Nothing is dropped and nothing is lost.
                if (inFlight.isNotEmpty()) {
                    sync = sync.copy(pending = SyncLogic.afterFailure(sync.pending, inFlight, System.currentTimeMillis(), failure))
                    syncStore.save(sync)
                }
                inFlight = emptySet()
                failuresInARow += 1
                // Still quiet on a blip; after three tries in a row he is told, plainly.
                if (failuresInARow >= STUCK_ATTEMPTS) {
                    syncProblem = "ما وصلت حركة للسيرفر — جرّب مرة تانية بعد شوي"
                }
                // A transient failure retries on its own and says nothing; only the account-level
                // answers are worth his attention.
                if (failure.startsWith("انتهت الجلسة") || failure.startsWith("هذا الحساب موقوف")) {
                    message = failure
                }
            } else {
                // The red line is the last resort: only a change that has genuinely failed several
                // times shows, in plain words. A retry, an attempt count or a queue length is not
                // his business.
                val stuck = sync.pending.firstOrNull { it.attempts >= STUCK_ATTEMPTS }
                if (stuck != null || failuresInARow >= STUCK_ATTEMPTS) {
                    syncProblem = "ما وصلت حركة للسيرفر — جرّب مرة تانية بعد شوي"
                }
            }
            scheduleRetry()
        }
    }

    /**
     * One timer for the whole queue, not one per change: it wakes a sync when the queue's next try is
     * due. A change written in the meantime goes at once, because a fresh change is due immediately.
     */
    private fun scheduleRetry() {
        retryJob?.cancel()
        retryJob = null
        if (!sync.signedIn || sync.token.isBlank()) return
        val waiting = SyncLogic.forShop(sync.pending, sync.shopId)
        if (waiting.isEmpty()) return
        val wait = (SyncLogic.nextTryAt(waiting) - System.currentTimeMillis()).coerceIn(500L, MAX_WAIT_MS)
        retryJob = work.launch {
            delay(wait)
            syncNow(announce = false)
        }
    }

    /**
     * Shop settings come from the server: the categories he edits there and the rate he set. A page
     * is applied only when it is newer than the one the phone already holds, so an old answer that
     * arrives late never wins; a null rate keeps the phone's own, and an empty list is a real list.
     * Returns true when something actually changed.
     */
    /** Takes the account's permissions from /me, keeping the ones the server did not mention. */
    private fun applyMe(response: JSONObject) {
        val user = response.optJSONObject("user") ?: return
        val facts = SyncLogic.userFacts(user)
        val next = sync.copy(
            canDiscount = facts.canDiscount ?: sync.canDiscount,
            canCredit = facts.canCredit ?: sync.canCredit,
            canManageProducts = facts.canManageProducts ?: sync.canManageProducts
        )
        if (next != sync) {
            sync = next
            syncStore.save(sync)
        }
    }

    private fun applyShop(shop: JSONObject?): Boolean? {
        if (shop == null) return null
        val facts = SyncLogic.shopFacts(shop)
        if (facts.rev <= sync.shopRev) return null
        val nextCategories = facts.categories ?: settings.categories
        val nextRate = facts.rate ?: settings.rateLbpPerUsd
        val nextPhone = facts.phone.ifBlank { settings.shopPhone }
        val nextTemplates = if (facts.reminderTemplates.isEmpty()) settings.reminderTemplates else facts.reminderTemplates
        val changed = nextCategories != settings.categories ||
            nextRate != settings.rateLbpPerUsd ||
            nextPhone != settings.shopPhone ||
            nextTemplates != settings.reminderTemplates
        if (changed) {
            settings = settings.copy(
                categories = nextCategories,
                rateLbpPerUsd = nextRate,
                shopPhone = nextPhone,
                reminderTemplates = nextTemplates
            )
            store.saveSettings(settings)
        }
        sync = sync.copy(
            shopRev = facts.rev,
            shopName = facts.name.ifBlank { sync.shopName },
            variantsEnabled = facts.variantsEnabled,
            canDiscount = facts.canDiscount ?: sync.canDiscount,
            canCredit = facts.canCredit ?: sync.canCredit
        )
        syncStore.save(sync)
        return if (changed) true else null
    }
}


/** How long a burst of changes is left to settle before the queue is pushed. */
private const val PUSH_DELAY_MS = 400L

/** How often a phone with the app open asks the server for what is new. */
private const val POLL_INTERVAL_MS = 30_000L

/** How many failed tries before a change is worth telling him about. */
private const val STUCK_ATTEMPTS = 3

/** The longest the retry timer waits; the queue's own backoff never asks for more. */
private const val MAX_WAIT_MS = 60_000L

/** One line of the category report: a category, how many debts, and what they come to. */
data class CategoryReport(
    val name: String,
    val count: Int,
    val usd: Long,
    val lbp: Long
)


/** One line as the till holds it, before it becomes part of a receipt. */
data class SaleLine(
    val productId: String,
    val variantId: String? = null,
    val name: String,
    val unit: ProductUnit = ProductUnit.PIECE,
    val unitPrice: Long,
    val quantity: Long = 1L
) {
    val lineTotal: Long get() = unitPrice * quantity
}

/** What came of ringing up or voiding: the receipt, or the one reason it did not happen. */
sealed class SaleResult {
    data class Saved(val sale: Sale) : SaleResult()
    data class Refused(val reason: String) : SaleResult()
}
