package lb.kiral.qayd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Money
import lb.kiral.qayd.PaymentMethod
import lb.kiral.qayd.Product
import lb.kiral.qayd.QDate
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.ReceiptPdf
import lb.kiral.qayd.Share
import lb.kiral.qayd.Route
import lb.kiral.qayd.Sale
import lb.kiral.qayd.SaleKind
import lb.kiral.qayd.SaleLine
import lb.kiral.qayd.SaleResult

/**
 * The till. Everything the shopkeeper does at the counter, on one screen: pick the money, tap the
 * things, take the cash or put it on the customer's account. The price is copied from the shelf at
 * the moment of the tap and never looked up again, so a receipt keeps what it was rung up at.
 */
@Composable
fun TillScreen(state: QaydState) {
    val colors = Qayd.colors
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    var currency by remember { mutableStateOf(Currency.USD) }
    var query by remember { mutableStateOf("") }
    var lines by remember { mutableStateOf(listOf<SaleLine>()) }
    var kind by remember { mutableStateOf(SaleKind.CASH) }
    var method by remember { mutableStateOf(PaymentMethod.CASH) }
    var customerId by remember { mutableStateOf("") }
    var discountText by remember { mutableStateOf("") }
    var pickCustomer by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) }

    val subtotal = lines.sumOf { it.lineTotal }
    val discount = if (state.canDiscount) (Money.parse(discountText) ?: 0L) else 0L
    val total = (subtotal - discount).coerceAtLeast(0L)
    val customer = customerId.takeIf { it.isNotBlank() }?.let { state.customer(it) }

    val shelf = remember(state.products, query, currency) {
        val text = query.trim()
        state.products
            .filter { !it.archived }
            .filter {
                text.isEmpty() ||
                    it.name.contains(text, true) ||
                    it.sku.contains(text, true) ||
                    it.barcode.contains(text, true) ||
                    it.category.contains(text, true)
            }
            .sortedBy { it.name }
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().weight(1f).testTag("till-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 96.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // The money comes first: one currency for the whole receipt, never converted.
            item(key = "currency") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in listOf(Currency.USD, Currency.LBP)) {
                        val chosen = option == currency
                        val enabled = lines.isEmpty()
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (chosen) colors.mint else colors.surface)
                                .border(1.dp, if (chosen) colors.mint else colors.hairline, RoundedCornerShape(14.dp))
                                .clickable(enabled = enabled) { currency = option }
                                .padding(vertical = 12.dp)
                                .testTag("till-currency-" + option.name),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                option.titleAr,
                                style = Type.label,
                                color = if (chosen) colors.mintInk else if (enabled) colors.text else colors.faint
                            )
                        }
                    }
                }
            }

            item(key = "search") {
                QaydField(
                    value = query,
                    onValueChange = { query = it },
                    tag = "till-search",
                    placeholder = "ابحث بالاسم أو الرمز أو الباركود"
                )
            }

            if (shelf.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "ما في منتجات",
                        hint = "أضف منتجات من قائمة المنتجات لتبيعها من هون"
                    )
                }
            }
            items(shelf, key = { "p-" + it.id }) { product ->
                ShelfRow(product, currency) {
                    val price = if (currency == Currency.USD) product.priceUsd else product.priceLbp
                    if (price <= 0L) {
                        refusal = "«${product.name}» بلا سعر بـ${currency.titleAr}"
                    } else {
                        val existing = lines.indexOfFirst { it.productId == product.id }
                        lines = if (existing >= 0) {
                            lines.toMutableList().also { list ->
                                val line = list[existing]
                                list[existing] = line.copy(quantity = line.quantity + 1)
                            }
                        } else {
                            lines + SaleLine(
                                productId = product.id,
                                name = product.name,
                                unit = product.unit,
                                unitPrice = price,
                                quantity = 1L
                            )
                        }
                        refusal = null
                    }
                }
            }

            if (lines.isNotEmpty()) {
                item(key = "cart-title") {
                    Text("الأصناف", style = Type.title, color = colors.text, modifier = Modifier.padding(top = 6.dp))
                }
                items(lines, key = { "l-" + it.productId }) { line ->
                    CartRow(
                        line = line,
                        currency = currency,
                        onMore = {
                            lines = lines.map {
                                if (it.productId == line.productId) it.copy(quantity = it.quantity + 1) else it
                            }
                        },
                        onLess = {
                            lines = if (line.quantity <= 1L) {
                                lines.filterNot { it.productId == line.productId }
                            } else {
                                lines.map {
                                    if (it.productId == line.productId) it.copy(quantity = it.quantity - 1) else it
                                }
                            }
                        },
                        onRemove = { lines = lines.filterNot { it.productId == line.productId } }
                    )
                }
            }

            item(key = "settle") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("الدفع", style = Type.title, color = colors.text)
                    // One row of ways to settle, so the same word never appears twice: cash, card,
                    // transfer, or on the customer's account when he is allowed to open one.
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Choice("نقداً", kind == SaleKind.CASH && method == PaymentMethod.CASH, "till-cash") {
                            kind = SaleKind.CASH
                            method = PaymentMethod.CASH
                        }
                        Choice("بطاقة", kind == SaleKind.CASH && method == PaymentMethod.CARD, "till-card") {
                            kind = SaleKind.CASH
                            method = PaymentMethod.CARD
                        }
                        Choice("حوالة", kind == SaleKind.CASH && method == PaymentMethod.TRANSFER, "till-transfer") {
                            kind = SaleKind.CASH
                            method = PaymentMethod.TRANSFER
                        }
                        if (state.canCredit) {
                            Choice("دين", kind == SaleKind.CREDIT, "till-credit") { kind = SaleKind.CREDIT }
                        }
                    }

                    if (kind == SaleKind.CREDIT) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.surface)
                                .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
                                .clickable { pickCustomer = true }
                                .padding(horizontal = 14.dp, vertical = 16.dp)
                                .testTag("till-customer"),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Person, null, tint = colors.muted, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    customer?.name ?: "اختر الزبون",
                                    style = Type.body.copy(fontWeight = FontWeight.Bold),
                                    color = if (customer == null) colors.faint else colors.text
                                )
                            }
                        }
                    }

                    if (state.canDiscount) {
                        QaydField(
                            value = discountText,
                            onValueChange = { discountText = Money.formatInput(it) },
                            tag = "till-discount",
                            label = "خصم (${currency.tag})",
                            placeholder = "0",
                            numeric = true
                        )
                    }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("المجموع", style = Type.title, color = colors.text, modifier = Modifier.weight(1f))
                        Text(
                            Money.ltr(Money.display(total, currency)),
                            style = Type.display,
                            color = colors.mint
                        )
                    }
                    if (discount > 0L) {
                        Text(
                            "المجموع قبل الخصم " + Money.ltr(Money.display(subtotal, currency)),
                            style = Type.small,
                            color = colors.muted
                        )
                    }

                    refusal?.let {
                        Text(it, style = Type.small, color = colors.danger)
                    }

                    PillButton(
                        "احفظ البيع",
                        onClick = {
                            val result = state.ringUpSale(
                                kind = kind,
                                currency = currency,
                                customerId = if (kind == SaleKind.CREDIT) customerId else customerId,
                                discount = discount,
                                lines = lines,
                                method = method
                            )
                            when (result) {
                                is SaleResult.Saved -> {
                                    state.route = Route.Receipt(result.sale.id)
                                }
                                is SaleResult.Refused -> refusal = result.reason
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "till-save"
                    )
                    Spacer(Modifier.height(90.dp))
                }
            }
        }
    }

    GlassHeader(
        title = "بيع جديد",
        subtitle = if (lines.isEmpty()) "اختر الأصناف" else "${lines.size} أصناف",
        scrolled = scrolled,
        onBack = { state.back() },
        showSearch = false
    )

    if (pickCustomer) {
        CustomerPickSheet(state) { picked ->
            customerId = picked.id
            pickCustomer = false
        }
    }
}

