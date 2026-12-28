@file:OptIn(ExperimentalFoundationApi::class)

package lb.kiral.qayd.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import lb.kiral.qayd.Balances
import lb.kiral.qayd.Currency
import lb.kiral.qayd.Customer
import lb.kiral.qayd.Entry
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.Ledger
import lb.kiral.qayd.Money
import lb.kiral.qayd.SendState
import lb.kiral.qayd.QDate
import lb.kiral.qayd.Sound
import java.time.LocalDate
import java.time.YearMonth

// --------------------------------------------------------------------------- background

/** The room the app sits in: near-black, with one soft mint light behind the top of the file. */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    val colors = Qayd.colors
    Box(Modifier.fillMaxSize().background(colors.bg)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(colors.glow, Color.Transparent),
                        radius = 900f
                    )
                )
        )
        content()
    }
}

// --------------------------------------------------------------------------- header

/**
 * The glass bar at the top of a screen: the app's name (or the customer's), a search that opens in
 * place, and one overflow. It sits over the list rather than above it, so the file runs on under it
 * and the bar deepens as soon as anything has scrolled beneath.
 */
@Composable
fun GlassHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    scrolled: Boolean = false,
    onBack: (() -> Unit)? = null,
    searchOpen: Boolean = false,
    query: String = "",
    queryPlaceholder: String = "ابحث عن زبون",
    onQueryChange: (String) -> Unit = {},
    onSearchToggle: () -> Unit = {},
    onMenu: (() -> Unit)? = null,
    showSearch: Boolean = true,
    trailing: @Composable (RowScope.() -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null
) {
    val colors = Qayd.colors
    // The band is opaque: a bar you can read the list through is a mess, not glass. What moves is
    // the sheen on it, which lifts once anything has scrolled under it.
    val sheen by animateFloatAsState(
        targetValue = if (scrolled) 0.07f else 0.02f,
        animationSpec = Motion.enter,
        label = "sheen"
    )
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.glass)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = sheen), Color.Transparent)
                )
            )
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(72.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                RoundIconButton(Icons.Rounded.ArrowBack, "رجوع", onBack)
                Spacer(Modifier.width(8.dp))
            }
            if (searchOpen) {
                SearchField(query, queryPlaceholder, onQueryChange, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                RoundIconButton(Icons.Rounded.Close, "إغلاق البحث", onSearchToggle)
            } else {
                Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text(title, style = Type.headline, color = colors.text, maxLines = 1, overflow = TextOverflow.Visible)
                    if (subtitle != null) {
                        Text(
                            subtitle,
                            style = Type.small.copy(lineHeight = 16.sp),
                            color = colors.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Visible
                        )
                    }
                }
                if (trailing != null) {
                    trailing()
                } else {
                    if (showSearch) RoundIconButton(Icons.Rounded.Search, "بحث", onSearchToggle)
                    if (onMenu != null) {
                        Spacer(Modifier.width(4.dp))
                        RoundIconButton(Icons.Rounded.MoreVert, "المزيد", onMenu)
                    }
                }
            }
        }
        if (bottom != null) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp)) {
                bottom()
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        // A soft edge under the band, so it reads as a surface lying over the list and not a cut.
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = if (colors.light) 0.06f else 0.22f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

@Composable
private fun SearchField(query: String, placeholder: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = Qayd.colors
    Row(
        modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(colors.surfaceHigh)
            .border(1.dp, colors.hairline, CircleShape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = colors.faint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(placeholder, style = Type.body, color = colors.faint, maxLines = 1)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = Type.body.copy(color = colors.text),
                cursorBrush = Brush.verticalGradient(listOf(colors.mint, colors.mint)),
                keyboardOptions = KeyboardOptions.Default,
                keyboardActions = KeyboardActions.Default,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("search-field")
            )
        }
    }
}

@Composable
fun RoundIconButton(icon: ImageVector, description: String, onClick: () -> Unit, tint: Color? = null) {
    val colors = Qayd.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(44.dp)
            .pressScale(interaction)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = ticked(onClick)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = tint ?: colors.muted, modifier = Modifier.size(22.dp))
    }
}

// --------------------------------------------------------------------------- pills and buttons

