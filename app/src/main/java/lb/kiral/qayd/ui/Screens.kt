package lb.kiral.qayd.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lb.kiral.qayd.Balances
import lb.kiral.qayd.BuildConfig
import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import lb.kiral.qayd.Money
import lb.kiral.qayd.QDate
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.Route
import lb.kiral.qayd.update.Updater

// --------------------------------------------------------------------------- the debts file

/**
 * The file he opens at the counter: what he is owed in both currencies, who owes it, and one pill to
 * add a customer. The search sits in the header, and the whole list runs on under the glass.
 */
@Composable
fun DebtsFileScreen(state: QaydState) {
    val colors = Qayd.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val totals = Balances.totals(state.customers, state.entries)
    val visible = remember(state.customers, state.query) {
        if (state.query.isBlank()) {
            state.customers
        } else {
            state.customers.filter {
                it.name.contains(state.query, ignoreCase = true) || it.phone.contains(state.query)
            }
        }
    }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val exportName = "qayd-" + QDate.format(QDate.todayIso()).replace('/', '-') + ".json"

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) state.exportTo(context, uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.importFrom(context, uri)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("debts-file"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = statusTop + 78.dp,
                bottom = 150.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val release = state.update
            if (release != null) {
                item(key = "update") {
                    UpdateCard(
                        version = release.tag,
                        progress = state.updateProgress,
                        onInstall = {
                            if (state.updateProgress == null) {
                                scope.launch {
                                    state.updateProgress = 0f
                                    val file = withContext(Dispatchers.IO) {
                                        runCatching {
                                            Updater.download(context, release.apkUrl) { progress ->
                                                state.updateProgress = progress
                                            }
                                        }.getOrNull()
                                    }
                                    state.updateProgress = null
                                    when {
                                        file == null -> state.message = "ما نزل التحديث، جرّب مرة ثانية"
                                        Updater.canInstall(context) -> Updater.install(context, file)
                                        else -> {
                                            Updater.openInstallPermission(context)
                                            state.message = "اسمح بتثبيت التطبيقات ثم اضغط تحديث"
                                        }
                                    }
                                }
                            }
                        },
                        onDismiss = { state.dismissUpdate(release.tag) }
                    )
                }
            }
            item(key = "totals") {
                TotalsCard(
                    totals = totals,
                    lastExportAt = state.settings.lastExportAt,
                    onExport = { exportLauncher.launch(exportName) }
                )
            }
            item(key = "label") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("الزبائن", style = Type.label, color = colors.muted)
                    Spacer(Modifier.weight(1f))
                    Text("${visible.size}", style = Type.small, color = colors.faint)
                }
            }
            items(visible, key = { it.id }) { customer ->
                CustomerRow(
                    customer = customer,
                    balance = Balances.balance(customer.id, state.entries),
                    lastDebtDate = Balances.lastDebtDate(customer.id, state.entries),
                    onClick = { state.route = Route.Customer(customer.id) }
                )
            }
            if (visible.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = if (state.query.isBlank()) "لا زبائن بعد" else "لا نتيجة للبحث",
                        hint = if (state.query.isBlank()) "اضغط «زبون جديد» لتكتب أول اسم" else "جرّب اسماً آخر أو رقماً"
                    )
                }
            }
        }

        GlassHeader(
            title = "قيد",
            subtitle = "دفتر ديون المحل",
            scrolled = scrolled,
            searchOpen = state.searchOpen,
            query = state.query,
            onQueryChange = { state.query = it },
            onSearchToggle = {
                state.searchOpen = !state.searchOpen
                if (!state.searchOpen) state.query = ""
            },
            onMenu = { state.showMenu = true },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        PillButton(
            text = "زبون جديد",
            onClick = { state.showNewCustomer = true },
            icon = Icons.Rounded.Add,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 24.dp),
            testTag = "fab-new-customer"
        )
    }

    if (state.showNewCustomer) {
        CustomerSheet(
            title = "زبون جديد",
            initial = null,
            onSave = { name, phone, notes ->
                if (state.addCustomer(name, phone, notes)) state.showNewCustomer = false
            },
            onDismiss = { state.showNewCustomer = false }
        )
    }

    state.editingCustomer?.let { customer ->
        CustomerSheet(
            title = "تعديل الزبون",
            initial = customer,
            onSave = { name, phone, notes ->
                state.updateCustomer(customer.copy(name = name.trim(), phone = phone.trim(), notes = notes.trim()))
                state.editingCustomer = null
            },
            onDismiss = { state.editingCustomer = null }
        )
    }

    if (state.showMenu) {
        HomeMenuSheet(
            state = state,
            onExport = {
                state.showMenu = false
                exportLauncher.launch(exportName)
            },
            onImport = {
                state.showMenu = false
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        )
    }
}

