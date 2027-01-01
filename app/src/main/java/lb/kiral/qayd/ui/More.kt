package lb.kiral.qayd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lb.kiral.qayd.Balances
import lb.kiral.qayd.CategoryReport
import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Money
import java.io.File
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import lb.kiral.qayd.QDate
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.ReportPeriod
import lb.kiral.qayd.Reports
import lb.kiral.qayd.Route
import lb.kiral.qayd.Save
import lb.kiral.qayd.Share
import lb.kiral.qayd.Statement

// --------------------------------------------------------------------------- the statement

/**
 * The account of one customer as he would show it: every movement with its date, then what he took,
 * what he paid and what is left, each currency in its own block so the two can never be mixed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementScreen(state: QaydState, customerId: String) {
    val colors = Qayd.colors
    val context = LocalContext.current
    val customer = state.customer(customerId)
    if (customer == null) return
    val today = QDate.todayIso()
    val entries = state.entries
    val listState = rememberLazyListState()
    var textChoice by remember { mutableStateOf(false) }
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = { state.syncNowInBackground(announce = false) },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("statement"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 94.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "sheet") {
                StatementPreview(customer = customer, entries = entries, today = today)
            }
        }

        GlassHeader(
            title = "كشف حساب",
            subtitle = customer.name,
            scrolled = scrolled,
            onBack = { state.back() },
            showSearch = false,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 24.dp, start = 12.dp, end = 12.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Four actions of one shape and one height: the label never wraps, never clips.
            StatementAction(
                label = "صورة",
                tag = "share-image",
                primary = true,
                onClick = { Statement.shareImage(context, customer, entries, today) }
            )
            StatementAction(
                label = "PDF",
                tag = "share-pdf",
                onClick = {
                    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                    val file = Statement.pdf(context, customer, entries, today, File(dir, "qayd-${customer.id}.pdf"))
                    Share.pdf(context, file)
                }
            )
            StatementAction(
                label = "نص",
                tag = "share-text",
                onClick = {
                    // A long history asks first: every movement, or only the summary.
                    if (Statement.isLong(customer.id, entries)) {
                        textChoice = true
                    } else {
                        Share.text(context, Statement.text(customer, entries, today))
                    }
                }
            )
            StatementAction(
                label = "حفظ",
                tag = "save-phone",
                onClick = {
                    val picture = Statement.image(context, customer, entries, today)
                    val savedPicture = Save.image(context, picture, "qayd-${customer.id}.png")
                    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                    val paper = Statement.pdf(context, customer, entries, today, File(dir, "qayd-${customer.id}.pdf"))
                    val savedPaper = Save.pdf(context, paper, "qayd-${customer.id}.pdf")
                    state.message = when {
                        savedPicture != null && savedPaper != null -> "انحفظت في الصور وفي التنزيلات"
                        savedPicture != null -> "انحفظت في الصور"
                        savedPaper != null -> "انحفظت في التنزيلات"
                        else -> "ما انحفظت"
                    }
                }
            )
        }

        if (textChoice) {
            OverlaySheet(title = "إرسال النص", onDismiss = { textChoice = false }) {
                SheetAction(
                    icon = Icons.Rounded.Share,
                    label = "مع كل الحركات",
                    value = "${entries.count { it.customerId == customer.id }} حركة",
                    onClick = {
                        textChoice = false
                        Share.text(context, Statement.text(customer, entries, today, withDetails = true))
                    },
                    modifier = Modifier.testTag("text-all")
                )
                SheetAction(
                    icon = Icons.Rounded.Check,
                    label = "الملخص فقط",
                    value = "الملخص والأرقام",
                    onClick = {
                        textChoice = false
                        Share.text(context, Statement.text(customer, entries, today, withDetails = false))
                    },
                    modifier = Modifier.testTag("text-summary")
                )
            }
        }
    }
}

/** One of the four statement actions: same shape, same height, a label that never wraps. */
@Composable
private fun RowScope.StatementAction(
    label: String,
    tag: String,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    val colors = Qayd.colors
    Surface(
        modifier = Modifier
            .weight(1f)
            .height(56.dp)
            .clip(CircleShape)
            .clickable(onClick = ticked(onClick))
            .testTag(tag),
        shape = CircleShape,
        color = if (primary) colors.mint else colors.surfaceHigh,
        contentColor = if (primary) colors.mintInk else colors.text,
        border = if (primary) null else BorderStroke(1.dp, colors.hairline)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                style = Type.label,
                fontSize = 15.sp,
                maxLines = 1,
                softWrap = false,
                color = if (primary) colors.mintInk else colors.text,
                modifier = Modifier.testTag("label-$tag")
            )
        }
    }
}