/** One product on the shelf: what it is called and what it costs in the money of this receipt. */
@Composable
private fun ShelfRow(product: Product, currency: Currency, onAdd: () -> Unit) {
    val colors = Qayd.colors
    val price = if (currency == Currency.USD) product.priceUsd else product.priceLbp
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onAdd)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag("shelf-" + product.id),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(product.name, style = Type.row, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (product.sku.isNotBlank() || product.category.isNotBlank()) {
                Text(
                    listOf(product.sku, product.category).filter { it.isNotBlank() }.joinToString(" · "),
                    style = Type.small,
                    color = colors.muted
                )
            }
        }
        Text(
            if (price <= 0L) "بلا سعر" else Money.ltr(Money.display(price, currency)),
            style = Type.amountSmall,
            color = if (price <= 0L) colors.faint else colors.text
        )
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Rounded.Add, null, tint = colors.mint, modifier = Modifier.size(20.dp))
    }
}

/** A line of the receipt being built, with the quantity where the thumb is. */
@Composable
private fun CartRow(
    line: SaleLine,
    currency: Currency,
    onMore: () -> Unit,
    onLess: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = Qayd.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(line.name, style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                Money.ltr(Money.display(line.unitPrice, currency)) + " × " + line.quantity,
                style = Type.small,
                color = colors.muted
            )
        }
        Text(Money.ltr(Money.display(line.lineTotal, currency)), style = Type.amountSmall, color = colors.text)
        Spacer(Modifier.width(10.dp))
        StepButton(Icons.Rounded.Remove, "أنقص", onLess)
        Spacer(Modifier.width(6.dp))
        StepButton(Icons.Rounded.Add, "زيد", onMore)
        Spacer(Modifier.width(6.dp))
        StepButton(Icons.Rounded.Close, "احذف", onRemove)
    }
}

