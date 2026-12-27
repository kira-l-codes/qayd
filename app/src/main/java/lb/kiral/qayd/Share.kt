package lb.kiral.qayd

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File

/**
 * Sending a statement out of the phone: WhatsApp first when it is installed, since that is where the
 * shopkeeper sends it, and the usual Android chooser when it is not.
 */
object Share {

    fun text(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        launch(context, intent, "إرسال الكشف")
    }

    fun image(context: Context, bitmap: Bitmap, name: String) {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        // One or two pages go as a PNG; a long statement goes as a high-quality JPEG rather than
        // losing any of its print resolution to a byte budget.
        val heavy = bitmap.width.toLong() * bitmap.height > 6_000_000L
        val file = File(dir, if (heavy) name.substringBeforeLast('.') + ".jpg" else name)
        runCatching {
            file.outputStream().use { out ->
                if (heavy) {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                } else {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
            }
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (heavy) "image/jpeg" else "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launch(context, intent, "إرسال الكشف")
    }

    /** The statement as a PDF, which is what prints and what a bank-style sheet is expected as. */
    fun pdf(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launch(context, intent, "إرسال الكشف")
    }

    private fun launch(context: Context, intent: Intent, title: String) {
        val whatsapp = Intent(intent).setPackage("com.whatsapp")
        val direct = runCatching { whatsapp.resolveActivity(context.packageManager) != null }.getOrDefault(false)
        val chosen = if (direct) whatsapp else Intent.createChooser(intent, title)
        runCatching { context.startActivity(chosen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
