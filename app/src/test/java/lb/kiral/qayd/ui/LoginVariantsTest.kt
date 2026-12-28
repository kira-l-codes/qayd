package lb.kiral.qayd.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import lb.kiral.qayd.QaydApp
import lb.kiral.qayd.QaydState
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
 * The sign-in screen as the app actually opens it, drawn at twice the layout size so the text and
 * the hairlines are rasterised at that resolution: a sharp picture of a real render.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SignInShotTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        val view: View = compose.activity.window.decorView
        val density = compose.activity.resources.displayMetrics.density
        val width = (411 * density).toInt()
        val height = (891 * density).toInt()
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

    @Test
    fun theSignInScreen() {
        val dir = File(System.getProperty("java.io.tmpdir"), "qayd-shot-" + System.nanoTime())
        dir.mkdirs()
        val state = QaydState(Store(dir))
        state.load()
        compose.setContent { QaydApp(state, checkForUpdates = false) }
        shot("63-signin-final")
    }
}