/** The app's action: a floating mint pill, never a bar glued to the bottom of the screen. */
@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    filled: Boolean = true,
    testTag: String? = null
) {
    val colors = Qayd.colors
    val interaction = remember { MutableInteractionSource() }
    val shaped = CircleShape
    Surface(
        modifier = modifier
            .pressScale(interaction)
            .clip(shaped)
            .clickable(interactionSource = interaction, indication = null, onClick = ticked(onClick))
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
        shape = shaped,
        color = if (filled) colors.mint else colors.surfaceHigh,
        contentColor = if (filled) colors.mintInk else colors.text,
        border = if (filled) null else BorderStroke(1.dp, colors.hairline),
        shadowElevation = if (filled) 14.dp else 0.dp
    ) {
        // The pill keeps the size it had: a wrapping pill wraps its content, and a pill that is given
        // the full width centres its label and icon inside it.
        Box(
            Modifier.padding(horizontal = 22.dp, vertical = 15.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) {
                    Icon(icon, null, modifier = Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                }
                Text(text, style = Type.label, fontSize = 15.sp)
            }
        }
    }
}

/** A small tag for a currency, used where the figures have to stay readable. */
@Composable
fun CurrencyTag(currency: Currency, modifier: Modifier = Modifier) {
    val colors = Qayd.colors
    Box(
        modifier
            .clip(CircleShape)
            .background(colors.mintSoft)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            currency.tag,
            style = Type.small,
            color = if (currency == Currency.USD) colors.mint else colors.sand
        )
    }
}

// --------------------------------------------------------------------------- the file

/**
 * The card the shopkeeper reads first: what he is owed, each currency in its own block with its own
 * heading, the count of who owes it beside the title, and one approximate line that adds the two up
 * in both currencies at his own rate. The exact figures stay the truth.
 */
@Composable
fun TotalsCard(
    totals: Balances.Totals,
    lastExportAt: Long,
    onExport: () -> Unit,
    modifier: Modifier = Modifier,
    rateLbpPerUsd: Long = 0L
) {
    val colors = Qayd.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(colors.surfaceHigh, colors.surface)))
            .border(1.dp, colors.hairline, RoundedCornerShape(28.dp))
            .padding(18.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("المجموع الكلي", style = Type.label, color = colors.muted)
            Spacer(Modifier.width(10.dp))
            OwingBadge(totals.owing)
        }
        Spacer(Modifier.height(14.dp))
        CurrencyBlock(Currency.USD) {
            Text(
                Money.ltr(Money.display(totals.usd, Currency.USD)),
                style = Type.hero,
                color = colors.mint,
                maxLines = 1,
                modifier = Modifier.testTag("total-usd")
            )
        }
        Spacer(Modifier.height(10.dp))
        CurrencyBlock(Currency.LBP) {
            Text(
                Money.ltr(Money.format(totals.lbp, Currency.LBP)),
                style = Type.display,
                color = colors.sand,
                maxLines = 1,
                modifier = Modifier.testTag("total-lbp")
            )
        }
        Spacer(Modifier.height(12.dp))
        ApproxLine(usd = totals.usd, lbp = totals.lbp, rateLbpPerUsd = rateLbpPerUsd)
        Spacer(Modifier.height(16.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable(onClick = ticked(onExport))
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Download, null, tint = colors.faint, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (lastExportAt > 0L) "آخر نسخة احتياطية: ${QDate.stamp(lastExportAt)}" else "لم تصدّر نسخة احتياطية بعد",
                style = Type.small,
                color = colors.faint
            )
            Spacer(Modifier.weight(1f))
            Text("تصدير", style = Type.small, color = colors.mint)
        }
    }
}

/** One currency's block: its tag and heading, then its figures, on the card's own surface. */
@Composable
fun CurrencyBlock(
    currency: Currency,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val colors = Qayd.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceHigh)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CurrencyTag(currency)
            Spacer(Modifier.width(6.dp))
            Text(currency.titleAr, style = Type.label, color = colors.muted)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun OwingBadge(count: Int) {
    val colors = Qayd.colors
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (count > 0) colors.mintSoft else colors.surfaceHigh)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            debtorsLabel(count),
            style = Type.small,
            color = if (count > 0) colors.mint else colors.faint
        )
    }
}

