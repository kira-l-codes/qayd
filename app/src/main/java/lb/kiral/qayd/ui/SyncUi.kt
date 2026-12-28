package lb.kiral.qayd.ui

import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lb.kiral.qayd.Currency
import lb.kiral.qayd.R
import lb.kiral.qayd.Money
import lb.kiral.qayd.data.SyncConflict
import org.json.JSONObject
import lb.kiral.qayd.QaydState

/**
 * The way into the shop's server account: the address, the email and the password. Everything on
 * the phone stays where it is; what it holds is pushed on the first sync, then the two sides pull
 * each other's changes.
 */
@Composable
fun LoginScreen(state: QaydState, dismissible: Boolean = true) {
    val colors = Qayd.colors
    val scope = rememberCoroutineScope()
    val baseUrl = state.serverUrl
    var email by remember { mutableStateOf(state.sync.userEmail) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val deviceName = remember {
        val maker = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        listOf(maker, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Android" }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
            .testTag("login-screen")
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Spacer(Modifier.height(24.dp))
            Wordmark()
            Spacer(Modifier.height(10.dp))
            Box(Modifier.width(44.dp).height(2.dp).background(colors.mint))
            Spacer(Modifier.height(14.dp))
            Text("دفتر ديون المحل", style = Type.small, color = colors.faint)
            Spacer(Modifier.height(48.dp))
            QaydField(
                value = email,
                onValueChange = { email = it },
                tag = "login-email",
                label = "الإيميل"
            )
            Spacer(Modifier.height(16.dp))
            PasswordField(password, { password = it })
            Spacer(Modifier.height(28.dp))
            PillButton(
                text = if (busy) "عم نسجّل الدخول…" else "دخول",
                onClick = {
                    if (busy) return@PillButton
                    if (email.isBlank() || password.isBlank()) {
                        state.message = "اكتب الإيميل وكلمة السر"
                        return@PillButton
                    }
                    busy = true
                    scope.launch {
                        state.signIn(state.serverUrl, email, password, deviceName)
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "login-submit"
            )
            Spacer(Modifier.height(26.dp))
            // Latin script inside an RTL page: isolated, so it stays "made by Kira" and is not
            // reordered by the bidi algorithm.
            Text(
                Money.ltr("made by Kira"),
                style = Type.small,
                color = colors.faint,
                modifier = Modifier.testTag("login-credit")
            )
            Spacer(Modifier.height(24.dp))
        }

        if (dismissible) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .size(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceHigh)
                    .clickable { state.showLogin = false }
                    .testTag("login-close"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Close, null, tint = colors.muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * The wordmark. It is a shape, not a string: the letters are outlined from Cairo Bold into a vector
 * drawable, so no font, width, locale or font-scale setting can reflow it into stacked letters.
 * The mint rule under it is part of the lockup.
 */
@Composable
fun Wordmark(modifier: Modifier = Modifier, height: Dp = 52.dp) {
    Image(
        painter = painterResource(R.drawable.qayd_mark),
        contentDescription = "قيد",
        modifier = modifier
            .height(height)
            .testTag("login-mark")
    )
}

@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit) {
    val colors = Qayd.colors
    Column {
        Text("كلمة السر", style = Type.small, color = colors.muted)
        Spacer(Modifier.height(6.dp))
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
                if (value.isEmpty()) {
                    Text("••••••••", style = Type.body, color = colors.faint, maxLines = 1)
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    textStyle = Type.body.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.mint),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("login-password")
                )
            }
        }
    }
}

/**
 * The edits the server turned down because someone else wrote the same record first: the owner's
 * version is kept here, beside the server's, so nothing he typed is thrown away without him saying so.
 */
@Composable
fun ConflictsSheet(state: QaydState, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    OverlaySheet(title = "تعارض", onDismiss = onDismiss) {
        Text(
            "تعديلات صارت على جهاز تاني قبل ما يوصل تعديلك. السيرفر اعتمد نسخته، ونسختك محفوظة هون.",
            style = Type.small,
            color = colors.muted
        )
        Spacer(Modifier.height(10.dp))
        if (state.sync.conflicts.isEmpty()) {
            Text("ما في تعارض", style = Type.small, color = colors.faint)
        }
        state.sync.conflicts.forEachIndexed { index, conflict ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .testTag("conflict-$index")
            ) {
                Text(conflictTitle(conflict), style = Type.body.copy(fontWeight = FontWeight.Bold), color = colors.text)
                Spacer(Modifier.height(4.dp))
                Text("نسختك: " + conflictBody(conflict.local), style = Type.small, color = colors.muted)
                Text("السيرفر: " + conflictBody(conflict.server), style = Type.small, color = colors.faint)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PillButton(
                        text = "أعد إرسال نسختي",
                        onClick = { state.reapplyConflict(index) },
                        testTag = "conflict-reapply-$index"
                    )
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { state.dismissConflict(index) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("conflict-dismiss-$index")
                    ) {
                        Text("تجاهل", style = Type.small, color = colors.faint)
                    }
                }
            }
            if (index != state.sync.conflicts.lastIndex) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hairline))
            }
        }
    }
}

/** What the row is about, said the way the shop says it. */
private fun conflictTitle(conflict: SyncConflict): String {
    val name = conflict.local?.optString("name").orEmpty().ifBlank { conflict.server?.optString("name").orEmpty() }
    return when (conflict.type) {
        "customer" -> if (name.isBlank()) "زبون" else name
        "entry" -> if (name.isBlank()) "حركة" else "حركة — $name"
        else -> "إعدادات المحل"
    }
}

/** The one line that tells the two versions apart: the name, the categories, or the amount. */
private fun conflictBody(data: JSONObject?): String {
    if (data == null) return "انحذف"
    if (data.has("categories")) {
        val count = data.optJSONArray("categories")?.length() ?: 0
        val rate = if (data.isNull("rate_lbp_per_usd")) "بلا سعر" else data.optString("rate_lbp_per_usd") + " ل.ل"
        return "$count فئة · $rate"
    }
    val name = data.optString("name")
    if (name.isNotBlank()) return name
    val amount = data.optLong("amount", 0L)
    val currency = runCatching { Currency.valueOf(data.optString("currency", "USD")) }.getOrDefault(Currency.USD)
    return if (amount > 0L) Money.display(amount, currency) else "—"
}

/**
 * The shop's server address. Baked into the build so nobody types a URL to get in, and kept here
 * for the shop that runs its own; it is the only place a wrong address can be fixed from.
 */
@Composable
fun ServerSheet(state: QaydState, onDismiss: () -> Unit) {
    val colors = Qayd.colors
    var draft by remember { mutableStateOf(state.serverUrl) }
    OverlaySheet(title = "عنوان السيرفر", onDismiss = onDismiss) {
        Text(
            "العنوان اللي بيتصل فيه التطبيق. غيّره بس إذا كان المحل على سيرفر تاني.",
            style = Type.small,
            color = colors.muted
        )
        Spacer(Modifier.height(12.dp))
        QaydField(
            value = draft,
            onValueChange = { draft = it },
            tag = "server-url",
            label = "العنوان",
            placeholder = "https://qayd.ispnet.online"
        )
        Spacer(Modifier.height(12.dp))
        PillButton(
            text = "حفظ",
            onClick = {
                if (draft.trim().startsWith("https://", ignoreCase = true)) {
                    state.setServerUrl(draft)
                    onDismiss()
                } else {
                    state.message = "لازم عنوان يبدأ بـ https://"
                }
            },
            modifier = Modifier.fillMaxWidth(),
            testTag = "server-save"
        )
    }
}
