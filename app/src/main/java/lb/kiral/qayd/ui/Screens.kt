package lb.kiral.qayd.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CurrencyExchange
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.focus.onFocusChanged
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
import lb.kiral.qayd.EntryOrigin
import lb.kiral.qayd.Ledger
import lb.kiral.qayd.Money
import lb.kiral.qayd.QDate
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.Route
import lb.kiral.qayd.Sound
import lb.kiral.qayd.Tab
import lb.kiral.qayd.update.Updater

// --------------------------------------------------------------------------- the three places

/**
 * The shell of the app: one of the three places at a time, one floating action, and the pill bar the
 * thumb reaches. The overflow in each header still holds the backup, the look and the update check.
 */
@Composable
fun HomeShell(state: QaydState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportName = "qayd-" + QDate.format(QDate.todayIso()).replace('/', '-') + ".json"

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) state.exportTo(context, uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) state.importFrom(context, uri)
    }

    val colors = Qayd.colors
    Box(Modifier.fillMaxSize().imePadding()) {
        AnimatedContent(
            targetState = state.tab,
            transitionSpec = {
                (fadeIn(animationSpec = Motion.enter) + scaleIn(initialScale = 0.99f, animationSpec = Motion.enter)) togetherWith
                    fadeOut(animationSpec = Motion.exit)
            },
            label = "tab"
        ) { tab ->
            when (tab) {
                Tab.HOME -> HomeTab(state)
                Tab.CUSTOMERS -> CustomersTab(state)
                Tab.DEBTS -> DebtsTab(state)
                Tab.REPORTS -> ReportsTab(state)
            }
        }

        // One floating action per place, above the bar so neither covers the other.
        val actionModifier = Modifier
            .align(Alignment.BottomEnd)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 96.dp, end = 16.dp)
        when (state.tab) {
            Tab.REPORTS -> Unit
            Tab.CUSTOMERS -> PillButton(
                text = "زبون جديد",
                onClick = { state.showNewCustomer = true },
                icon = Icons.Rounded.Add,
                modifier = actionModifier,
                testTag = "fab-new-customer"
            )
            else -> PillButton(
                text = "إضافة دين",
                onClick = {
                    state.pickerKind = EntryKind.DEBT
                    state.showCustomerPicker = true
                },
                icon = Icons.Rounded.Add,
                modifier = actionModifier,
                testTag = "fab-add-debt"
            )
        }

        state.syncProblem?.let { problem ->
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(top = 8.dp, start = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.surfaceHigh)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("sync-problem"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(problem, style = Type.small, color = colors.danger)
            }
        }

        QaydNavBar(
            current = state.tab.destination,
            onSelect = { chosen ->
                state.tab = chosen.tab
                state.searchOpen = false
                state.query = ""
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 18.dp)
        )
    }

    if (state.showNewCustomer) {
        CustomerSheet(
            title = "زبون جديد",
            initial = null,
            onSave = { name, phone, notes ->
                if (state.addCustomer(name, phone, notes)) {
                    Sound.confirm(context)
                    state.showNewCustomer = false
                }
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

    if (state.showCustomerPicker) {
        CustomerPickerSheet(
            state = state,
            kind = state.pickerKind,
            onDismiss = { state.showCustomerPicker = false }
        )
    }

    if (state.showFilterPicker) {
        CustomerFilterSheet(state, onDismiss = { state.showFilterPicker = false })
    }

    if (state.showOverdue) {
        OverdueSheet(state, onDismiss = { state.showOverdue = false })
    }

    if (state.showCategories) {
        CategorySheet(state, onDismiss = { state.showCategories = false })
    }

    if (state.showRate) {
        RateSheet(state, onDismiss = { state.showRate = false })
    }

    if (state.showPhone) {
        ShopPhoneSheet(state, onDismiss = { state.showPhone = false })
    }

    if (state.showConflicts) {
        ConflictsSheet(state, onDismiss = { state.showConflicts = false })
    }

    if (state.showServer) {
        ServerSheet(state, onDismiss = { state.showServer = false })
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

    EntrySheets(state)
}

/** The quick search: one tap on the header and he is in the file, typing a name or a number. */
private fun openSearch(state: QaydState) {
    state.tab = Tab.CUSTOMERS
    state.searchOpen = true
}

/** الرئيسية: what the shop is owed, and what happened last. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTab(state: QaydState) {
    val colors = Qayd.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val totals = Balances.totals(state.customers, state.entries)
    val recent = remember(state.entries) {
        state.entries.sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.createdAt }).take(8)
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("home-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 94.dp, bottom = 200.dp),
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
                    onExport = { state.showMenu = true },
                    rateLbpPerUsd = state.settings.rateLbpPerUsd
                )
            }
            val overdue = Balances.overdue(state.customers, state.entries, QDate.todayIso())
            if (!overdue.isEmpty) {
                item(key = "overdue") {
                    OverdueCard(
                        count = overdue.count,
                        usd = overdue.usd,
                        lbp = overdue.lbp,
                        onClick = { state.showOverdue = true }
                    )
                }
            }
            item(key = "recent-label") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("آخر الحركات", style = Type.label, color = colors.muted)
                    Spacer(Modifier.weight(1f))
                    Text("${recent.size}", style = Type.small, color = colors.faint)
                }
            }
            items(recent, key = { it.id }) { entry ->
                EntryRow(
                    entry = entry,
                    onClick = { state.route = Route.Customer(entry.customerId) },
                    onLongPress = { if (!state.isEmployee) state.actionsForEntry = entry },
                    customerName = state.customer(entry.customerId)?.name ?: ""
                )
            }
            if (recent.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "لا حركات بعد",
                        hint = "أضف زبوناً من «الزبائن»، ثم سجّل له ديناً أو دفعة"
                    )
                }
            }
        }

        GlassHeader(
            title = "قيد",
            subtitle = "دفتر ديون المحل",
            scrolled = scrolled,
            onSearchToggle = { openSearch(state) },
            onMenu = { state.showMenu = true },
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }
}

/** الزبائن: the file of names, with the search in its header. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomersTab(state: QaydState) {
    val colors = Qayd.colors
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val visible = remember(state.customers, state.query) {
        if (state.query.isBlank()) {
            state.customers
        } else {
            state.customers.filter {
                it.name.contains(state.query, ignoreCase = true) || it.phone.contains(state.query)
            }
        }
    }

    PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = { state.syncNowInBackground(announce = false) },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("customers-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 94.dp, bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "label") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    // The count is the header's subtitle; repeating it here made it read twice.
                    Text(if (state.query.isBlank()) "الزبائن" else "نتيجة البحث", style = Type.label, color = colors.muted)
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
            title = "الزبائن",
            subtitle = customersLabel(state.customers.size),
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
    }
}

/** الديون: every movement in the shop, with the currency and the customer as filters. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DebtsTab(state: QaydState) {
    val colors = Qayd.colors
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val filtered = remember(state.entries, state.currencyFilter, state.customerFilter) {
        state.entries
            .filter { state.currencyFilter == null || it.currency == state.currencyFilter }
            .filter { state.customerFilter == null || it.customerId == state.customerFilter }
            .sortedWith(compareByDescending<Entry> { it.date }.thenByDescending { it.createdAt })
    }
    val customerName = state.customerFilter?.let { state.customer(it)?.name }

    PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = { state.syncNowInBackground(announce = false) },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("debts-list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 142.dp, bottom = 200.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { entry ->
                EntryRow(
                    entry = entry,
                    onClick = { state.route = Route.Customer(entry.customerId) },
                    onLongPress = { if (!state.isEmployee) state.actionsForEntry = entry },
                    customerName = state.customer(entry.customerId)?.name ?: ""
                )
            }
            if (filtered.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        title = "لا حركات بهذا الفلتر",
                        hint = "غيّر العملة أو الزبون، أو أضف ديناً جديداً"
                    )
                }
            }
        }

        GlassHeader(
            title = "الديون",
            onSearchToggle = { openSearch(state) },
            subtitle = movementsLabel(filtered.size),
            scrolled = scrolled,
            onMenu = { state.showMenu = true },
            modifier = Modifier.align(Alignment.TopCenter),
            bottom = {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip("الكل", state.currencyFilter == null, { state.currencyFilter = null }, testTag = "filter-all")
                    FilterChip("دولار", state.currencyFilter == Currency.USD, { state.currencyFilter = Currency.USD }, testTag = "filter-usd")
                    FilterChip("ليرة", state.currencyFilter == Currency.LBP, { state.currencyFilter = Currency.LBP }, testTag = "filter-lbp")
                    FilterChip(
                        customerName ?: "كل الزبائن",
                        state.customerFilter != null,
                        {
                            if (state.customerFilter != null) {
                                state.customerFilter = null
                            } else {
                                state.pickerKind = EntryKind.DEBT
                                state.showCustomerPicker = false
                                state.showFilterPicker = true
                            }
                        },
                        testTag = "filter-customer"
                    )
                }
            }
        )
    }
}

// --------------------------------------------------------------------------- one customer

/** His card: what he owes in each currency, and every debt and payment in one line of dates. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerScreen(state: QaydState, customerId: String) {
    val colors = Qayd.colors
    val context = LocalContext.current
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

    PullToRefreshBox(
        isRefreshing = state.syncing,
        onRefresh = { state.syncNowInBackground(announce = false) },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .testTag("customer-card"),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = statusTop + 94.dp,
                bottom = 150.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "balances") {
                BalancesCard(balance, rateLbpPerUsd = state.settings.rateLbpPerUsd)
            }
            // Two things he does from the card: send the account, and note the day he was promised.
            item(key = "actions") {
                val today = QDate.todayIso()
                val late = customer.promiseDate.isNotBlank() &&
                    customer.promiseDate < today && (balance.usd > 0L || balance.lbp > 0L)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, RoundedCornerShape(18.dp))
                            .clickable(onClick = ticked { state.route = Route.Statement(customerId) })
                            .padding(horizontal = 14.dp, vertical = 13.dp)
                            .testTag("open-statement"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Share, null, tint = colors.mint, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("كشف حساب", style = Type.label, color = colors.text)
                    }
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, RoundedCornerShape(18.dp))
                            .clickable(onClick = ticked { state.promiseSheetOpen = true })
                            .padding(horizontal = 14.dp, vertical = 13.dp)
                            .testTag("promise-row"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.EventAvailable, null, tint = if (late) colors.clay else colors.muted, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (customer.promiseDate.isBlank()) "وعد الدفع" else QDate.format(customer.promiseDate),
                            style = Type.label,
                            color = if (late) colors.clay else colors.text
                        )
                    }
                }
            }
            // The phone is already the line under his name in the header; this card is only the notes.
            if (customer.notes.isNotBlank()) {
                item(key = "notes") {
                    Text(
                        customer.notes,
                        style = Type.body,
                        color = colors.muted,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
                            .padding(14.dp)
                    )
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
                    onClick = { if (!state.isEmployee) state.actionsForEntry = entry },
                    onLongPress = { if (!state.isEmployee) state.actionsForEntry = entry }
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
            subtitle = customerSubtitle(customer),
            scrolled = scrolled,
            onBack = { state.back() },
            onMenu = { state.showCustomerMenu = true },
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
            if (customer.promiseDate.isNotBlank()) {
                SheetAction(Icons.Rounded.EventAvailable, "مسح الوعد", onClick = {
                    state.showCustomerMenu = false
                    state.setPromise(customerId, "")
                })
            }
            if (!state.isEmployee) {
                SheetAction(Icons.Rounded.Delete, "حذف الزبون", onClick = {
                    state.showCustomerMenu = false
                    state.deletingCustomer = customer
                }, tint = colors.danger)
            }
        }
    }

    if (state.promiseSheetOpen) {
        DatePickerSheet(
            initialIso = customer.promiseDate.ifBlank { QDate.todayIso() },
            onPick = {
                state.setPromise(customerId, it)
                state.promiseSheetOpen = false
            },
            onDismiss = { state.promiseSheetOpen = false }
        )
    }

    EntrySheets(state)

    state.deletingCustomer?.let { doomed ->
        ConfirmSheet(
            title = "حذف الزبون؟",
            body = "ستُحذف كل حركات ${doomed.name} معه، ولا يمكن التراجع.",
            confirmLabel = "حذف",
            onConfirm = {
                state.deletingCustomer = null
                Sound.confirm(context)
                state.deleteCustomer(doomed.id)
            },
            onDismiss = { state.deletingCustomer = null }
        )
    }
}

/** The sheet a movement opens, and the question before it is deleted. Shared by every list. */
@Composable
fun EntrySheets(state: QaydState) {
    val colors = Qayd.colors
    val context = LocalContext.current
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
            state.customer(entry.customerId)?.let { customer ->
                Text(customer.name, style = Type.small, color = colors.faint)
            }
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
            body = "سيُحذف هذا السجل من كشف " + (state.customer(entry.customerId)?.name ?: "الزبون") + "، ولا يمكن التراجع.",
            confirmLabel = "حذف",
            onConfirm = {
                state.deletingEntry = null
                Sound.confirm(context)
                state.deleteEntry(entry.id)
            },
            onDismiss = { state.deletingEntry = null }
        )
    }
}

// --------------------------------------------------------------------------- debt or payment

/**
 * One screen for both a debt and a payment: the amount is the hero, the currency sits under it, the
 * date and the note are one tap away, and the app's own keypad is always open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryFormScreen(state: QaydState, route: Route.Form) {
    val colors = Qayd.colors
    val context = LocalContext.current
    val customer = state.customer(route.customerId)
    val editing = route.entryId?.let { state.entry(it) }
    var input by remember(route) { mutableStateOf(editing?.let { Money.editText(it.amount) } ?: "") }
    var currency by remember(route) { mutableStateOf(editing?.currency ?: Currency.USD) }
    var date by remember(route) { mutableStateOf(editing?.date ?: QDate.todayIso()) }
    var note by remember(route) { mutableStateOf(editing?.note ?: "") }
    var error by remember(route) { mutableStateOf<String?>(null) }
    var noteFocused by remember(route) { mutableStateOf(false) }
    // Nothing is chosen for him: a new debt opens with no category, and he picks when he wants one.
    var category by remember(route) { mutableStateOf(editing?.category ?: "") }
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

    Column(Modifier.fillMaxSize().imePadding().testTag("entry-form")) {
        GlassHeader(
            title = if (editing != null) "تعديل" else if (isDebt) "دين جديد" else "دفعة جديدة",
            subtitle = customer?.name,
            onBack = { state.back() },
            showSearch = false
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
                    .clickable(onClick = ticked { state.dateSheetOpen = true })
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
            if (isDebt && state.settings.categories.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("الفئة", style = Type.small, color = colors.muted)
                Spacer(Modifier.height(6.dp))
                CategoryChips(
                    names = state.settings.categories,
                    selected = category,
                    onSelect = { category = if (category == it) "" else it }
                )
            }
            Spacer(Modifier.height(12.dp))
            QaydField(
                value = note,
                onValueChange = { note = it },
                tag = "note-field",
                placeholder = "ملاحظة (اختياري)",
                modifier = Modifier.onFocusChanged { noteFocused = it.isFocused }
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
            val balance = Balances.balance(route.customerId, state.entries)
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("الرصيد الحالي", style = Type.small, color = colors.faint)
                Spacer(Modifier.weight(1f))
                Text(
                    Money.ltr(Money.display(balance.usd, Currency.USD)),
                    style = Type.amountSmall,
                    color = if (balance.usd != 0L) colors.mint else colors.faint
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    Money.ltr(Money.display(balance.lbp, Currency.LBP)),
                    style = Type.amountSmall,
                    color = if (balance.lbp != 0L) colors.sand else colors.faint
                )
            }
            // While the phone's keyboard is open for the note, the app's keypad steps aside so the
            // field being typed into and the save pill stay in view.
            if (!noteFocused) {
                Keypad(onKey = ::press, onBackspace = {
                    input = if (input.length <= 1) "" else input.dropLast(1)
                })
                Spacer(Modifier.height(12.dp))
            }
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
                        entryId = route.entryId,
                        category = if (isDebt) category else ""
                    )
                    if (saved) {
                        Sound.confirm(context)
                        state.finishEntry(route.customerId, route.origin)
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
                    .clickable(onClick = ticked { onChange(option) })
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

/** Picking whose debt or payment this is, from the lists that cross customers. */
@Composable
fun CustomerPickerSheet(state: QaydState, kind: EntryKind, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    var query by remember { mutableStateOf("") }
    val visible = remember(state.customers, query) {
        if (query.isBlank()) state.customers else state.customers.filter { it.name.contains(query, true) || it.phone.contains(query) }
    }
    OverlaySheet(title = if (kind == EntryKind.DEBT) "زبون الدين" else "زبون الدفعة", onDismiss = onDismiss) {
        QaydField(query, { query = it }, tag = "picker-search", placeholder = "ابحث عن زبون")
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState())
        ) {
            visible.forEach { customer ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = ticked {
                            onDismiss()
                            state.route = Route.Form(
                                customerId = customer.id,
                                kind = kind,
                                origin = if (state.tab == Tab.DEBTS) EntryOrigin.DEBTS else EntryOrigin.HOME
                            )
                        })
                        .padding(horizontal = 10.dp, vertical = 12.dp)
                        .testTag("picker-" + customer.id),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(customer.name, style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text, modifier = Modifier.weight(1f))
                    val balance = Balances.balance(customer.id, state.entries)
                    Text(
                        Money.ltr(Money.display(balance.usd, Currency.USD)),
                        style = Type.amountSmall,
                        color = if (balance.usd != 0L) colors.mint else colors.faint
                    )
                }
            }
            if (visible.isEmpty()) {
                Text("لا زبائن", style = Type.body, color = colors.faint, modifier = Modifier.padding(10.dp))
            }
        }
    }
}