/** One line of the file: who, how much in each currency, and when his last debt was written. */
@Composable
fun CustomerRow(
    customer: Customer,
    balance: Balances.CustomerBalance,
    lastDebtDate: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Qayd.colors
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .fillMaxWidth()
            .pressScale(interaction, pressed = 0.985f)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(22.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = ticked(onClick))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(customer.name, style = Type.row, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                if (lastDebtDate != null) "آخر دين ${QDate.format(lastDebtDate)}" else "لا دين بعد",
                style = Type.small,
                color = colors.faint
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                Money.ltr(Money.display(balance.usd, Currency.USD)),
                style = Type.amount,
                color = if (balance.usd != 0L) colors.mint else colors.faint
            )
            Spacer(Modifier.height(2.dp))
            Text(
                Money.ltr(Money.display(balance.lbp, Currency.LBP)),
                style = Type.amountSmall,
                color = if (balance.lbp != 0L) colors.sand else colors.faint
            )
        }
    }
}

@Composable
fun EmptyState(title: String, hint: String, modifier: Modifier = Modifier) {
    val colors = Qayd.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = Type.title, color = colors.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(hint, style = Type.body, color = colors.faint, textAlign = TextAlign.Center)
    }
}

// --------------------------------------------------------------------------- one customer

/**
 * The customer's balances: one block per currency, each with its own heading and its three labelled
 * figures lined up in a row, then one approximate line that adds both currencies up at his rate. The
 * exact figures are the truth; the line is marked approximate and only appears when a rate is set.
 */