@Composable
private fun StepButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit) {
    val colors = Qayd.colors
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(colors.surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = colors.muted, modifier = Modifier.size(16.dp))
    }
}

/** A pill that can be chosen; the chosen one wears the mint. */
@Composable
private fun Choice(text: String, chosen: Boolean, tag: String, onClick: () -> Unit) {
    val colors = Qayd.colors
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (chosen) colors.mint else colors.surface)
            .border(1.dp, if (chosen) colors.mint else colors.hairline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = Type.label, color = if (chosen) colors.mintInk else colors.text)
    }
}

/** Picking the customer a credit sale goes on. */
@Composable
private fun CustomerPickSheet(state: QaydState, onPick: (Customer) -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = remember(state.customers, query) {
        val text = query.trim()
        state.customers
            .filter { text.isEmpty() || it.name.contains(text, true) || it.phone.contains(text, true) }
            .sortedBy { it.name }
    }
    OverlaySheet(title = "الزبون", onDismiss = { state.route = state.route }) {
        QaydField(query, { query = it }, tag = "pick-customer-search", placeholder = "ابحث عن زبون")
        Spacer(Modifier.height(10.dp))
        if (shown.isEmpty()) {
            EmptyState(title = "ما في زبائن", hint = "أضف الزبون من قائمة الزبائن")
        }
        for (customer in shown.take(40)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onPick(customer) }
                    .padding(horizontal = 10.dp, vertical = 12.dp)
                    .testTag("pick-customer-" + customer.id),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(customer.name, style = Type.body.copy(fontWeight = FontWeight.Bold), color = Qayd.colors.text, modifier = Modifier.weight(1f))
                if (customer.phone.isNotBlank()) {
                    Text(Money.ltr(customer.phone), style = Type.small, color = Qayd.colors.muted)
                }
            }
        }
    }
}

/** Every receipt the shop wrote, newest first. */
@Composable
fun SalesScreen(state: QaydState) {
    val colors = Qayd.colors
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("sales-list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 96.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.sales.isEmpty()) {
            item(key = "empty") {
                EmptyState(title = "ما في مبيعات بعد", hint = "أول بيع بتسجله بيطلع هون")
            }
        }
        items(state.sales, key = { it.id }) { sale ->
            SaleRow(sale, state) { state.route = Route.Receipt(sale.id) }
        }
    }

    GlassHeader(
        title = "المبيعات",
        subtitle = salesCountLabel(state.sales.size),
        scrolled = scrolled,
        onBack = { state.back() },
        showSearch = false
    )

    Box(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 24.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        PillButton("بيع جديد", onClick = { state.route = Route.Till }, icon = Icons.Rounded.Add, testTag = "sales-new")
    }
}

@Composable
private fun SaleRow(sale: Sale, state: QaydState, onClick: () -> Unit) {
    val colors = Qayd.colors
    val customer = sale.customerId.takeIf { it.isNotBlank() }?.let { state.customer(it) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag("sale-" + sale.id),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                customer?.name ?: "زبون نقدي",
                style = Type.row,
                color = if (sale.isVoided) colors.muted else colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                QDate.format(sale.date) + " · " + sale.kind.titleAr + if (sale.isVoided) " · ملغى" else "",
                style = Type.small,
                color = if (sale.isVoided) colors.danger else colors.muted
            )
        }
        Text(
            Money.ltr(Money.display(sale.total, sale.currency)),
            style = Type.amount,
            color = if (sale.isVoided) colors.faint else colors.text,
            textDecoration = if (sale.isVoided) TextDecoration.LineThrough else null
        )
    }
}

