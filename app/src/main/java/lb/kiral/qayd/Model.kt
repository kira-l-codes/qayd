package lb.kiral.qayd

/** The categories the shop starts with; he edits the list in the app and the file keeps his list. */
val QAYD_DEFAULT_CATEGORIES = listOf("أجهزة", "قطع", "سلفة", "تصليح")

/** The two currencies the shop actually keeps: dollars and lira. They are never converted. */
enum class Currency {
    USD,
    LBP;

    /** The short tag shown next to an amount. */
    val tag: String get() = if (this == USD) "$" else "ل.ل"

    val titleAr: String get() = if (this == USD) "دولار" else "ليرة"
}

/** A debt adds to what the customer owes; a payment takes away from it. */
enum class EntryKind { DEBT, PAYMENT }

data class Customer(
    val id: String,
    val name: String,
    val phone: String = "",
    val notes: String = "",
    val createdAt: Long = 0L,
    /** The day he promised to pay by, as yyyy-MM-dd, or blank when he has not promised one. */
    val promiseDate: String = "",
    /**
     * His number in the shop's book, given once when he is created and never given to anyone else.
     * Zero only until the app has written one, which happens the first time he is seen.
     */
    val accountNo: Int = 0,
    /**
     * The server's revision of this customer when it was last synced. Zero until the record has
     * been to the server; it is what the next push sends as base_rev.
     */
    val rev: Long = 0L
)

/**
 * One line in a customer's ledger. [amount] is in hundredths of the currency's unit, for both
 * currencies, so the arithmetic never depends on how many decimals a currency happens to use.
 */
data class Entry(
    val id: String,
    val customerId: String,
    val kind: EntryKind,
    val amount: Long,
    val currency: Currency,
    val date: String,
    val note: String = "",
    val createdAt: Long = 0L,
    /** One category for this debt, such as أجهزة or سلفة. Blank when he left it out. */
    val category: String = "",
    /** The server's revision of this entry when it was last synced; zero until it has been synced. */
    val rev: Long = 0L
)

data class Ledger(
    val customers: List<Customer> = emptyList(),
    val entries: List<Entry> = emptyList()
) {
    /** Newest customer first, which is the order the file is read in. */
    fun ordered(): Ledger = copy(
        customers = customers.sortedWith(compareByDescending<Customer> { it.createdAt }.thenBy { it.name }),
        entries = entries.sortedWith(compareByDescending<Entry> { it.createdAt })
    )
}

/** What the phone remembers between launches. All of it is local. */
data class Settings(
    val theme: String = "dark",
    val lastExportAt: Long = 0L,
    val dismissedUpdate: String = "",
    /** The categories he can give a debt, in the order they are shown; he edits them in Settings. */
    val categories: List<String> = QAYD_DEFAULT_CATEGORIES,
    /** The category of the last debt he wrote, offered first next time. */
    val lastCategory: String = "",
    /** How many lira to the dollar, as the shop owner sets it. Zero means he has not set one yet. */
    val rateLbpPerUsd: Long = 0L,
    /**
     * The server the shop lives on. Baked in so nobody has to type a URL to get in, and editable
     * in Settings for a shop that runs its own.
     */
    val serverUrl: String = "https://qayd.ispnet.online"
) {
    companion object {
        val DEFAULT_CATEGORIES: List<String> get() = QAYD_DEFAULT_CATEGORIES
    }
}
