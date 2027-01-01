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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lb.kiral.qayd.Currency
import lb.kiral.qayd.Money
import lb.kiral.qayd.Product
import lb.kiral.qayd.ProductUnit
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.Route
import java.util.UUID

/**
 * What the shop sells, on the phone first. It reads the local store the way the customers list does,
 * so it opens with no network at all, and it searches the way a shopkeeper looks for a thing: by its
 * name, its code, its barcode or its shelf.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductsScreen(state: QaydState) {
    val colors = Qayd.colors
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var showArchived by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val shown = remember(state.products, query, showArchived) {
        val text = query.trim()
        state.products
            .filter { it.archived == showArchived }
            .filter {
                text.isEmpty() ||
                    it.name.contains(text, true) ||
                    it.sku.contains(text, true) ||
                    it.barcode.contains(text, true) ||
                    it.category.contains(text, true)
            }
            .sortedBy { it.name }
    }

    PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = { state.syncNowInBackground(announce = false) },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("products-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 168.dp, bottom = 160.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (shown.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = if (showArchived) "ما في مواد محفوظة" else "ما في مواد بعد",
                        hint = if (showArchived) "المنتج اللي بتحفظه بيطلع هون" else "أضف منتج من الزر تحت"
                    )
                }
            }
            items(shown, key = { it.id }) { product ->
                ProductRow(product) {
                    // Reading the shelf is everyone's; changing a product is the granted one's.
                    if (state.canManageProducts) state.route = Route.ProductForm(product.id)
                }
            }
        }

        GlassHeader(
            title = "المنتجات",
            subtitle = productCountLabel(state.products.count { !it.archived }),
            scrolled = scrolled,
            onBack = { state.back() },
            showSearch = false
        )

        Column(
            Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 76.dp, start = 16.dp, end = 16.dp)
        ) {
            QaydField(
                value = query,
                onValueChange = { query = it },
                tag = "products-search",
                placeholder = "ابحث بالاسم أو الباركود أو الصنف"
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (showArchived) "المحفوظة" else "المعروضة",
                    style = Type.small,
                    color = colors.muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showArchived = !showArchived }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("products-archived-toggle")
                )
                Spacer(Modifier.weight(1f))
            }
        }

        // Adding a product is the one action on this screen, so it sits where the thumb is. An
        // employee the owner has not granted the catalogue to does not see it at all.
        if (state.canManageProducts) Row(
            Modifier
                .align(Alignment.BottomEnd)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(end = 20.dp, bottom = 28.dp)
                .clip(CircleShape)
                .background(colors.mint)
                .clickable { state.route = Route.ProductForm(null) }
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .testTag("fab-add-product"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Add, null, tint = colors.mintInk)
            Spacer(Modifier.width(8.dp))
            Text("منتج", style = Type.row, color = colors.mintInk)
        }
    }
}

/** One product: its name, and the one price a shopkeeper reads first. */
@Composable
private fun ProductRow(product: Product, onClick: () -> Unit) {
    val colors = Qayd.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                product.name,
                style = Type.body.copy(fontWeight = FontWeight.Bold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                listOfNotNull(
                    product.unit.titleAr,
                    product.category.ifBlank { null },
                    product.barcode.ifBlank { null },
                    product.sku.ifBlank { null }
                ).joinToString(" · "),
                style = Type.small,
                color = colors.faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (product.priceUsd > 0L) {
                Text(Money.ltr(Money.display(product.priceUsd, Currency.USD)), style = Type.amount, color = colors.mint)
            }
            if (product.priceLbp > 0L) {
                Text(Money.ltr(Money.display(product.priceLbp, Currency.LBP)), style = Type.amountSmall, color = colors.sand)
            }
        }
    }
}

/**
 * Adding or changing a product. Everything here is what the contract takes and nothing else: name,
 * codes, unit, shelf, and the two prices he actually quotes. The variant control is not on this
 * screen: a grocery must never meet it, and phase one sells nothing yet.
 */
