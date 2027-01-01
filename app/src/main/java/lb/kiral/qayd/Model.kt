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
    val rev: Long = 0L,
    /**
     * When the customer said the debt is settled, as the server's ISO timestamp, or blank. While it
     * is set he is out of the reminder list and gets nothing until it is cleared: chasing a man who
     * says he paid while the shop checks is how a regular customer is lost.
     */
    val disputedAt: String = ""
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
    val rev: Long = 0L,
    /**
     * The sale this row came from, when it did: the debt a credit sale writes, and the reversal a
     * void writes. Blank on a movement he wrote himself.
     */
    val saleId: String = "",
    /**
     * How many lines the sale behind this row had, as the server counts them. Zero on a movement he
     * wrote himself. Only the wording of the row reads it; the amount and the kind never change.
     */
    val saleItemsCount: Int = 0
)

/** What a product is sold by: a piece on the shelf, or a service he performs. */
enum class ProductUnit {
    PIECE,
    SERVICE;

    /** The word the server uses. */
    val wire: String get() = name.lowercase()

    val titleAr: String get() = if (this == PIECE) "قطعة" else "خدمة"

    companion object {
        fun of(wire: String): ProductUnit = if (wire.equals("service", true)) SERVICE else PIECE
    }
}

/**
 * Something the shop sells. Prices and costs are integers in hundredths of their own currency, the
 * same unit as an entry amount, so 489,500 LBP is stored as 48950000. A product is never destroyed:
 * deleting it archives it, and archived false brings it back.
 */
data class Product(
    val id: String,
    val name: String,
    val sku: String = "",
    val barcode: String = "",
    val unit: ProductUnit = ProductUnit.PIECE,
    val category: String = "",
    val priceUsd: Long = 0L,
    val priceLbp: Long = 0L,
    val costUsd: Long = 0L,
    val costLbp: Long = 0L,
    val trackStock: Boolean = false,
    val archived: Boolean = false,
    val createdAt: Long = 0L,
    val rev: Long = 0L
)

/**
 * A way to sell one product: a size, a colour, a repair job. Every product gets one default variant
 * (name blank, no options) so there is always a row to price against; the word «الافتراضي» is the
 * app's, not the server's. [options] is always a JSON object, "{}" when empty.
 */
data class Variant(
    val id: String,
    val productId: String,
    val name: String = "",
    val options: String = "{}",
    val sku: String = "",
    val barcode: String = "",
    val priceUsd: Long? = null,
    val priceLbp: Long? = null,
    val costUsd: Long? = null,
    val costLbp: Long? = null,
    val isDefault: Boolean = false,
    val createdAt: Long = 0L,
    val rev: Long = 0L
)

/** How a sale was settled: cash over the counter, or on the customer's account. */
enum class SaleKind {
    CASH,
    CREDIT;

    val wire: String get() = name.lowercase()

    val titleAr: String get() = if (this == CASH) "نقداً" else "دين"

    companion object {
        fun of(wire: String): SaleKind = if (wire.equals("credit", true)) CREDIT else CASH
    }
}

/** A completed sale stands; a voided one keeps its place on the receipt but no longer counts. */
enum class SaleStatus {
    COMPLETED,
    VOIDED;

    val wire: String get() = name.lowercase()

    companion object {
        fun of(wire: String): SaleStatus = if (wire.equals("voided", true)) VOIDED else COMPLETED
    }
}

/** How the money came in. A credit sale takes no payment at all. */
enum class PaymentMethod {
    CASH,
    CARD,
    TRANSFER;

    val wire: String get() = name.lowercase()

    val titleAr: String get() = when (this) {
        CASH -> "نقداً"
        CARD -> "بطاقة"
        TRANSFER -> "حوالة"
    }

    companion object {
        fun of(wire: String): PaymentMethod = when (wire.lowercase()) {
            "card" -> CARD
            "transfer" -> TRANSFER
            else -> CASH
        }
    }
}