@Composable
fun BalancesCard(
    balance: Balances.CustomerBalance,
    modifier: Modifier = Modifier,
    rateLbpPerUsd: Long = 0L
) {
    val colors = Qayd.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(24.dp))
            .padding(12.dp)
    ) {
        CurrencyBlock(Currency.USD, Modifier.testTag("balance-usd")) {
            BalanceFigure("عليه", Money.format(balance.usdDebts, Currency.USD), colors.text, false, Modifier.weight(1f))
            BalanceFigure("دفع", Money.format(balance.usdPayments, Currency.USD), colors.mint, false, Modifier.weight(1f))
            BalanceFigure(
                "الباقي",
                Money.format(balance.usd, Currency.USD),
                if (balance.usd < 0) colors.danger else colors.mint,
                true,
                Modifier.weight(1.2f)
            )
        }
        Spacer(Modifier.height(10.dp))
        CurrencyBlock(Currency.LBP, Modifier.testTag("balance-lbp")) {
            BalanceFigure("عليه", Money.format(balance.lbpDebts, Currency.LBP), colors.text, false, Modifier.weight(1f))
            BalanceFigure("دفع", Money.format(balance.lbpPayments, Currency.LBP), colors.mint, false, Modifier.weight(1f))
            BalanceFigure(
                "الباقي",
                Money.format(balance.lbp, Currency.LBP),
                if (balance.lbp < 0) colors.danger else colors.mint,
                true,
                Modifier.weight(1.2f)
            )
        }
        Spacer(Modifier.height(10.dp))
        ApproxLine(
            usd = balance.usd,
            lbp = balance.lbp,
            rateLbpPerUsd = rateLbpPerUsd,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

/** One labelled figure of a currency: the label above, the number under it. */
@Composable
private fun BalanceFigure(
    label: String,
    value: String,
    color: Color,
    emphasis: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = Qayd.colors
    Column(modifier) {
        Text(label, style = Type.small, color = colors.faint)
        Spacer(Modifier.height(2.dp))
        Text(
            Money.ltr(value),
            style = if (emphasis) Type.row.copy(fontSize = 20.sp, lineHeight = 26.sp) else Type.amountSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** "دين · أجهزة", or «دفعة · —» when the movement carries no category. */
fun kindLine(entry: Entry): String {
    val kind = if (entry.kind == EntryKind.DEBT) "دين" else "دفعة"
    return kind + " · " + entry.category.ifBlank { "—" }
}

/**
 * A debt or a payment in the customer's one timeline. The row itself stays neutral: only the figure
 * and the arrow carry the direction, a debt in clay and a payment in mint, and the + and − stay so the
 * direction never rests on colour alone.
 */
@Composable
fun EntryRow(
    entry: Entry,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    customerName: String? = null,
    sendState: SendState? = null
) {
    val colors = Qayd.colors
    val isPayment = entry.kind == EntryKind.PAYMENT
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surface)
            .border(1.dp, colors.hairline, RoundedCornerShape(20.dp))
            .combinedClickable(onClick = ticked(onClick), onLongClick = onLongPress)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.surfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (isPayment) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                null,
                tint = if (isPayment) colors.mint else colors.clay,
                modifier = Modifier.size(17.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                customerName ?: entry.note.ifBlank { if (isPayment) "دفعة" else "دين" },
                style = Type.body.copy(fontWeight = FontWeight.Bold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            val meta = if (customerName == null) {
                kindLine(entry) + " · " + QDate.format(entry.date)
            } else {
                listOfNotNull(
                    if (isPayment) "دفعة" else "دين",
                    entry.category.ifBlank { null },
                    entry.note.ifBlank { null },
                    QDate.format(entry.date)
                ).joinToString(" · ")
            }
            val stateColour = when (sendState) {
                SendState.SENT -> colors.faint
                SendState.ON_PHONE -> colors.muted
                SendState.FAILED -> colors.danger
                null -> colors.faint
            }
            Text(
                if (sendState == null) {
                    AnnotatedString(meta)
                } else {
                    buildAnnotatedString {
                        append(meta)
                        append(" · ")
                        withStyle(SpanStyle(color = stateColour)) { append(sendState.label) }
                    }
                },
                style = Type.small,
                color = colors.faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            Money.ltr((if (isPayment) "−" else "+") + Money.display(entry.amount, entry.currency)),
            style = Type.amount,
            color = if (isPayment) colors.mint else colors.clay
        )
    }
}

// --------------------------------------------------------------------------- keypad

/**
 * The app's own number pad, always open under the amount: no phone keyboard for money, and a 00 key
 * because the lira is counted in hundreds of thousands.
 */
@Composable
fun Keypad(onKey: (String) -> Unit, onBackspace: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Qayd.colors
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "00")
    )
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { key ->
                        KeypadKey(key, Modifier.weight(1f)) { onKey(key) }
                    }
                }
            }
        }
        Column(Modifier.width(64.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(248.dp)
                    .pressScale(interaction)
                    .clip(RoundedCornerShape(20.dp))
                    .background(colors.surfaceHigh)
                    .clickable(interactionSource = interaction, indication = null, onClick = ticked(onBackspace))
                    .testTag("keypad-backspace"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Backspace, "حذف", tint = colors.muted, modifier = Modifier.size(22.dp))
            }
        }
    }
    }
}

@Composable
private fun KeypadKey(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = Qayd.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .height(56.dp)
            .pressScale(interaction)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.surfaceHigh)
            .clickable(interactionSource = interaction, indication = null, onClick = ticked(onClick))
            .testTag("key-$label"),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = Type.keypad, color = colors.text)
    }
}

// --------------------------------------------------------------------------- overlays


/**
 * A field in the app's own shape: a label above, a rounded box under it, and the placeholder inside
 * the box. No Material outline, so the text sits in the box the same way everywhere.
 */
@Composable
fun QaydField(
    value: String,
    onValueChange: (String) -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    numeric: Boolean = false
) {
    val colors = Qayd.colors
    Column(modifier) {
        if (label != null) {
            Text(label, style = Type.small, color = colors.muted)
            Spacer(Modifier.height(6.dp))
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .border(1.dp, colors.hairline, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && placeholder.isNotEmpty()) {
                    // Visible, not clipped: the font's parentheses reach below its line box.
                    Text(
                        placeholder,
                        style = Type.body.copy(lineHeight = 26.sp),
                        color = colors.faint,
                        maxLines = 1,
                        overflow = TextOverflow.Visible
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = Type.body.copy(color = colors.text),
                    cursorBrush = Brush.verticalGradient(listOf(colors.mint, colors.mint)),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (numeric) KeyboardType.Phone else KeyboardType.Text
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(tag)
                )
            }
        }
    }
}