/** One receipt, drawn from its own lines, and the two things he may do with it. */
@Composable
fun ReceiptScreen(state: QaydState, id: String) {
    val colors = Qayd.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val sale = state.sale(id)
    var askVoid by remember { mutableStateOf(false) }
    var refusal by remember { mutableStateOf<String?>(null) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    if (sale == null) {
        EmptyState(title = "ما في فاتورة", hint = "يمكن انحذفت من جهاز تاني")
        GlassHeader(title = "الفاتورة", onBack = { state.back() }, showSearch = false)
        return
    }

    val customer = sale.customerId.takeIf { it.isNotBlank() }?.let { state.customer(it) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("receipt"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 96.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "head") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    if (state.sync.shopName.isBlank()) "قيد" else state.sync.shopName,
                    style = Type.headline,
                    color = colors.text
                )
                Text(QDate.format(sale.date), style = Type.small, color = colors.muted)
                Spacer(Modifier.height(8.dp))
                Text(
                    Money.ltr(Money.display(sale.total, sale.currency)),
                    style = Type.hero,
                    color = if (sale.isVoided) colors.faint else colors.mint,
                    textDecoration = if (sale.isVoided) TextDecoration.LineThrough else null
                )
                Text(
                    sale.kind.titleAr + " · " + if (sale.isVoided) "ملغاة" else "محفوظة",
                    style = Type.label,
                    color = if (sale.isVoided) colors.danger else colors.muted
                )
            }
        }
        item(key = "customer") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceHigh)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Person, null, tint = colors.muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    customer?.name ?: "زبون نقدي",
                    style = Type.body.copy(fontWeight = FontWeight.Bold),
                    color = colors.text,
                    modifier = Modifier.weight(1f)
                )
                if (customer != null) {
                    Text("حساب " + Money.ltr(customer.accountNo.toString()), style = Type.small, color = colors.muted)
                }
            }
        }
        items(sale.items, key = { it.id }) { item ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text)
                    Text(
                        Money.ltr(Money.display(item.unitPrice, sale.currency)) + " × " + item.quantity,
                        style = Type.small,
                        color = colors.muted
                    )
                }
                Text(Money.ltr(Money.display(item.unitPrice * item.quantity, sale.currency)), style = Type.amountSmall, color = colors.text)
            }
        }
        item(key = "totals") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surfaceHigh)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TotalLine("المجموع", Money.display(sale.subtotal, sale.currency))
                if (sale.discount > 0L) TotalLine("الخصم", "− " + Money.display(sale.discount, sale.currency))
                TotalLine("الإجمالي", Money.display(sale.total, sale.currency), strong = true)
                val method = sale.payments.firstOrNull()?.method
                TotalLine(
                    "طريقة الدفع",
                    if (sale.kind == SaleKind.CREDIT) "دين على الزبون" else (method ?: PaymentMethod.CASH).titleAr
                )
            }
        }
        item(key = "actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                refusal?.let { Text(it, style = Type.small, color = colors.danger) }
                PillButton(
                    "مشاركة PDF",
                    onClick = {
                        val file = ReceiptPdf.file(context, sale, customer)
                        Share.pdf(context, file)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Share,
                    testTag = "receipt-share"
                )
                if (state.canVoid(sale)) {
                    DangerPillButton("إلغاء البيع", onClick = { askVoid = true }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }

    GlassHeader(
        title = "الفاتورة",
        subtitle = QDate.format(sale.date),
        scrolled = true,
        onBack = { state.back() },
        showSearch = false
    )

    if (askVoid) {
        ConfirmSheet(
            title = "إلغاء البيع",
            body = "بينشال أثر الفاتورة على الحساب، والفاتورة بتبقى بالكشف. ما بينفع ترجّعها بعد هيك.",
            confirmLabel = "الغِ البيع",
            onConfirm = {
                askVoid = false
                when (val result = state.voidSale(sale.id)) {
                    is SaleResult.Saved -> refusal = null
                    is SaleResult.Refused -> refusal = result.reason
                }
            },
            onDismiss = { askVoid = false }
        )
    }
}

@Composable
private fun TotalLine(label: String, value: String, strong: Boolean = false) {
    val colors = Qayd.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = if (strong) Type.row else Type.body, color = if (strong) colors.text else colors.muted, modifier = Modifier.weight(1f))
        Text(
            Money.ltr(value),
            style = if (strong) Type.amount else Type.amountSmall,
            color = if (strong) colors.mint else colors.text
        )
    }
}

/** «٣ مبيعات» — the count above the list, in the forms the language actually uses. */
fun salesCountLabel(count: Int): String = when (count) {
    0 -> "ما في مبيعات"
    1 -> "بيعة واحدة"
    2 -> "بيعتان"
    in 3..10 -> "$count مبيعات"
    else -> "$count بيعة"
}