@Composable
private fun StatementPreview(
    customer: Customer,
    entries: List<Entry>,
    today: String
) {
    val context = LocalContext.current
    // The preview is the sheet itself: the very pages that go out as a picture and as a PDF.
    val pages = remember(customer, entries, today) { Statement.pages(context, customer, entries, today) }
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        pages.forEachIndexed { index, page ->
            Image(
                bitmap = page.asImageBitmap(),
                contentDescription = "كشف حساب، صفحة ${index + 1}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .testTag("statement-page-${index + 1}")
            )
        }
    }
}

/** One currency as the table it is printed as: date, details, taken, paid, balance. */
@Composable
private fun CurrencyTable(customerId: String, entries: List<Entry>, currency: Currency) {
    val colors = Qayd.colors
    val rows = remember(customerId, entries, currency) { Statement.rows(customerId, entries, currency) }
    val totals = remember(rows) { Statement.totals(rows) }
    Column(Modifier.fillMaxWidth().testTag("statement-" + currency.name.lowercase())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CurrencyTag(currency)
            Spacer(Modifier.width(6.dp))
            Text(currency.titleAr, style = Type.small, color = colors.faint)
        }
        Spacer(Modifier.height(6.dp))
        TableRow(
            date = "التاريخ",
            details = "التفاصيل",
            debt = "دين",
            payment = "دفعة",
            balance = "الرصيد",
            header = true
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.muted))
        if (rows.isEmpty()) {
            TableRow(date = "—", details = "لا حركات", debt = "—", payment = "—", balance = "—")
        } else {
            for (row in rows) {
                TableRow(
                    date = row.date,
                    details = row.details,
                    debt = if (row.debt == 0L) "—" else Money.format(row.debt, currency),
                    payment = if (row.payment == 0L) "—" else Money.format(row.payment, currency),
                    balance = Money.format(row.balance, currency),
                    debtColor = colors.clay,
                    paymentColor = colors.mint
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceHigh)
                .padding(horizontal = 6.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("الإجمالي", style = Type.small.copy(fontWeight = FontWeight.Bold), color = colors.text, modifier = Modifier.weight(1f))
            Text(Money.format(totals.debt, currency), style = Type.small.copy(fontWeight = FontWeight.Bold), color = colors.clay, modifier = Modifier.width(56.dp), textAlign = TextAlign.Start)
            Text(Money.format(totals.payment, currency), style = Type.small.copy(fontWeight = FontWeight.Bold), color = colors.mint, modifier = Modifier.width(56.dp), textAlign = TextAlign.Start)
            Text(Money.format(totals.balance, currency), style = Type.small.copy(fontWeight = FontWeight.Bold), color = if (totals.balance < 0) colors.clay else colors.mint, modifier = Modifier.width(64.dp), textAlign = TextAlign.Start)
        }
    }
}

@Composable
private fun TableRow(
    date: String,
    details: String,
    debt: String,
    payment: String,
    balance: String,
    header: Boolean = false,
    debtColor: Color? = null,
    paymentColor: Color? = null
) {
    val colors = Qayd.colors
    val style = if (header) Type.small.copy(fontWeight = FontWeight.Bold) else Type.small
    val tone = if (header) colors.muted else colors.text
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(details, style = style, color = tone, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(date, style = style, color = tone, maxLines = 1, modifier = Modifier.width(62.dp), textAlign = TextAlign.Start)
        Text(debt, style = style, color = debtColor ?: tone, maxLines = 1, modifier = Modifier.width(56.dp), textAlign = TextAlign.Start)
        Text(payment, style = style, color = paymentColor ?: tone, maxLines = 1, modifier = Modifier.width(56.dp), textAlign = TextAlign.Start)
        Text(balance, style = style, color = if (header) tone else colors.text, maxLines = 1, modifier = Modifier.width(64.dp), textAlign = TextAlign.Start)
    }
}

// --------------------------------------------------------------------------- reports