/**
 * A sheet that rises from the bottom edge over a dimmed screen. It stands above the keyboard when one
 * is open, and scrolls inside whatever height is left, so the field being typed into is never under
 * the keys.
 */
@Composable
fun OverlaySheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val colors = Qayd.colors
    val swallow = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (colors.light) 0.35f else 0.6f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ticked(onDismiss)
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.BottomCenter) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(colors.surface)
                    .clickable(interactionSource = swallow, indication = null) {}
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
                    .padding(bottom = 12.dp)
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.hairline)
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = Type.title, color = colors.text)
                    Spacer(Modifier.weight(1f))
                    RoundIconButton(Icons.Rounded.Close, "إغلاق", onDismiss)
                }
                Spacer(Modifier.height(6.dp))
                content()
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/**
 * The tick is always on: silent mode is the only thing that silences it, and there is no switch in
 * the app for it.
 */
val LocalSoundOn = androidx.compose.runtime.staticCompositionLocalOf { true }

/** The click the app makes: the same handler everywhere, with the tick when it is on. */
@Composable
fun ticked(onClick: () -> Unit): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val on = LocalSoundOn.current
    return {
        if (on) Sound.tick(context)
        onClick()
    }
}

/** A plain row of an overlay: an icon, a label, and an optional trailing value. */
@Composable
fun SheetAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    value: String? = null,
    tint: Color? = null,
    modifier: Modifier = Modifier
) {
    val colors = Qayd.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = ticked(onClick))
            .padding(horizontal = 10.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint ?: colors.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = Type.body, color = tint ?: colors.text, modifier = Modifier.weight(1f))
        if (value != null) {
            Text(value, style = Type.small, color = colors.faint)
        }
    }
}

/** Yes or no, in the app's own shape, for the two things that cannot be undone. */
@Composable
fun ConfirmSheet(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = Qayd.colors
    OverlaySheet(title = title, onDismiss = onDismiss) {
        Text(body, style = Type.body, color = colors.muted)
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillButton("إلغاء", onClick = onDismiss, modifier = Modifier.weight(1f), filled = false)
            DangerPillButton(confirmLabel, onClick = onConfirm, modifier = Modifier.weight(1f))
        }
    }
}