/** Picking which customer the debts list is showing. */
@Composable
fun CustomerFilterSheet(state: QaydState, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    OverlaySheet(title = "الزبون", onDismiss = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 420.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = ticked {
                        state.customerFilter = null
                        onDismiss()
                    })
                    .padding(horizontal = 10.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("كل الزبائن", style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text, modifier = Modifier.weight(1f))
                if (state.customerFilter == null) {
                    Icon(Icons.Rounded.Check, null, tint = colors.mint, modifier = Modifier.size(18.dp))
                }
            }
            state.customers.forEach { customer ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = ticked {
                            state.customerFilter = customer.id
                            onDismiss()
                        })
                        .padding(horizontal = 10.dp, vertical = 12.dp)
                        .testTag("filter-pick-" + customer.id),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(customer.name, style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text, modifier = Modifier.weight(1f))
                    if (state.customerFilter == customer.id) {
                        Icon(Icons.Rounded.Check, null, tint = colors.mint, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/**
 * The line under a customer's name: his phone, and his number in the shop's book. The digits are
 * isolated so they keep their own left-to-right order inside the Arabic line — «رقم الحساب 12» can
 * never come out with the number flipped.
 */
fun customerSubtitle(customer: Customer): String? = listOfNotNull(
    customer.phone.ifBlank { null },
    customer.accountNo.takeIf { it > 0 }?.let { "رقم الحساب " + Money.ltr(it.toString()) }
).joinToString(" · ").ifBlank { null }

/** «٣ تغييرات بانتظار الإرسال» — the queue on screen, so saved and sent never look the same. */
private fun pendingLabel(count: Int): String = when (count) {
    1 -> "تغيير واحد بانتظار الإرسال"
    2 -> "تغييران بانتظار الإرسال"
    else -> "$count تغييرات بانتظار الإرسال"
}

/** What the overflow holds: the look, the two backup paths, the update check. */
@Composable
fun HomeMenuSheet(state: QaydState, onExport: () -> Unit, onImport: () -> Unit) {
    val colors = Qayd.colors
    val scope = rememberCoroutineScope()
    OverlaySheet(title = "قيد", onDismiss = { state.showMenu = false }) {
        // The counter, first: it is what the shop does all day.
        SheetAction(
            Icons.Rounded.PointOfSale,
            "بيع جديد",
            onClick = {
                state.showMenu = false
                state.route = Route.Till
            },
            value = "الفواتير"
        )
        SheetAction(
            Icons.Rounded.NotificationsActive,
            "تذكير الديون",
            onClick = {
                state.showMenu = false
                state.route = Route.Reminders
            },
            value = remindersCountLabel(
                state.customers.count { c ->
                    val b = lb.kiral.qayd.Balances.balance(c.id, state.entries)
                    b.usd > 0L || b.lbp > 0L
                }
            )
        )
        SheetAction(
            Icons.Rounded.ReceiptLong,
            "المبيعات",
            onClick = {
                state.showMenu = false
                state.route = Route.Sales
            },
            value = salesCountLabel(state.sales.size)
        )
        // What the shop sells: the shelf, before anything about the server.
        SheetAction(
            Icons.Rounded.Inventory2,
            "المنتجات",
            onClick = {
                state.showMenu = false
                state.route = Route.Products
            },
            value = productCountLabel(state.products.count { !it.archived })
        )
        // The server link: who is signed in, a sync now, and the way in or out.
        if (state.signedIn) {
            Text(
                "محل ${state.sync.shopName} · ${state.sync.userName}" + if (state.isEmployee) " (موظف)" else "",
                style = Type.small,
                color = colors.muted
            )
            Spacer(Modifier.height(4.dp))
            SheetAction(
                Icons.Rounded.Refresh,
                if (state.syncing) "عم تتزامن…" else "مزامنة الآن",
                // The same call the app makes on its own: the sheet's scope must not own the sync.
                onClick = { state.syncNowInBackground(announce = true) },
                value = if (state.sync.lastSyncAt > 0L) QDate.stamp(state.sync.lastSyncAt) else "أول مزامنة"
            )
            if (state.sync.conflicts.isNotEmpty()) {
                SheetAction(
                    Icons.Rounded.Warning,
                    "تعديلات متعارضة",
                    onClick = {
                        state.showMenu = false
                        state.showConflicts = true
                    },
                    value = conflictsLabel(state.sync.conflicts.size)
                )
            }
            SheetAction(Icons.Rounded.Logout, "تسجيل الخروج", onClick = {
                state.showMenu = false
                scope.launch { state.signOut() }
            })
        } else {
            SheetAction(Icons.Rounded.Lock, "ربط المحل بالسيرفر", onClick = {
                state.showMenu = false
                state.showLogin = true
            })
        }
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Spacer(Modifier.height(6.dp))
        Text("المظهر", style = Type.small, color = colors.muted)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeMode.entries.forEach { mode ->
                val selected = state.theme == mode
                Box(
                    Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (selected) colors.mint else colors.surfaceHigh)
                        .clickable(onClick = ticked { state.chooseTheme(mode) })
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
        if (!state.isEmployee) {
            SheetAction(Icons.Rounded.Category, "فئات الديون", onClick = {
                state.showMenu = false
                state.showCategories = true
            })
            SheetAction(
                Icons.Rounded.Phone,
                "رقم المحل",
                onClick = {
                    state.showMenu = false
                    state.showPhone = true
                },
                value = state.settings.shopPhone.ifBlank { "لم يُحدَّد" }
            )
            SheetAction(
                Icons.Rounded.CurrencyExchange,
                "سعر صرف الدولار",
                onClick = {
                    state.showMenu = false
                    state.showRate = true
                },
                value = if (state.settings.rateLbpPerUsd > 0L) Money.group(state.settings.rateLbpPerUsd.toString()) + " ل.ل" else "لم يُحدَّد"
            )
        }
        SheetAction(
            Icons.Rounded.Cloud,
            "عنوان السيرفر",
            onClick = {
                state.showMenu = false
                state.showServer = true
            },
            value = state.serverUrl.removePrefix("https://")
        )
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
            "قيد ${BuildConfig.VERSION_NAME} · " + if (state.signedIn) {
                "مربوط بمحل ${state.sync.shopName}"
            } else {
                "كل البيانات على هذا الهاتف"
            },
            style = Type.small,
            color = colors.faint
        )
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
    QaydField(
        value = value,
        onValueChange = onValue,
        tag = tag,
        label = label,
        numeric = numeric
    )
}

// --------------------------------------------------------------------------- wording

/** "4 زبائن", "زبونان", "زبون واحد": the count said the way Arabic says it. */
fun customersLabel(count: Int): String = when (count) {
    0 -> "لا زبائن"
    1 -> "زبون واحد"
    2 -> "زبونان"
    in 3..10 -> "$count زبائن"
    else -> "$count زبوناً"
}

fun debtorsLabel(count: Int): String = when (count) {
    0 -> "لا ديون"
    1 -> "مدين واحد"
    2 -> "مدينان"
    in 3..10 -> "$count مدينون"
    else -> "$count مديناً"
}

fun movementsLabel(count: Int): String = when (count) {
    0 -> "لا حركات"
    1 -> "حركة واحدة"
    2 -> "حركتان"
    in 3..10 -> "$count حركات"
    else -> "$count حركة"
}

fun conflictsLabel(count: Int): String = when (count) {
    0 -> "لا تعارض"
    1 -> "واحد"
    2 -> "اثنان"
    in 3..10 -> "$count"
    else -> "$count"
}

private val Tab.destination: NavDestination
    get() = when (this) {
        Tab.HOME -> NavDestination.HOME
        Tab.CUSTOMERS -> NavDestination.CUSTOMERS
        Tab.DEBTS -> NavDestination.DEBTS
        Tab.REPORTS -> NavDestination.REPORTS
    }

private val NavDestination.tab: Tab
    get() = when (this) {
        NavDestination.HOME -> Tab.HOME
        NavDestination.CUSTOMERS -> Tab.CUSTOMERS
        NavDestination.DEBTS -> Tab.DEBTS
        NavDestination.REPORTS -> Tab.REPORTS
    }
