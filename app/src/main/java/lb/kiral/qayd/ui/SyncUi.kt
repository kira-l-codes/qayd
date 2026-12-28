package lb.kiral.qayd.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import lb.kiral.qayd.QaydState

/**
 * The way into the shop's server account: the address, the email and the password. Everything on
 * the phone stays where it is; what it holds is pushed on the first sync, then the two sides pull
 * each other's changes.
 */
@Composable
fun LoginScreen(state: QaydState) {
    val colors = Qayd.colors
    val scope = rememberCoroutineScope()
    var baseUrl by remember { mutableStateOf(state.sync.baseUrl) }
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
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ربط المحل بالسيرفر",
                    style = Type.title,
                    color = colors.text,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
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
            Spacer(Modifier.height(6.dp))
            Text(
                "سجّل بإيميل المحل وكلمة السر. اللي على الهاتف بينرفع أول مرة، وبعدها كل تعديل من أي جهاز بينتزل تلقائياً.",
                style = Type.small,
                color = colors.muted
            )
            Spacer(Modifier.height(18.dp))
            QaydField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                tag = "login-url",
                label = "عنوان السيرفر",
                placeholder = "https://qayd.ispnet.online"
            )
            Spacer(Modifier.height(12.dp))
            QaydField(
                value = email,
                onValueChange = { email = it },
                tag = "login-email",
                label = "الإيميل",
                placeholder = "owner@shop.test"
            )
            Spacer(Modifier.height(12.dp))
            PasswordField(password, { password = it })
            Spacer(Modifier.height(18.dp))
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
                        state.signIn(baseUrl, email, password, deviceName)
                        busy = false
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "login-submit"
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "ما فيك تدخل بلا نت؟ التطبيق بيضل شغال عادي، وتعديلاتك بتنحفظ وبتروح مع أول مزامنة.",
                style = Type.small,
                color = colors.faint
            )
        }
    }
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
