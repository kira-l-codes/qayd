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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import lb.kiral.qayd.Balances
import lb.kiral.qayd.CategoryReport
import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Money
import lb.kiral.qayd.QDate
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.Route
import lb.kiral.qayd.Share
import lb.kiral.qayd.Statement

// --------------------------------------------------------------------------- the statement

/**
 * The account of one customer as he would show it: every movement with its date, then what he took,
 * what he paid and what is left in each currency. It leaves as WhatsApp text or as one picture.
 */
@Composable
fun StatementScreen(state: QaydState, customerId: String) {
    val colors = Qayd.colors
    val context = LocalContext.current
    val customer = state.customer(customerId)
    if (customer == null) return
    val today = QDate.todayIso()
    val entries = state.entries
    val balance = Balances.balance(customerId, entries)
    val timeline = remember(customerId, entries) { Balances.timeline(customerId, entries).reversed() }
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("statement"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 94.dp, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "sheet") {
                StatementPreview(customer = customer, timeline = timeline, balance = balance, today = today)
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
                .padding(bottom = 24.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PillButton(
                text = "إرسال صورة",
                onClick = {
                    val bitmap = Statement.image(context, customer, entries, today)
                    Share.image(context, bitmap, "qayd-${customer.id}.png")
                },
                icon = Icons.Rounded.Share,
                modifier = Modifier.weight(1f),
                testTag = "share-image"
            )
            PillButton(
                text = "إرسال نص",
                onClick = { Share.text(context, Statement.text(customer, entries, today)) },
                filled = false,
                modifier = Modifier.weight(1f),
                testTag = "share-text"
            )
        }
    }
}

@Composable
private fun StatementPreview(
    customer: Customer,
    timeline: List<Entry>,
    balance: Balances.CustomerBalance,
    today: String
) {
    val colors = Qayd.colors
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(24.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("قيد", style = Type.title, color = colors.text)
                Text("دفتر ديون المحل", style = Type.small, color = colors.faint)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("كشف حساب", style = Type.label, color = colors.muted)
                Text(QDate.format(today), style = Type.small, color = colors.faint)
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Spacer(Modifier.height(14.dp))
        Text(customer.name, style = Type.row, color = colors.text)
        if (customer.phone.isNotBlank()) Text(customer.phone, style = Type.small, color = colors.faint)
        if (customer.promiseDate.isNotBlank()) {
            Text("الوعد: " + QDate.format(customer.promiseDate), style = Type.small, color = colors.muted)
        }
        Spacer(Modifier.height(12.dp))
        if (timeline.isEmpty()) {
            Text("لا حركات بعد.", style = Type.small, color = colors.faint)
        } else {
            for (entry in timeline) {
                val isDebt = entry.kind == EntryKind.DEBT
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            listOfNotNull(
                                QDate.format(entry.date),
                                if (isDebt) "دين" else "دفعة",
                                entry.category.ifBlank { null },
                                entry.note.ifBlank { null }
                            ).joinToString(" · "),
                            style = Type.body,
                            color = colors.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        Money.ltr((if (isDebt) "+" else "−") + Money.display(entry.amount, entry.currency)),
                        style = Type.amountSmall,
                        color = if (isDebt) colors.clay else colors.mint
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            }
        }
        Spacer(Modifier.height(12.dp))
        StatementLine("عليه", balance.usdDebts, balance.lbpDebts, colors.text, false)
        StatementLine("دفع", balance.usdPayments, balance.lbpPayments, colors.mint, false)
        StatementLine("الباقي", balance.usd, balance.lbp, if (balance.usd < 0 || balance.lbp < 0) colors.danger else colors.mint, true)
    }
}

@Composable
private fun StatementLine(label: String, usd: Long, lbp: Long, tint: androidx.compose.ui.graphics.Color, emphasis: Boolean) {
    val colors = Qayd.colors
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = Type.small, color = colors.faint)
        Spacer(Modifier.weight(1f))
        Text(
            Money.ltr(Money.display(usd, Currency.USD)),
            style = if (emphasis) Type.row else Type.amountSmall,
            color = tint
        )
        Spacer(Modifier.width(10.dp))
        Text(
            Money.ltr(Money.display(lbp, Currency.LBP)),
            style = if (emphasis) Type.amountSmall else Type.small,
            color = if (emphasis) colors.sand else colors.sand.copy(alpha = 0.8f)
        )
    }
}

// --------------------------------------------------------------------------- reports

/** Every debt grouped by the category it was given, in both currencies. */
@Composable
fun ReportsScreen(state: QaydState) {
    val colors = Qayd.colors
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val reports = remember(state.entries, state.settings.categories) { state.reportByCategory() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().testTag("reports"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 94.dp, bottom = 60.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(reports, key = { it.name.ifBlank { "none" } }) { report ->
                CategoryReportRow(report)
            }
            if (reports.isEmpty()) {
                item(key = "empty") {
                    EmptyState(title = "لا ديون بعد", hint = "كل دين يُسجَّل بفئة، وهنا تُجمع الفئات")
                }
            }
        }
        GlassHeader(
            title = "التقارير",
            subtitle = "الديون بحسب الفئة",
            scrolled = scrolled,
            onBack = { state.back() },
            showSearch = false,
            modifier = Modifier.align(Alignment.TopCenter)
        )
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