// --------------------------------------------------------------------------- one customer

/** His card: what he owes in each currency, and every debt and payment in one line of dates. */
@Composable
fun CustomerScreen(state: QaydState, customerId: String) {
    val colors = Qayd.colors
    val customer = state.customer(customerId)
    if (customer == null) {
        LaunchedEffect(customerId) { state.route = Route.Home }
        return
    }
    val balance = Balances.balance(customerId, state.entries)
    val timeline = Balances.timeline(customerId, state.entries)
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("customer-card"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = statusTop + 78.dp,
                bottom = 150.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "balances") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceTile(
                        currency = Currency.USD,
                        net = balance.usd,
                        debts = balance.usdDebts,
                        payments = balance.usdPayments,
                        modifier = Modifier.weight(1f).testTag("balance-usd")
                    )
                    BalanceTile(
                        currency = Currency.LBP,
                        net = balance.lbp,
                        debts = balance.lbpDebts,
                        payments = balance.lbpPayments,
                        modifier = Modifier.weight(1f).testTag("balance-lbp")
                    )
                }
            }
            if (customer.phone.isNotBlank() || customer.notes.isNotBlank()) {
                item(key = "contact") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    ) {
                        if (customer.phone.isNotBlank()) {
                            Text(customer.phone, style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text)
                        }
                        if (customer.notes.isNotBlank()) {
                            if (customer.phone.isNotBlank()) Spacer(Modifier.height(4.dp))
                            Text(customer.notes, style = Type.body, color = colors.muted)
                        }
                    }
                }
            }
            item(key = "label") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("الحركات", style = Type.label, color = colors.muted)
                    Spacer(Modifier.weight(1f))
                    Text("${timeline.size}", style = Type.small, color = colors.faint)
                }
            }
            items(timeline, key = { it.id }) { entry ->
                EntryRow(
                    entry = entry,
                    onClick = { state.actionsForEntry = entry },
                    onLongPress = { state.actionsForEntry = entry }
                )
            }
            if (timeline.isEmpty()) {
                item(key = "empty") {
                    EmptyState(title = "لا حركات بعد", hint = "أضف ديناً أو سجّل دفعة من الأزرار تحت")
                }
            }
        }

        GlassHeader(
            title = customer.name,
            subtitle = customer.phone.ifBlank { null },
            scrolled = scrolled,
            onBack = { state.back() },
            onMenu = { state.showCustomerMenu = true },
            showSearch = false,
            showMintDot = false,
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
                text = "إضافة دين",
                onClick = { state.route = Route.Form(customerId, EntryKind.DEBT) },
                icon = Icons.Rounded.Add,
                modifier = Modifier.weight(1f),
                testTag = "add-debt"
            )
            PillButton(
                text = "تسجيل دفعة",
                onClick = { state.route = Route.Form(customerId, EntryKind.PAYMENT) },
                filled = false,
                modifier = Modifier.weight(1f),
                testTag = "add-payment"
            )
        }
    }

    if (state.showCustomerMenu) {
        OverlaySheet(title = customer.name, onDismiss = { state.showCustomerMenu = false }) {
            SheetAction(Icons.Rounded.Edit, "تعديل الزبون", onClick = {
                state.showCustomerMenu = false
                state.editingCustomer = customer
            })
            SheetAction(Icons.Rounded.Delete, "حذف الزبون", onClick = {
                state.showCustomerMenu = false
                state.deletingCustomer = customer
            }, tint = colors.danger)
        }
    }

    state.actionsForEntry?.let { entry ->
        OverlaySheet(
            title = if (entry.kind == EntryKind.DEBT) "دين" else "دفعة",
            onDismiss = { state.actionsForEntry = null }
        ) {
            Text(
                Money.ltr(Money.display(entry.amount, entry.currency)) + " · " + QDate.format(entry.date),
                style = Type.title,
                color = colors.text
            )
            Spacer(Modifier.height(8.dp))
            SheetAction(Icons.Rounded.Edit, "تعديل", onClick = {
                state.actionsForEntry = null
                state.route = Route.Form(entry.customerId, entry.kind, entry.id)
            })
            SheetAction(Icons.Rounded.Delete, "حذف", onClick = {
                state.actionsForEntry = null
                state.deletingEntry = entry
            }, tint = colors.danger)
        }
    }

    state.deletingEntry?.let { entry ->
        ConfirmSheet(
            title = "حذف الحركة؟",
            body = "سيُحذف هذا السجل من كشف ${customer.name}، ولا يمكن التراجع.",
            confirmLabel = "حذف",
            onConfirm = {
                state.deletingEntry = null
                state.deleteEntry(entry.id)
            },
            onDismiss = { state.deletingEntry = null }
        )
    }

    state.deletingCustomer?.let { doomed ->
        ConfirmSheet(
            title = "حذف الزبون؟",
            body = "ستُحذف كل حركات ${doomed.name} معه، ولا يمكن التراجع.",
            confirmLabel = "حذف",
            onConfirm = {
                state.deletingCustomer = null
                state.deleteCustomer(doomed.id)
            },
            onDismiss = { state.deletingCustomer = null }
        )
    }
}