/** التقارير: what is owed, what came in, where the debts sit and whether collection keeps up. */
@Composable
fun ReportsTab(state: QaydState) {
    val colors = Qayd.colors
    val today = QDate.todayIso()
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val period = state.reportPeriod
    val summary = remember(state.customers, state.entries) { Reports.summary(state.customers, state.entries, today) }
    val reports = remember(state.entries, state.settings.categories, period) { state.reportByCategory(period) }
    val debtors = remember(state.customers, state.entries) { Reports.topDebtors(state.customers, state.entries) }
    val months = remember(state.entries) { Reports.months(state.entries, today) }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("reports"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 142.dp, bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "summary") { SummaryCard(summary, state.settings.rateLbpPerUsd) }
            item(key = "categories-label") { SectionLabel("الديون بحسب الفئة") }
            items(reports, key = { "cat-" + it.name }) { report -> CategoryReportRow(report) }
            item(key = "debtors-label") { SectionLabel("أكثر خمسة مدينين") }
            items(debtors, key = { "top-" + it.customer.id }) { debtor ->
                DebtorRow(debtor, state.settings.rateLbpPerUsd)
            }
            if (debtors.isEmpty()) {
                item(key = "no-debtors") {
                    Text("لا أحد مدين الآن", style = Type.body, color = colors.faint, modifier = Modifier.padding(8.dp))
                }
            }
            item(key = "months-label") { SectionLabel("شهر بشهر: دين جديد مقابل الدفعات") }
            item(key = "months") { MonthsCard(months) }
        }

        GlassHeader(
            title = "التقارير",
            subtitle = period.labelAr,
            scrolled = scrolled,
            showSearch = false,
            onMenu = { state.showMenu = true },
            modifier = Modifier.align(Alignment.TopCenter),
            bottom = {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReportPeriod.entries.forEach { option ->
                        FilterChip(
                            label = option.labelAr,
                            selected = option == period,
                            onClick = { state.reportPeriod = option },
                            testTag = "period-" + option.name.lowercase()
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    val colors = Qayd.colors
    Text(
        text,
        style = Type.label,
        color = colors.muted,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)
    )
}

@Composable
private fun SummaryCard(summary: Reports.Summary, rateLbpPerUsd: Long) {
    val colors = Qayd.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(24.dp))
            .padding(16.dp)
            .testTag("report-summary")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("المجموع المتبقّي", style = Type.small, color = colors.muted)
            Spacer(Modifier.weight(1f))
            Text(customersLabel(summary.owingCount), style = Type.small, color = colors.faint)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Money.ltr(Money.display(summary.owedUsd, Currency.USD)), style = Type.display, color = colors.mint)
            Spacer(Modifier.width(14.dp))
            Text(Money.ltr(Money.display(summary.owedLbp, Currency.LBP)), style = Type.row, color = colors.sand)
        }
        Spacer(Modifier.height(8.dp))
        ApproxLine(usd = summary.owedUsd, lbp = summary.owedLbp, rateLbpPerUsd = rateLbpPerUsd)
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("محصّل هذا الشهر", style = Type.small, color = colors.muted)
            Spacer(Modifier.weight(1f))
            Text(Money.ltr(Money.display(summary.collectedUsd, Currency.USD)), style = Type.amountSmall, color = colors.mint)
            Spacer(Modifier.width(12.dp))
            Text(Money.ltr(Money.display(summary.collectedLbp, Currency.LBP)), style = Type.small, color = colors.sand)
        }
    }
}

@Composable
private fun DebtorRow(debtor: Reports.TopDebtor, rateLbpPerUsd: Long) {
    val colors = Qayd.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(debtor.customer.name, style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text, modifier = Modifier.weight(1f))
        if (debtor.usd > 0L) {
            Text(Money.ltr(Money.display(debtor.usd, Currency.USD)), style = Type.amountSmall, color = colors.mint)
            Spacer(Modifier.width(10.dp))
        }
        if (debtor.lbp > 0L) {
            Text(Money.ltr(Money.display(debtor.lbp, Currency.LBP)), style = Type.small, color = colors.sand)
        }
        Money.approximateUsd(debtor.usd, debtor.lbp, rateLbpPerUsd)?.let { combined ->
            Spacer(Modifier.width(10.dp))
            Text(
                "≈ " + Money.ltr(Money.display(combined, Currency.USD)),
                style = Type.small,
                color = colors.faint
            )
        }
    }
}