/**
 * One line of a sale, kept as it was rung up: the name, the unit and the price are copied here and
 * never read back from the product, so editing or archiving a product leaves an old receipt alone.
 */
data class SaleItem(
    val id: String,
    val saleId: String,
    val productId: String,
    val variantId: String? = null,
    val name: String,
    val unit: ProductUnit = ProductUnit.PIECE,
    val unitPrice: Long,
    val quantity: Long = 1L,
    val lineTotal: Long = unitPrice * quantity,
    val rev: Long = 0L
)

/** One payment against a sale, in the sale's own currency. */
data class SalePayment(
    val id: String,
    val saleId: String,
    val method: PaymentMethod = PaymentMethod.CASH,
    val amount: Long,
    val currency: Currency,
    val rev: Long = 0L
)

/**
 * A receipt. Money is in hundredths of [currency], the same unit as an entry's amount, and the
 * arithmetic is the server's: subtotal is the sum of the lines, total is subtotal minus discount.
 * Only a credit sale touches the ledger, through one debt entry whose id is derived from [id].
 */
data class Sale(
    val id: String,
    val customerId: String = "",
    val userId: String = "",
    val kind: SaleKind = SaleKind.CASH,
    val currency: Currency = Currency.USD,
    val subtotal: Long = 0L,
    val discount: Long = 0L,
    val total: Long = 0L,
    val status: SaleStatus = SaleStatus.COMPLETED,
    val date: String = "",
    val voidedAt: String = "",
    val items: List<SaleItem> = emptyList(),
    val payments: List<SalePayment> = emptyList(),
    val createdAt: Long = 0L,
    val rev: Long = 0L
) {
    /** What the lines add up to, whatever was stored. */
    val linesTotal: Long get() = items.sumOf { it.unitPrice * it.quantity }

    val isVoided: Boolean get() = status == SaleStatus.VOIDED

    /** How many pieces the receipt carries, for the statement's «بضاعة — N أصناف». */
    val pieceCount: Int get() = items.size

    /** What was handed over, whatever the method. */
    val paidTotal: Long get() = payments.sumOf { it.amount }
}

/** A message the shop sent a customer: a reminder, or one of the two receipts. */
data class ReminderLog(
    val id: String,
    val customerId: String,
    val kind: String = "reminder",
    /** The stage of a reminder; blank on a sale or a payment message. */
    val stage: String = "",
    val channel: String = "whatsapp",
    /** The server's ISO timestamp of when it went out. */
    val sentAt: String = "",
    val amountUsd: Long = 0L,
    val amountLbp: Long = 0L,
    val rev: Long = 0L
) {
    /** The day it went out, for the line that says he was already reminded at this stage. */
    val day: String get() = sentAt.take(10)
}

data class Ledger(
    val customers: List<Customer> = emptyList(),
    val entries: List<Entry> = emptyList(),
    val products: List<Product> = emptyList(),
    val variants: List<Variant> = emptyList(),
    val sales: List<Sale> = emptyList(),
    val reminders: List<ReminderLog> = emptyList()
) {
    /** Newest customer first, which is the order the file is read in. */
    fun ordered(): Ledger = copy(
        customers = customers.sortedWith(compareByDescending<Customer> { it.createdAt }.thenBy { it.name }),
        entries = entries.sortedWith(compareByDescending<Entry> { it.createdAt }),
        products = products.sortedWith(compareBy<Product> { it.name }),
        variants = variants.sortedWith(compareBy<Variant> { it.createdAt }),
        // Newest receipt first, which is the order the sales list reads in.
        sales = sales.sortedWith(compareByDescending<Sale> { it.createdAt }.thenByDescending { it.date })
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
    /** The number a customer is asked to call, written once in Settings and dropped into reminders. */
    val shopPhone: String = "",
    /**
     * The shop's own words for each reminder stage, keyed alert/first/firm/final. A stage missing
     * here uses the app's default, which is also the dashboard's.
     */
    val reminderTemplates: Map<String, String> = emptyMap(),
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