/** A short line at the top of the screen that says what just happened, then goes away. */
@Composable
fun ToastLine(message: String?, onGone: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Qayd.colors
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(animationSpec = Motion.enter) + expandVertically(animationSpec = tween<IntSize>(220)),
        exit = fadeOut(animationSpec = Motion.exit) + shrinkVertically(animationSpec = tween<IntSize>(160)),
        modifier = modifier
    ) {
        if (message != null) {
            LaunchedEffect(message) {
                delay(2600)
                onGone()
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(colors.surfaceHigh)
                    .border(1.dp, colors.hairline, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("toast"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Check, null, tint = colors.mint, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(message, style = Type.label, color = colors.text)
            }
        }
    }
}

// --------------------------------------------------------------------------- date picker

/**
 * The date, picked from the app's own calendar. Numbers only, one tap to choose, no confirm button:
 * the shopkeeper never has to remember a month's name.
 */
@Composable
fun DatePickerSheet(
    initialIso: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = Qayd.colors
    val initial = QDate.parse(initialIso) ?: LocalDate.now()
    var year by remember { mutableIntStateOf(initial.year) }
    var month by remember { mutableIntStateOf(initial.monthValue) }
    val selected = QDate.parse(initialIso)
    val today = LocalDate.now()

    OverlaySheet(title = "التاريخ", onDismiss = onDismiss) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            RoundIconButton(Icons.Rounded.KeyboardArrowRight, "الشهر السابق", {
                if (month == 1) {
                    month = 12
                    year -= 1
                } else {
                    month -= 1
                }
            })
            Text(
                "${month.toString().padStart(2, '0')}/$year",
                style = Type.title,
                color = colors.text,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .testTag("calendar-month")
            )
            RoundIconButton(Icons.Rounded.KeyboardArrowLeft, "الشهر التالي", {
                if (month == 12) {
                    month = 1
                    year += 1
                } else {
                    month += 1
                }
            })
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("ح", "ن", "ث", "ر", "خ", "ج", "س").forEach { day ->
                Text(
                    day,
                    style = Type.small,
                    color = colors.faint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        val firstDay = LocalDate.of(year, month, 1)
        val leading = firstDay.dayOfWeek.value % 7
        val length = YearMonth.of(year, month).lengthOfMonth()
        val cells = ArrayList<Int?>()
        repeat(leading) { cells.add(null) }
        for (day in 1..length) cells.add(day)
        while (cells.size % 7 != 0) cells.add(null)

        var index = 0
        while (index < cells.size) {
            Row(Modifier.fillMaxWidth()) {
                for (column in 0 until 7) {
                    val day = cells.getOrNull(index)
                    index++
                    Box(Modifier.weight(1f).height(42.dp), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val iso = QDate.iso(year, month, day)
                            val isSelected = selected != null &&
                                selected.year == year && selected.monthValue == month && selected.dayOfMonth == day
                            val isToday = today.year == year && today.monthValue == month && today.dayOfMonth == day
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            isSelected -> colors.mint
                                            isToday -> colors.mintSoft
                                            else -> Color.Transparent
                                        }
                                    )
                                    .clickable { onPick(iso) }
                                    .testTag("day-$day"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    day.toString(),
                                    style = Type.body.copy(fontWeight = FontWeight.Bold),
                                    color = if (isSelected) colors.mintInk else colors.text
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            PillButton("اليوم", onClick = { onPick(today.toString()) }, filled = false)
        }
    }
}

// --------------------------------------------------------------------------- update

/** The one card that offers a newer build of the app itself. */
@Composable
fun UpdateCard(
    version: String,
    progress: Float?,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Qayd.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.mintSoft)
            .border(1.dp, colors.mint.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("يتوفر تحديث $version", style = Type.title, color = colors.text)
                Spacer(Modifier.height(2.dp))
                Text(
                    if (progress != null) "جارٍ التحميل ${(progress * 100).toInt()}%" else "نسخة أحدث من قيد",
                    style = Type.small,
                    color = colors.muted
                )
            }
            PillButton(
                text = if (progress != null) "…" else "تحديث",
                onClick = onInstall,
                testTag = "update-install"
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(CircleShape)
                .clickable(onClick = ticked(onDismiss))
                .padding(vertical = 6.dp)
        ) {
            Text("لاحقاً", style = Type.small, color = colors.muted)
        }
    }
}

/** The same pill, in the colour that means it cannot be undone. */
@Composable
fun DangerPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Qayd.colors
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .pressScale(interaction)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = ticked(onClick)),
        shape = CircleShape,
        color = colors.danger,
        contentColor = Color.White
    ) {
        Box(
            Modifier.padding(horizontal = 20.dp, vertical = 15.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text, style = Type.label, fontSize = 15.sp)
        }
    }
}


// --------------------------------------------------------------------------- the floating bar

/** One destination of the floating bar: where it goes, what it is called, what it looks like. */
enum class NavDestination(val label: String, val icon: ImageVector) {
    HOME("الرئيسية", Icons.Rounded.Home),
    CUSTOMERS("الزبائن", Icons.Rounded.People),
    DEBTS("الديون", Icons.Rounded.ReceiptLong),
    REPORTS("التقارير", Icons.Rounded.Insights)
}

/**
 * The bar the thumb reaches: a floating pill with the three places in it, the open one wearing the
 * mint. It floats over the list instead of sitting on the edge of the screen, so the last row is
 * always reachable by scrolling a little.
 */