@Composable
private fun CategoryReportRow(report: CategoryReport) {
    val colors = Qayd.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                report.name.ifBlank { "بلا فئة" },
                style = Type.row,
                color = if (report.name.isBlank()) colors.faint else colors.text
            )
            Spacer(Modifier.weight(1f))
            Text("${report.count}", style = Type.small, color = colors.faint)
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Money.ltr(Money.display(report.usd, Currency.USD)), style = Type.amountSmall, color = colors.mint)
            Spacer(Modifier.width(12.dp))
            Text(Money.ltr(Money.display(report.lbp, Currency.LBP)), style = Type.small, color = colors.sand)
        }
    }
}

/** Six months of new debt against what came in, each currency scaled against its own biggest month. */
@Composable
private fun MonthsCard(months: List<Reports.MonthLine>) {
    val colors = Qayd.colors
    if (months.isEmpty()) return
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(24.dp))
            .padding(16.dp)
            .testTag("report-months")
    ) {
        MonthBlock("بالدولار", months.map { it.label to (it.debtUsd to it.payUsd) }, Currency.USD)
        Spacer(Modifier.height(16.dp))
        MonthBlock("بالليرة", months.map { it.label to (it.debtLbp to it.payLbp) }, Currency.LBP)
    }
}

@Composable
private fun MonthBlock(title: String, rows: List<Pair<String, Pair<Long, Long>>>, currency: Currency) {
    val colors = Qayd.colors
    val biggest = rows.maxOfOrNull { maxOf(it.second.first, it.second.second) } ?: 0L
    Column(Modifier.fillMaxWidth()) {
        Text(title, style = Type.small, color = colors.faint)
        Spacer(Modifier.height(8.dp))
        for ((label, values) in rows) {
            val (debt, pay) = values
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = Type.small, color = colors.muted, modifier = Modifier.width(64.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Bar(fraction = if (biggest <= 0L) 0f else debt.toFloat() / biggest, color = colors.clay)
                    Bar(fraction = if (biggest <= 0L) 0f else pay.toFloat() / biggest, color = colors.mint)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(Money.ltr(Money.display(debt, currency)), style = Type.small, color = colors.clay)
                    Text(Money.ltr(Money.display(pay, currency)), style = Type.small, color = colors.mint)
                }
            }
        }
    }
}

@Composable
private fun Bar(fraction: Float, color: Color) {
    val colors = Qayd.colors
    Box(
        Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(colors.surfaceHigh)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(color)
        )
    }
}

// --------------------------------------------------------------------------- overdue

/** The customers whose promise passed while they still owe, longest wait first. */
@Composable
fun OverdueSheet(state: QaydState, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    val today = QDate.todayIso()
    val overdue = remember(state.customers, state.entries) { Balances.overdue(state.customers, state.entries, today) }
    OverlaySheet(title = "وعود متأخرة", onDismiss = onDismiss) {
        if (overdue.isEmpty) {
            Text("لا وعود متأخرة", style = Type.body, color = colors.faint)
        }
        for (customer in overdue.customers) {
            val balance = Balances.balance(customer.id, state.entries)
            val late = Balances.daysLate(customer.promiseDate, today)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        onDismiss()
                        state.route = Route.Customer(customer.id)
                    }
                    .padding(horizontal = 10.dp, vertical = 12.dp)
                    .testTag("overdue-" + customer.id),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(customer.name, style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text)
                    Text(
                        "الوعد كان ${QDate.format(customer.promiseDate)} · متأخر $late يوم",
                        style = Type.small,
                        color = colors.clay
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    if (balance.usd > 0) {
                        Text(Money.ltr(Money.display(balance.usd, Currency.USD)), style = Type.amountSmall, color = colors.mint)
                    }
                    if (balance.lbp > 0) {
                        Text(Money.ltr(Money.display(balance.lbp, Currency.LBP)), style = Type.small, color = colors.sand)
                    }
                }
            }
        }
    }
}

// --------------------------------------------------------------------------- categories in settings