// --------------------------------------------------------------------------- debt or payment

/**
 * One screen for both a debt and a payment: the amount is the hero, the currency sits under it, the
 * date and the note are one tap away, and the app's own keypad is always open.
 */
@Composable
fun EntryFormScreen(state: QaydState, route: Route.Form) {
    val colors = Qayd.colors
    val customer = state.customer(route.customerId)
    val editing = route.entryId?.let { state.entry(it) }
    var input by remember(route) { mutableStateOf(editing?.let { Money.editText(it.amount) } ?: "") }
    var currency by remember(route) { mutableStateOf(editing?.currency ?: Currency.USD) }
    var date by remember(route) { mutableStateOf(editing?.date ?: QDate.todayIso()) }
    var note by remember(route) { mutableStateOf(editing?.note ?: "") }
    var error by remember(route) { mutableStateOf<String?>(null) }
    val isDebt = route.kind == EntryKind.DEBT

    fun press(key: String) {
        if (key == ".") {
            if (!input.contains('.')) input = if (input.isEmpty()) "0." else "$input."
            return
        }
        val digits = input.count { it.isDigit() }
        val maxDigits = if (currency == Currency.USD) 9 else 12
        if (digits >= maxDigits) return
        val fraction = input.substringAfter('.', "")
        if (input.contains('.') && fraction.length >= 2) return
        input = when {
            input == "0" && key.all { it.isDigit() } -> key.trimStart('0').ifEmpty { "0" }
            input == "0." -> "0.$key"
            else -> input + key
        }
    }

    Column(Modifier.fillMaxSize().testTag("entry-form")) {
        GlassHeader(
            title = if (editing != null) "تعديل" else if (isDebt) "دين جديد" else "دفعة جديدة",
            subtitle = customer?.name,
            onBack = { state.back() },
            showSearch = false,
            showMintDot = false
        )
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(18.dp))
            Text("المبلغ", style = Type.small, color = colors.muted)
            Spacer(Modifier.height(4.dp))
            Text(
                if (input.isEmpty()) "0" else Money.ltr(Money.formatInput(input)),
                style = Type.hero,
                color = if (currency == Currency.USD) colors.mint else colors.sand,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("amount-display")
            )
            if (error != null) {
                Text(error!!, style = Type.small, color = colors.danger)
            }
            Spacer(Modifier.height(14.dp))
            CurrencySwitch(currency) { currency = it }
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
                    .clickable { state.dateSheetOpen = true }
                    .padding(horizontal = 14.dp, vertical = 14.dp)
                    .testTag("date-row"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.CalendarMonth, null, tint = colors.muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text("التاريخ", style = Type.body, color = colors.muted)
                Spacer(Modifier.weight(1f))
                Text(QDate.format(date), style = Type.label, color = colors.text)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("ملاحظة (اختياري)", style = Type.body.copy(lineHeight = 20.sp), color = colors.faint) },
                singleLine = true,
                textStyle = Type.body.copy(lineHeight = 20.sp),
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.mint,
                    unfocusedBorderColor = colors.hairline,
                    focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surface,
                    focusedTextColor = colors.text,
                    unfocusedTextColor = colors.text,
                    cursorColor = colors.mint
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("note-field")
            )
            Spacer(Modifier.height(16.dp))
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 16.dp)
        ) {
            Keypad(onKey = ::press, onBackspace = {
                input = if (input.length <= 1) "" else input.dropLast(1)
            })
            Spacer(Modifier.height(12.dp))
            PillButton(
                text = "حفظ",
                onClick = {
                    val amount = Money.parse(input)
                    if (amount == null || amount <= 0L) {
                        error = "أدخل مبلغاً أكبر من صفر"
                        return@PillButton
                    }
                    val saved = state.saveEntry(
                        customerId = route.customerId,
                        kind = route.kind,
                        amount = amount,
                        currency = currency,
                        date = date,
                        note = note,
                        entryId = route.entryId
                    )
                    if (saved) {
                        state.route = Route.Customer(route.customerId)
                    } else {
                        error = "ما انحفظت الحركة"
                    }
                },
                icon = Icons.Rounded.Check,
                modifier = Modifier.fillMaxWidth(),
                testTag = "save-entry"
            )
        }
    }

    if (state.dateSheetOpen) {
        DatePickerSheet(
            initialIso = date,
            onPick = {
                date = it
                state.dateSheetOpen = false
            },
            onDismiss = { state.dateSheetOpen = false }
        )
    }
}

