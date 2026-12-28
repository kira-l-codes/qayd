package lb.kiral.qayd.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import lb.kiral.qayd.QaydApp
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.R
import lb.kiral.qayd.data.Store
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The sign-in screen and the logo as the app draws them, at twice the layout size so the shapes are
 * rasterised at that resolution: sharp pictures of real renders.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SignInShotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String, widthDp: Int = 411, heightDp: Int = 891) {
        compose.waitForIdle()
        val view: View = compose.activity.window.decorView
        val density = compose.activity.resources.displayMetrics.density
        val width = (widthDp * density).toInt()
        val height = (heightDp * density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        val scale = 2f
        val bitmap = Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        compose.runOnUiThread {
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            view.draw(canvas)
        }
        val file = File("build/screenshots/$name.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("screenshot $name is empty", file.length() > 1024)
    }

    private fun freshState(): QaydState {
        val dir = File(System.getProperty("java.io.tmpdir"), "qayd-shot-" + System.nanoTime())
        dir.mkdirs()
        val state = QaydState(Store(dir))
        state.load()
        return state
    }

    @Test
    fun theSignInScreen() {
        val state = freshState()
        compose.setContent { QaydApp(state, checkForUpdates = false) }
        shot("63-signin-final")
    }

    @Test
    @Config(qualifiers = "w360dp-h780dp-xxhdpi")
    fun theSignInScreenAt360() {
        val state = freshState()
        compose.setContent { QaydApp(state, checkForUpdates = false) }
        shot("64-signin-360", widthDp = 360, heightDp = 780)
    }

    @Test
    fun theLockupAlone() {
        compose.setContent {
            QaydTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(Qayd.colors.bg)) {
                    Column(
                        Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Wordmark(height = 96.dp)
                        Spacer(Modifier.height(18.dp))
                        Box(Modifier.width(72.dp).height(3.dp).background(Qayd.colors.mint))
                    }
                }
            }
        }
        shot("65-lockup", widthDp = 411, heightDp = 411)
    }

    @Test
    fun theMonogramAlone() {
        compose.setContent {
            QaydTheme(ThemeMode.DARK) {
                Box(Modifier.fillMaxSize().background(Qayd.colors.bg)) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Image(
                            painter = painterResource(R.drawable.qayd_monogram),
                            contentDescription = "قيد",
                            modifier = Modifier.size(160.dp)
                        )
                    }
                }
            }
        }
        shot("66-monogram", widthDp = 411, heightDp = 411)
    }
}