/** The list of categories he can give a debt: add, rename, remove. */
@Composable
fun CategorySheet(state: QaydState, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    var draft by remember { mutableStateOf("") }
    var editingName by remember { mutableStateOf<String?>(null) }
    var editingValue by remember { mutableStateOf("") }

    OverlaySheet(title = "فئات الديون", onDismiss = onDismiss) {
        for (name in state.settings.categories) {
            if (editingName == name) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QaydField(
                        value = editingValue,
                        onValueChange = { editingValue = it },
                        tag = "edit-category",
                        modifier = Modifier.weight(1f)
                    )
                    RoundIconButton(Icons.Rounded.Check, "حفظ", {
                        if (state.renameCategory(name, editingValue)) editingName = null
                    }, tint = colors.mint)
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, style = Type.body, color = colors.text, modifier = Modifier.weight(1f))
                    RoundIconButton(Icons.Rounded.Edit, "تعديل", {
                        editingName = name
                        editingValue = name
                    }, tint = colors.muted)
                    RoundIconButton(Icons.Rounded.Delete, "حذف", { state.deleteCategory(name) }, tint = colors.muted)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QaydField(
                value = draft,
                onValueChange = { draft = it },
                tag = "new-category",
                placeholder = "فئة جديدة",
                modifier = Modifier.weight(1f)
            )
            RoundIconButton(Icons.Rounded.Add, "إضافة", {
                if (state.addCategory(draft)) draft = ""
            }, tint = colors.mint)
        }
        Spacer(Modifier.height(6.dp))
        Text("حذف فئة لا يمسّ الديون المسجّلة بها.", style = Type.small, color = colors.faint)
    }
}

// --------------------------------------------------------------------------- the exchange rate

/**
 * The rate is his own: how many lira to the dollar today. It is only ever used for the approximate
 * line beside the exact balances, and it is never fetched from anywhere.
 */
@Composable
fun RateSheet(state: QaydState, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    var draft by remember {
        mutableStateOf(
            if (state.settings.rateLbpPerUsd > 0L) state.settings.rateLbpPerUsd.toString() else ""
        )
    }
    OverlaySheet(title = "سعر صرف الدولار", onDismiss = onDismiss) {
        Text(
            "كم ليرة للدولار الواحد؟ يُستخدم لحساب سطر «≈ المجموع» فقط، والأرقام الدقيقة تبقى كما هي.",
            style = Type.small,
            color = colors.muted
        )
        Spacer(Modifier.height(10.dp))
        QaydField(
            value = draft,
            onValueChange = { draft = it.filter { char -> char.isDigit() } },
            tag = "rate-field",
            label = "ليرة للدولار",
            numeric = true
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(
                text = "حفظ",
                onClick = {
                    state.setRate(draft.toLongOrNull() ?: 0L)
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
                testTag = "save-rate"
            )
            PillButton(
                text = "إلغاء",
                onClick = onDismiss,
                filled = false,
                modifier = Modifier.weight(1f)
            )
        }
        if (state.settings.rateLbpPerUsd > 0L) {
            Spacer(Modifier.height(10.dp))
            Text(
                "الحالي: " + Money.group(state.settings.rateLbpPerUsd.toString()) + " ل.ل للدولار",
                style = Type.small,
                color = colors.faint
            )
        }
    }
}

// --------------------------------------------------------------------------- the shop's number

/**
 * The number the customer is asked to call. It is written once and dropped into every reminder in
 * place of «{رقم المحل}», so a message never goes out telling a man to call nowhere.
 */
@Composable
fun ShopPhoneSheet(state: QaydState, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    var draft by remember { mutableStateOf(state.settings.shopPhone) }
    OverlaySheet(title = "رقم المحل", onDismiss = onDismiss) {
        Text(
            "الرقم اللي بيشوفه الزبون برسالة التذكير. إذا تركته فاضي، بينكتب «—» بمحلّه.",
            style = Type.small,
            color = colors.muted
        )
        Spacer(Modifier.height(10.dp))
        QaydField(
            value = draft,
            onValueChange = { draft = it.filter { char -> char.isDigit() || char == '+' || char == ' ' } },
            tag = "shop-phone-field",
            label = "الرقم",
            numeric = true
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(
                text = "حفظ",
                onClick = {
                    state.setShopPhone(draft)
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
                testTag = "save-shop-phone"
            )
            PillButton("إلغاء", onClick = onDismiss, filled = false, modifier = Modifier.weight(1f))
        }
    }
}