@Composable
fun ProductFormScreen(state: QaydState, id: String?) {
    val colors = Qayd.colors
    val existing = id?.let { state.product(it) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var barcode by remember { mutableStateOf(existing?.barcode ?: "") }
    var sku by remember { mutableStateOf(existing?.sku ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: "") }
    var unit by remember { mutableStateOf(existing?.unit ?: ProductUnit.PIECE) }
    var priceUsd by remember { mutableStateOf(existing?.let { moneyText(it.priceUsd) } ?: "") }
    var priceLbp by remember { mutableStateOf(existing?.let { moneyText(it.priceLbp) } ?: "") }
    var costUsd by remember { mutableStateOf(existing?.let { moneyText(it.costUsd) } ?: "") }

    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp)
            .testTag("product-form")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (existing == null) "منتج جديد" else "تعديل منتج",
                style = Type.headline,
                color = colors.text
            )
            Spacer(Modifier.weight(1f))
            Text("رجوع", style = Type.small, color = colors.muted, modifier = Modifier.clickable { state.back() })
        }
        Spacer(Modifier.height(14.dp))

        QaydField(name, { name = it }, tag = "product-name", label = "الاسم", placeholder = "كيس رز ٥ كيلو")
        Spacer(Modifier.height(10.dp))
        QaydField(barcode, { barcode = it }, tag = "product-barcode", label = "الباركود", numeric = true)
        Spacer(Modifier.height(10.dp))
        QaydField(sku, { sku = it }, tag = "product-sku", label = "الرمز (SKU)")
        Spacer(Modifier.height(10.dp))
        QaydField(category, { category = it }, tag = "product-category", label = "الصنف", placeholder = "مواد غذائية")
        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf(ProductUnit.PIECE, ProductUnit.SERVICE).forEach { choice ->
                val on = unit == choice
                Text(
                    choice.titleAr,
                    style = Type.small,
                    color = if (on) colors.mintInk else colors.muted,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (on) colors.mint else colors.surface)
                        .clickable { unit = choice }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("product-unit-${choice.wire}")
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        QaydField(priceUsd, { priceUsd = it }, tag = "product-price-usd", label = "السعر بالدولار", numeric = true)
        Spacer(Modifier.height(10.dp))
        QaydField(priceLbp, { priceLbp = it }, tag = "product-price-lbp", label = "السعر بالليرة", numeric = true)
        Spacer(Modifier.height(10.dp))
        QaydField(costUsd, { costUsd = it }, tag = "product-cost-usd", label = "الكلفة بالدولار (اختياري)", numeric = true)
        Spacer(Modifier.height(18.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(colors.mint)
                .clickable {
                    val saved = Product(
                        id = existing?.id ?: UUID.randomUUID().toString(),
                        name = name,
                        sku = sku,
                        barcode = barcode,
                        unit = unit,
                        category = category,
                        priceUsd = hundredths(priceUsd),
                        priceLbp = hundredths(priceLbp),
                        costUsd = hundredths(costUsd),
                        costLbp = 0L,
                        trackStock = existing?.trackStock ?: false,
                        archived = existing?.archived ?: false,
                        createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                        rev = existing?.rev ?: 0L
                    )
                    if (state.saveProduct(saved)) state.route = Route.Products
                }
                .padding(vertical = 16.dp)
                .testTag("product-save"),
            horizontalArrangement = Arrangement.Center
        ) {
            Text("حفظ", style = Type.row, color = colors.mintInk)
        }

        if (existing != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                if (existing.archived) "رجّع المنتج للعرض" else "احفظ المنتج (بيختفي من البيع)",
                style = Type.small,
                color = colors.muted,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .clickable {
                        state.archiveProduct(existing.id, !existing.archived)
                        state.route = Route.Products
                    }
                    .padding(vertical = 14.dp)
                    .testTag("product-archive"),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        Spacer(Modifier.height(40.dp))
    }
}

/**
 * «منتج واحد»، «منتجان»، «3 منتجات» — the count in the words a shopkeeper counts in, not a number
 * glued to a noun.
 */
fun productCountLabel(count: Int): String = when (count) {
    0 -> "ما في منتجات"
    1 -> "منتج واحد"
    2 -> "منتجان"
    in 3..10 -> "$count منتجات"
    else -> "$count منتجاً"
}

/** What he types is in whole units; the store keeps hundredths, like an entry amount. */
private fun hundredths(text: String): Long {
    val clean = text.trim().replace("٬", "").replace(",", "")
    if (clean.isEmpty()) return 0L
    val parts = clean.split('.')
    val whole = parts[0].filter { it.isDigit() }.ifEmpty { "0" }.toLongOrNull() ?: 0L
    val fraction = parts.getOrNull(1)?.filter { it.isDigit() }?.take(2)?.padEnd(2, '0') ?: "00"
    return whole * 100L + (fraction.toLongOrNull() ?: 0L)
}

/** The same value back out, for editing. */
private fun moneyText(hundredths: Long): String {
    if (hundredths <= 0L) return ""
    val whole = hundredths / 100L
    val rest = hundredths % 100L
    return if (rest == 0L) "$whole" else "$whole.${rest.toString().padStart(2, '0')}"
}