@Composable
private fun CurrencySwitch(currency: Currency, onChange: (Currency) -> Unit) {
    val colors = Qayd.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surfaceHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        listOf(Currency.USD, Currency.LBP).forEach { option ->
            val selected = currency == option
            Box(
                Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (selected) colors.mint else Color.Transparent)
                    .clickable { onChange(option) }
                    .padding(vertical = 11.dp)
                    .testTag("currency-${option.name}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    option.titleAr,
                    style = Type.label,
                    color = if (selected) colors.mintInk else colors.muted
                )
            }
        }
    }
}

// --------------------------------------------------------------------------- sheets

/** New customer, or the same form filled with his details to change them. */
@Composable
fun CustomerSheet(
    title: String,
    initial: Customer?,
    onSave: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = Qayd.colors
    var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
    var phone by remember(initial) { mutableStateOf(initial?.phone ?: "") }
    var notes by remember(initial) { mutableStateOf(initial?.notes ?: "") }
    var error by remember(initial) { mutableStateOf<String?>(null) }

    OverlaySheet(title = title, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SheetField(name, { name = it; error = null }, "الاسم", "field-name")
            SheetField(phone, { phone = it }, "الهاتف (اختياري)", "field-phone", numeric = true)
            SheetField(notes, { notes = it }, "ملاحظات (اختياري)", "field-notes")
            if (error != null) {
                Text(error!!, style = Type.small, color = colors.danger)
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(
                    text = "حفظ",
                    onClick = {
                        if (name.trim().isEmpty()) error = "اكتب اسم الزبون" else onSave(name, phone, notes)
                    },
                    modifier = Modifier.weight(1f),
                    icon = Icons.Rounded.Check,
                    testTag = "save-customer"
                )
                PillButton("إلغاء", onClick = onDismiss, filled = false, modifier = Modifier.weight(1f))
            }
        }
    }
}


/** One labelled field of a sheet, in the app's own colours. */
@Composable
private fun SheetField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    tag: String,
    numeric: Boolean = false
) {
    val colors = Qayd.colors
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        label = { Text(label, style = Type.small) },
        singleLine = true,
        textStyle = Type.body.copy(lineHeight = 20.sp),
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (numeric) KeyboardType.Phone else KeyboardType.Text
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.mint,
            unfocusedBorderColor = colors.hairline,
            focusedContainerColor = colors.surfaceHigh,
            unfocusedContainerColor = colors.surfaceHigh,
            focusedTextColor = colors.text,
            unfocusedTextColor = colors.text,
            focusedLabelColor = colors.mint,
            unfocusedLabelColor = colors.muted,
            cursorColor = colors.mint
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
    )
}

/** What the file's own menu holds: the look, the two backup paths, the update check. */
@Composable
fun HomeMenuSheet(state: QaydState, onExport: () -> Unit, onImport: () -> Unit) {
    val colors = Qayd.colors
    val scope = rememberCoroutineScope()
    OverlaySheet(title = "قيد", onDismiss = { state.showMenu = false }) {
        Text("المظهر", style = Type.small, color = colors.muted)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.values().forEach { mode ->
                val selected = state.theme == mode
                Box(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (selected) colors.mint else colors.surfaceHigh)
                        .clickable { state.chooseTheme(mode) }
                        .padding(vertical = 11.dp)
                        .testTag("theme-${mode.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when (mode) {
                            ThemeMode.DARK -> "داكن"
                            ThemeMode.OLED -> "أسود"
                            ThemeMode.LIGHT -> "فاتح"
                        },
                        style = Type.label,
                        color = if (selected) colors.mintInk else colors.muted
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Spacer(Modifier.height(6.dp))
        SheetAction(
            Icons.Rounded.Download,
            "تصدير نسخة احتياطية",
            onClick = onExport,
            value = if (state.settings.lastExportAt > 0L) QDate.stamp(state.settings.lastExportAt) else null
        )
        SheetAction(Icons.Rounded.Upload, "استيراد نسخة", onClick = onImport)
        SheetAction(Icons.Rounded.Refresh, "التحقق من التحديث", onClick = {
            scope.launch {
                state.refreshUpdate()
                state.message = if (state.update == null) "أنت على أحدث نسخة" else "يتوفر تحديث ${state.update?.tag}"
            }
        })
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Spacer(Modifier.height(10.dp))
        Text(
            "قيد ${BuildConfig.VERSION_NAME} · كل البيانات على هذا الهاتف",
            style = Type.small,
            color = colors.faint
        )
    }
}
