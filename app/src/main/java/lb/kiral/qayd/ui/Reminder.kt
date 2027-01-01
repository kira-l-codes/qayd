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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import lb.kiral.qayd.Balances
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Money
import lb.kiral.qayd.QDate
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.ReminderStage
import lb.kiral.qayd.Reminders
import lb.kiral.qayd.Share

/**
 * The debts that are worth a word, and the word itself. The stage is chosen from the days late the
 * same way the dashboard chooses it, and the text is the dashboard's own until the shopkeeper writes
 * his; he can change the stage and the words before anything goes out.
 */
@Composable
fun RemindersScreen(state: QaydState) {
    val colors = Qayd.colors
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val today = QDate.todayIso()
    var open by remember { mutableStateOf<Customer?>(null) }

    // Who owes something, longest wait first. A debt with no promise date has no stage to compute,
    // so it waits in the list without one rather than being pushed into a stage it did not reach.
    val owing = remember(state.customers, state.entries, today) {
        state.customers
            .filter { it.disputedAt.isBlank() }
            .map { customer -> customer to Balances.balance(customer.id, state.entries) }
            .filter { (_, balance) -> balance.usd > 0L || balance.lbp > 0L }
            .sortedWith(
                // The longest wait first, the way the dashboard lists them; a debt with no promise
                // date waits at the end rather than pretending to be the oldest.
                compareBy<Pair<Customer, Balances.CustomerBalance>> { it.first.promiseDate.ifBlank { "9999-12-31" } }
                    .thenBy { it.first.name }
            )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("reminders-list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = statusTop + 96.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (owing.isEmpty()) {
            item(key = "empty") {
                EmptyState(title = "ما في ديون", hint = "كل الزبائن مسدّدين")
            }
        }
        items(owing, key = { it.first.id }) { (customer, balance) ->
            val hasPromise = customer.promiseDate.isNotBlank()
            val late = if (hasPromise) Balances.daysLate(customer.promiseDate, today) else 0L
            val stage = Reminders.stageFor(late, hasPromise)
            ReminderRow(
                customer = customer,
                balanceText = Reminders.amountText(balance.usd, balance.lbp),
                stage = stage,
                late = if (hasPromise) late else null,
                onClick = { open = customer }
            )
        }

        // A customer who says he paid is out of the list until the flag is cleared: chasing him
        // while the shop checks is how a regular customer is lost.
        val disputed = state.disputedCustomers
        if (disputed.isNotEmpty()) {
            item(key = "disputed-label") {
                Text("معترضون", style = Type.label, color = colors.clay, modifier = Modifier.padding(top = 10.dp))
            }
            items(disputed, key = { "d-" + it.id }) { customer ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("disputed-" + customer.id),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(customer.name, style = Type.row, color = colors.text)
                        Text(
                            "بيقول إنه دافع · " + QDate.format(customer.disputedAt.take(10)),
                            style = Type.small,
                            color = colors.muted
                        )
                    }
                    if (state.canVoid) {
                        PillButton(
                            "شيل الوسم",
                            onClick = { state.setDisputed(customer.id, false) },
                            filled = false,
                            testTag = "clear-dispute-" + customer.id
                        )
                    }
                }
            }
        }
    }

    GlassHeader(
        title = "تذكير الديون",
        subtitle = if (owing.isEmpty()) "ما في ديون" else remindersCountLabel(owing.size),
        scrolled = scrolled,
        onBack = { state.back() },
        showSearch = false
    )

    val chosen = open
    if (chosen != null) {
        ReminderSheet(state, chosen, today) { open = null }
    }
}

@Composable
private fun ReminderRow(
    customer: Customer,
    balanceText: String,
    stage: ReminderStage,
    late: Long?,
    onClick: () -> Unit
) {
    val colors = Qayd.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag("reminder-" + customer.id),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(customer.name, style = Type.row, color = colors.text)
            Text(
                listOfNotNull(
                    balanceText,
                    late?.let { if (it > 0L) "$it يوم تأخير" else "الاستحقاق اليوم" },
                    if (customer.promiseDate.isBlank()) "بلا وعد" else QDate.format(customer.promiseDate)
                ).joinToString(" · "),
                style = Type.small,
                color = if ((late ?: 0L) > 0L) colors.clay else colors.muted
            )
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.mintSoft)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text(stage.titleAr, style = Type.small, color = colors.mint)
        }
    }
}

/**
 * One customer's reminder: the stage the days point at, the four stages to choose from, and the words
 * that will go out, editable. Nothing is sent until he presses send, and what he sees is what leaves.
 */
