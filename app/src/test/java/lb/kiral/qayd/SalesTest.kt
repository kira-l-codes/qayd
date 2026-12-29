package lb.kiral.qayd

import androidx.test.ext.junit.runners.AndroidJUnit4
import lb.kiral.qayd.data.PendingMutation
import lb.kiral.qayd.data.SaleIds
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
 * The till at the level where it can be wrong: what a sale writes into the ledger, what a credit
 * sale owes and what a void takes back, who may do either, and what a retry of the same sale does.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class SalesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun shop(role: String = "owner"): QaydState {
        val state = QaydState(Store(File(folder.newFolder(), "qayd")))
        state.load()
        state.seedSession(
            baseUrl = "https://qayd.test",
            userName = if (role == "owner") "علي" else "سامر",
            shopName = "محل الهواتف",
            conflicts = emptyList(),
            role = role
        )
        state.addCustomer("أحمد", "96170000001", "")
        return state
    }

    private fun line(name: String = "كيس رز", price: Long = 55000L, quantity: Long = 2L) =
        SaleLine(productId = "p1", name = name, unitPrice = price, quantity = quantity)

    private fun product(price: Long = 55000L) = Product(
        id = "p1",
        name = "كيس رز",
        priceUsd = price,
        priceLbp = price * 89000L,
        createdAt = 100L
    )

    // ---- what a sale writes

    @Test
    fun aCashSaleWritesNoEntryAndTheBalanceDoesNotMove() {
        val state = shop()
        state.saveProduct(product())
        val customer = state.customers.first()

        val result = state.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.USD,
            customerId = "",
            discount = 0L,
            lines = listOf(line())
        )
        assertTrue(result is SaleResult.Saved)
        assertEquals(0, state.entries.size)
        assertEquals(0L, Balances.balance(customer.id, state.entries).usd)
        assertEquals(1, state.sales.size)
        assertEquals(110000L, state.sales.first().total)
        assertEquals(110000L, state.sales.first().paidTotal)
    }

    @Test
    fun aCreditSaleWritesExactlyOneDebtForTheTotalAndTheBalanceMovesByIt() {
        val state = shop()
        val customer = state.customers.first()

        val result = state.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = customer.id,
            discount = 0L,
            lines = listOf(line())
        )
        assertTrue(result is SaleResult.Saved)
        val sale = (result as SaleResult.Saved).sale
        assertEquals(1, state.entries.size)
        val debt = state.entries.single()
        assertEquals(EntryKind.DEBT, debt.kind)
        assertEquals(sale.total, debt.amount)
        assertEquals(customer.id, debt.customerId)
        assertEquals(sale.id, debt.saleId)
        // The id both sides compute, so the server's copy merges into this row instead of doubling it.
        assertEquals(SaleIds.debtEntry(sale.id), debt.id)
        assertEquals(sale.total, Balances.balance(customer.id, state.entries).usd)
        assertTrue(sale.payments.isEmpty())
    }

    @Test
    fun theDiscountComesOffTheTotalAndTheSaleCarriesIt() {
        val state = shop()
        val customer = state.customers.first()
        val result = state.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = customer.id,
            discount = 10000L,
            lines = listOf(line())
        )
        val sale = (result as SaleResult.Saved).sale
        assertEquals(110000L, sale.subtotal)
        assertEquals(10000L, sale.discount)
        assertEquals(100000L, sale.total)
        assertEquals(100000L, Balances.balance(customer.id, state.entries).usd)
    }

    // ---- a retry is safe

    @Test
    fun theSameSaleArrivingTwiceLeavesOneSaleAndOneDebt() {
        val state = shop()
        val customer = state.customers.first()
        val sale = (state.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = customer.id,
            discount = 0L,
            lines = listOf(line())
        ) as SaleResult.Saved).sale

        // The server's own copy of the same sale and of the debt it derived, pulled twice.
        val pull = JSONObject().apply {
            put("rev", 12)
            put("customers", JSONArray())
            put("products", JSONArray())
            put("variants", JSONArray())
            put("entries", JSONArray(listOf(JSONObject().apply {
                put("id", SaleIds.debtEntry(sale.id))
                put("customer_id", customer.id)
                put("sale_id", sale.id)
                put("kind", "debt")
                put("amount", sale.total)
                put("currency", "USD")
                put("date", sale.date)
                put("note", "")
                put("rev", 11)
                put("deleted", false)
            })))
            put("sales", JSONArray(listOf(JSONObject().apply {
                put("id", sale.id)
                put("customer_id", customer.id)
                put("kind", "credit")
                put("currency", "USD")
                put("subtotal", sale.subtotal)
                put("discount", 0)
                put("total", sale.total)
                put("status", "completed")
                put("date", sale.date)
                put("items", JSONArray(listOf(JSONObject().apply {
                    put("id", "i1"); put("sale_id", sale.id); put("product_id", "p1")
                    put("variant_id", JSONObject.NULL); put("name", "كيس رز"); put("unit", "piece")
                    put("unit_price", 55000); put("quantity", 2); put("line_total", 110000); put("rev", 11)
                })))
                put("payments", JSONArray())
                put("rev", 12)
                put("deleted", false)
            })))
        }
        var ledger = SyncLogic.applyPull(state.ledger, pull, now = 1000L)
        ledger = SyncLogic.applyPull(ledger, pull, now = 2000L)

        assertEquals(1, ledger.sales.size)
        assertEquals(1, ledger.entries.size)
        assertEquals(sale.total, Balances.balance(customer.id, ledger.entries).usd)
    }

    // ---- void

    @Test
    fun aVoidReversesOnceAndASecondVoidDoesNothing() {
        val state = shop()
        val customer = state.customers.first()
        val sale = (state.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = customer.id,
            discount = 0L,
            lines = listOf(line())
        ) as SaleResult.Saved).sale
        assertEquals(110000L, Balances.balance(customer.id, state.entries).usd)

        val first = state.voidSale(sale.id)
        assertTrue(first is SaleResult.Saved)
        assertEquals(2, state.entries.size)
        val reversal = state.entries.first { it.id == SaleIds.voidEntry(sale.id) }
        assertEquals(EntryKind.PAYMENT, reversal.kind)
        assertEquals(sale.total, reversal.amount)
        assertEquals(0L, Balances.balance(customer.id, state.entries).usd)
        assertEquals(SaleStatus.VOIDED, state.sale(sale.id)!!.status)

        val second = state.voidSale(sale.id)
        assertTrue(second is SaleResult.Saved)
        assertEquals(2, state.entries.size)
        assertEquals(0L, Balances.balance(customer.id, state.entries).usd)
    }

    @Test
    fun aCashSaleVoidedLeavesTheLedgerAlone() {
        val state = shop()
        val sale = (state.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.USD,
            customerId = "",
            discount = 0L,
            lines = listOf(line())
        ) as SaleResult.Saved).sale
        state.voidSale(sale.id)
        assertEquals(0, state.entries.size)
        assertEquals(SaleStatus.VOIDED, state.sale(sale.id)!!.status)
    }

    // ---- what a receipt keeps

    @Test
    fun aPriceChangeAfterTheSaleLeavesTheOldReceiptAlone() {
        val state = shop()
        state.saveProduct(product())
        val sale = (state.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.USD,
            customerId = "",
            discount = 0L,
            lines = listOf(line())
        ) as SaleResult.Saved).sale

        state.saveProduct(state.product("p1")!!.copy(priceUsd = 99000L))

        val kept = state.sale(sale.id)!!
        assertEquals(55000L, kept.items.single().unitPrice)
        assertEquals(110000L, kept.total)
    }

    // ---- who may do it

    @Test
    fun anEmployeeWithoutCreditCannotRingUpCredit() {
        val state = shop(role = "employee")
        val customer = state.customers.first()
        assertFalse(state.canCredit)
        assertFalse(state.canDiscount)

        val result = state.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = customer.id,
            discount = 0L,
            lines = listOf(line())
        )
        assertTrue(result is SaleResult.Refused)
        assertEquals("البيع بالدين متاح لصاحب المحل فقط.", (result as SaleResult.Refused).reason)
        assertEquals(0, state.sales.size)
        assertEquals(0, state.entries.size)

        // Cash is theirs to ring up, and a discount is not.
        val cash = state.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.USD,
            customerId = "",
            discount = 0L,
            lines = listOf(line())
        )
        assertTrue(cash is SaleResult.Saved)
        val discounted = state.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.USD,
            customerId = "",
            discount = 5000L,
            lines = listOf(line())
        )
        assertEquals("الخصم متاح لصاحب المحل فقط.", (discounted as SaleResult.Refused).reason)
    }

    @Test
    fun anEmployeeCannotVoidASale() {
        val owner = shop()
        val sale = (owner.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.USD,
            customerId = "",
            discount = 0L,
            lines = listOf(line())
        ) as SaleResult.Saved).sale

        val employee = shop(role = "employee")
        employee.seedLedgerForTest(owner.ledger)
        val result = employee.voidSale(sale.id)
        assertTrue(result is SaleResult.Refused)
        assertEquals(SaleStatus.COMPLETED, employee.sale(sale.id)!!.status)
    }

    // ---- the queue

    @Test
    fun aCreditSaleQueuesTheSaleAndNeverTheDebt() {
        val state = shop()
        val customer = state.customers.first()
        state.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = customer.id,
            discount = 0L,
            lines = listOf(line())
        )
        val queued = state.sync.pending.filter { it.type == "sale" }
        assertEquals(1, queued.size)
        assertEquals("upsert", queued.single().op)
        assertEquals("credit", queued.single().data!!.getString("kind"))
        // The debt is the server's to write; sending ours would be a second movement.
        assertEquals(0, state.sync.pending.count { it.type == "entry" && it.data?.optString("sale_id").isNullOrBlank() && it.id.startsWith("6") })
        assertTrue(state.sync.pending.none { it.type == "entry" })
    }

    @Test
    fun aSaleTheServerRefusesStaysInTheQueueWithItsReason() {
        val sale = PendingMutation(
            type = "sale",
            op = "upsert",
            id = "s1",
            baseRev = 0L,
            data = JSONObject().put("kind", "credit")
        )
        val after = SyncLogic.markRefused(
            pending = listOf(sale),
            reasons = mapOf("s1" to "البيع بالدين متاح لصاحب المحل فقط."),
            now = 1000L,
            spread = 0.5
        )
        assertEquals(1, after.size)
        assertEquals("البيع بالدين متاح لصاحب المحل فقط.", after.single().problem)
        assertTrue(after.single().nextTryAt > 1000L)
    }

    @Test
    fun aMissingCustomerIsRefusedAndNothingIsWritten() {
        val state = shop()
        val result = state.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = "",
            discount = 0L,
            lines = listOf(line())
        )
        assertEquals("الزبون غير موجود", (result as SaleResult.Refused).reason)
        assertEquals(0, state.sales.size)
        assertEquals(0, state.entries.size)
        assertTrue(state.sync.pending.none { it.type == "sale" })
    }

    @Test
    fun thePayloadCarriesTheLinesAndThePaymentTheContractExpects() {
        val state = shop()
        val customer = state.customers.first()
        val sale = (state.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.LBP,
            customerId = customer.id,
            discount = 0L,
            lines = listOf(line(price = 48950000L, quantity = 1L)),
            method = PaymentMethod.CASH
        ) as SaleResult.Saved).sale
        val data = SyncLogic.salePayload(sale)
        assertEquals("cash", data.getString("kind"))
        assertEquals("LBP", data.getString("currency"))
        assertEquals(customer.id, data.getString("customer_id"))
        assertEquals(0L, data.getLong("discount"))
        val item = data.getJSONArray("items").getJSONObject(0)
        assertEquals("p1", item.getString("product_id"))
        assertTrue(item.isNull("variant_id"))
        assertEquals(48950000L, item.getLong("unit_price"))
        assertEquals(1L, item.getLong("quantity"))
        val payment = data.getJSONArray("payments").getJSONObject(0)
        assertEquals("cash", payment.getString("method"))
        assertEquals(48950000L, payment.getLong("amount"))
    }

    @Test
    fun aVoidOnASaleTheServerHasNeverSeenOnlyDropsTheQueuedUpsert() {
        val state = shop()
        val sale = (state.ringUpSale(
            kind = SaleKind.CASH,
            currency = Currency.USD,
            customerId = "",
            discount = 0L,
            lines = listOf(line())
        ) as SaleResult.Saved).sale
        assertTrue(state.sync.pending.any { it.id == sale.id && it.op == "upsert" })

        state.voidSale(sale.id)
        assertTrue(state.sync.pending.none { it.id == sale.id })
        assertEquals(SaleStatus.VOIDED, state.sale(sale.id)!!.status)
    }
    // ---- what the server grants

    @Test
    fun anEmployeeWithTheGrantSeesTheControlAndOneWithoutItDoesNot() {
        val granted = shop(role = "employee")
        granted.seedPermissions(canDiscount = true, canCredit = false)
        assertTrue(granted.canDiscount)
        assertFalse(granted.canCredit)

        val plain = shop(role = "employee")
        plain.seedPermissions(canDiscount = false, canCredit = false)
        assertFalse(plain.canDiscount)
        assertFalse(plain.canCredit)

        // The grant is what decides, not the word on the account.
        val ownerWithout = shop(role = "owner")
        ownerWithout.seedPermissions(canDiscount = false, canCredit = false)
        assertFalse(ownerWithout.canDiscount)
        assertFalse(ownerWithout.canCredit)
        val refused = ownerWithout.ringUpSale(
            kind = SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = ownerWithout.customers.first().id,
            discount = 0L,
            lines = listOf(line())
        )
        assertTrue(refused is SaleResult.Refused)
    }

    // ---- the statement's wording

    @Test
    fun aSaleRowOnTheStatementReadsItsLineCountAndAnOrdinaryRowIsUnchanged() {
        assertEquals("بضاعة — صنف واحد", Statement.saleLine(1))
        assertEquals("بضاعة — صنفين", Statement.saleLine(2))
        assertEquals("بضاعة — 3 أصناف", Statement.saleLine(3))
        assertEquals("بضاعة — 10 أصناف", Statement.saleLine(10))
        assertEquals("بضاعة — 11 صنفًا", Statement.saleLine(11))

        val fromSale = Entry(
            id = "e1", customerId = "c1", kind = EntryKind.DEBT, amount = 110000L,
            currency = Currency.USD, date = "2026-12-29", note = "", createdAt = 1L,
            saleId = "s1", saleItemsCount = 2
        )
        assertEquals("بضاعة — صنفين", Statement.details(fromSale))
        assertEquals("بضاعة — صنفين", lb.kiral.qayd.ui.kindLine(fromSale))

        val ordinary = Entry(
            id = "e2", customerId = "c1", kind = EntryKind.DEBT, amount = 125000L,
            currency = Currency.USD, date = "2026-12-29", note = "جهاز", createdAt = 2L,
            category = "أجهزة"
        )
        assertEquals("دين · أجهزة · جهاز", Statement.details(ordinary))
        assertEquals("دين · أجهزة", lb.kiral.qayd.ui.kindLine(ordinary))
    }

}