@Composable
fun QaydNavBar(current: NavDestination, onSelect: (NavDestination) -> Unit, modifier: Modifier = Modifier) {
    val colors = Qayd.colors
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = colors.surfaceHigh,
        border = BorderStroke(1.dp, colors.hairline),
        shadowElevation = 18.dp
    ) {
        Row(
            Modifier.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            NavDestination.entries.forEach { destination ->
                val selected = destination == current
                val interaction = remember { MutableInteractionSource() }
                Row(
                    Modifier
                        .pressScale(interaction, pressed = 0.94f)
                        .clip(CircleShape)
                        .background(if (selected) colors.mint else Color.Transparent)
                        .clickable(interactionSource = interaction, indication = null, onClick = ticked { onSelect(destination) })
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .testTag("nav-" + destination.name.lowercase()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        destination.icon,
                        destination.label,
                        tint = if (selected) colors.mintInk else colors.muted,
                        modifier = Modifier.size(20.dp)
                    )
                    AnimatedVisibility(
                        visible = selected,
                        enter = expandHorizontally(animationSpec = tween<IntSize>(220)) + fadeIn(animationSpec = Motion.enter),
                        exit = shrinkHorizontally(animationSpec = tween<IntSize>(160)) + fadeOut(animationSpec = Motion.exit)
                    ) {
                        Row {
                            Spacer(Modifier.width(7.dp))
                            Text(
                                destination.label,
                                style = Type.label,
                                color = colors.mintInk,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A chip that says what the list is showing, and takes one tap to change it. */
@Composable
fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null
) {
    val colors = Qayd.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressScale(interaction, pressed = 0.95f)
            .clip(CircleShape)
            .background(if (selected) colors.mintSoft else colors.surface)
            .border(1.dp, if (selected) colors.mint.copy(alpha = 0.45f) else colors.hairline, CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = ticked(onClick))
            .padding(horizontal = 14.dp, vertical = 9.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    ) {
        Text(
            label,
            style = Type.small,
            color = if (selected) colors.mint else colors.muted,
            maxLines = 1
        )
    }
}

/** The list's own spacing, so every screen breathes the same way. */
val ScreenPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 132.dp)

/** The categories a debt can take, as pills; the chosen one wears the mint. */
@Composable
fun CategoryChips(
    names: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Qayd.colors
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (name in names) {
            val chosen = name == selected
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(if (chosen) colors.mint else colors.surfaceHigh)
                    .border(1.dp, if (chosen) Color.Transparent else colors.hairline, CircleShape)
                    .clickable(onClick = ticked { onSelect(name) })
                    .padding(horizontal = 14.dp, vertical = 9.dp)
                    .testTag("category-" + name),
                contentAlignment = Alignment.Center
            ) {
                Text(name, style = Type.label, color = if (chosen) colors.mintInk else colors.muted)
            }
        }
    }
}

/** The money that was promised for a day and did not come, on the home page where he sees it. */
@Composable
fun OverdueCard(
    count: Int,
    usd: Long,
    lbp: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Qayd.colors
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(colors.surface)
            .border(1.dp, colors.clay.copy(alpha = 0.38f), RoundedCornerShape(24.dp))
            .clickable(onClick = ticked(onClick))
            .padding(16.dp)
            .testTag("overdue-card")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.EventBusy, null, tint = colors.clay, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("وعود متأخرة", style = Type.label, color = colors.clay)
            Spacer(Modifier.weight(1f))
            Text(customersLabel(count), style = Type.small, color = colors.faint)
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.KeyboardArrowLeft, null, tint = colors.faint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(Money.ltr(Money.display(usd, Currency.USD)), style = Type.row, color = colors.text)
            Spacer(Modifier.width(12.dp))
            Text(Money.ltr(Money.display(lbp, Currency.LBP)), style = Type.amountSmall, color = colors.sand)
        }
    }
}

/**
 * The two balances added up at his own rate: one quiet line, marked approximate, carrying the total
 * in both currencies. It never replaces the exact figures, and with no rate set it is not there.
 */
@Composable
fun ApproxLine(
    usd: Long,
    lbp: Long,
    rateLbpPerUsd: Long,
    modifier: Modifier = Modifier
) {
    val colors = Qayd.colors
    val inDollars = Money.approximateUsd(usd, lbp, rateLbpPerUsd) ?: return
    val inLira = Money.approximateLbp(usd, lbp, rateLbpPerUsd) ?: return
    Row(
        modifier.fillMaxWidth().testTag("approx-total"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("≈ المجموع", style = Type.small, color = colors.muted)
        Spacer(Modifier.weight(1f))
        Text(
            Money.ltr(Money.display((inDollars / Money.SCALE) * Money.SCALE, Currency.USD)),
            style = Type.amountSmall,
            color = colors.mint
        )
        Spacer(Modifier.width(10.dp))
        Text(
            Money.ltr(Money.display(inLira, Currency.LBP)),
            style = Type.small,
            color = colors.sand
        )
    }
}