@Composable
private fun ReminderSheet(state: QaydState, customer: Customer, today: String, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    val context = LocalContext.current
    val balance = Balances.balance(customer.id, state.entries)
    val hasPromise = customer.promiseDate.isNotBlank()
    val late = if (hasPromise) Balances.daysLate(customer.promiseDate, today) else 0L
    val automatic = Reminders.stageFor(late, hasPromise)

    var stage by remember(customer.id) { mutableStateOf(automatic) }
    var text by remember(customer.id) {
        mutableStateOf(
            Reminders.fill(
                template = state.templateFor(automatic),
                name = customer.name,
                amount = Reminders.amountText(balance.usd, balance.lbp),
                dueDate = if (hasPromise) QDate.format(customer.promiseDate) else "—",
                shopPhone = state.settings.shopPhone
            )
        )
    }
    var changedStage by remember(customer.id) { mutableStateOf(false) }
    var askDispute by remember(customer.id) { mutableStateOf(false) }

    fun wordsFor(chosen: ReminderStage): String = Reminders.fill(
        template = state.templateFor(chosen),
        name = customer.name,
        amount = Reminders.amountText(balance.usd, balance.lbp),
        dueDate = if (hasPromise) QDate.format(customer.promiseDate) else "—",
        shopPhone = state.settings.shopPhone
    )

    OverlaySheet(title = customer.name, onDismiss = onDismiss) {
        Text(
            Reminders.amountText(balance.usd, balance.lbp) +
                if (hasPromise) " · مستحق " + QDate.format(customer.promiseDate) else " · بلا وعد بالدفع",
            style = Type.body,
            color = colors.muted
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in ReminderStage.entries) {
                val chosen = option == stage
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (chosen) colors.mint else colors.surfaceHigh)
                        .border(1.dp, if (chosen) colors.mint else colors.hairline, RoundedCornerShape(12.dp))
                        .clickable {
                            stage = option
                            changedStage = option != automatic
                            text = wordsFor(option)
                        }
                        .padding(vertical = 10.dp)
                        .testTag("stage-" + option.name),
                    contentAlignment = Alignment.Center
                ) {
                    Text(option.titleAr, style = Type.small, color = if (chosen) colors.mintInk else colors.text)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (changedStage) "اخترتها بنفسك. " + stage.hintAr else "تلقائيًا: " + stage.hintAr,
            style = Type.small,
            color = colors.faint
        )
        // What the server knows about this stage for this customer, from any device.
        state.lastReminderAt(customer.id, stage)?.let { sentAt ->
            Text(
                "انذكّر بهذه المرحلة في " + QDate.format(sentAt.take(10)),
                style = Type.small,
                color = colors.clay,
                modifier = Modifier.testTag("already-reminded")
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
                .padding(12.dp)
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = TextStyle(color = colors.text, fontSize = Type.body.fontSize, lineHeight = Type.body.lineHeight),
                cursorBrush = SolidColor(colors.mint),
                modifier = Modifier.fillMaxSize().testTag("reminder-text")
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "احفظ النص لهذه المرحلة",
                style = Type.label,
                color = colors.mint,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { state.saveStageTemplate(stage, text) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("save-stage-template")
            )
            Spacer(Modifier.weight(1f))
            if (state.canVoid) {
                Text(
                    "معترض",
                    style = Type.label,
                    color = colors.clay,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { askDispute = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("mark-disputed")
                )
            }
        }
        Text("بينبعت واتساب، وما بينحفظ شي عندنا قبل ما تدوس إرسال.", style = Type.small, color = colors.faint)
        Spacer(Modifier.height(12.dp))
        if (askDispute) {
            ConfirmSheet(
                title = "الزبون معترض",
                body = "بيوقف كل تذكير له لحد ما تشيل الوسم، لأنو بيقول إنه دافع. رصيده بيضل متل ما هو.",
                confirmLabel = "وقّف التذكير",
                onConfirm = {
                    askDispute = false
                    state.setDisputed(customer.id, true)
                    onDismiss()
                },
                onDismiss = { askDispute = false }
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton(
                text = "إرسال",
                onClick = {
                    // The message goes out first, then the row that says it did: the log is what
                    // stops the same stage being sent twice without knowing it.
                    Share.text(context, text)
                    state.logReminder(customer.id, stage, text)
                    onDismiss()
                },
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Share,
                testTag = "reminder-send"
            )
            PillButton("إلغاء", onClick = onDismiss, filled = false, modifier = Modifier.weight(1f))
        }
    }
}

/** «٣ زبائن» — how many debts are worth a word. */
fun remindersCountLabel(count: Int): String = when (count) {
    0 -> "ما في ديون"
    1 -> "زبون واحد"
    2 -> "زبونان"
    in 3..10 -> "$count زبائن"
    else -> "$count زبون"
}
