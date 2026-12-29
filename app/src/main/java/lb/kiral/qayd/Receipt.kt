package lb.kiral.qayd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import java.io.File

/**
 * A receipt as a page he can send. Drawn from the sale's own lines, never from the shelf, so a
 * receipt shared months later still shows what was rung up that day at that price.
 */
object ReceiptPdf {

    private const val RENDER_W = 1240
    private const val M = 64f

    private const val NAVY = 0xFF16233A.toInt()
    private const val INK = 0xFF1B2733.toInt()
    private const val MUTED = 0xFF5D6B7A.toInt()
    private const val FAINT = 0xFF8D9AA8.toInt()
    private const val BORDER = 0xFFE3E9F0.toInt()
    private const val SLATE = 0xFFF2F6FB.toInt()
    private const val GREEN = 0xFF1E8449.toInt()
    private const val RED = 0xFFC0392B.toInt()
    private const val PAGE = 0xFFFFFFFF.toInt()

    /** The receipt as a real PDF in the app's cache folder, ready to share. */
    fun file(context: Context, sale: Sale, customer: Customer?): File {
        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val target = File(dir, "qayd-receipt-${sale.id.take(8)}.pdf")
        return Pdf.write(pages(context, sale, customer), target)
    }

    fun pages(context: Context, sale: Sale, customer: Customer?): List<Bitmap> =
        listOf(draw(context, sale, customer))

    private fun draw(context: Context, sale: Sale, customer: Customer?): Bitmap {
        val regular = ResourcesCompat.getFont(context, R.font.cairo) ?: Typeface.SANS_SERIF
        val bold = ResourcesCompat.getFont(context, R.font.cairo_bold) ?: Typeface.DEFAULT_BOLD

        val lineHeight = 62f
        val height = (M + 150f + 90f + sale.items.size * lineHeight + 300f + 140f).toInt()
        val bitmap = Bitmap.createBitmap(RENDER_W, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(PAGE)

        val right = RENDER_W - M
        val left = M
        var y = M + 40f

        fun text(value: String, x: Float, baseline: Float, paint: Paint) = canvas.drawText(value, x, baseline, paint)
        fun paint(typeface: Typeface, size: Float, colour: Int, align: Paint.Align = Paint.Align.RIGHT): Paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = size
                this.color = colour
                textAlign = align
            }

        // Head: the shop, then what the receipt is.
        text(if (sale.status == SaleStatus.VOIDED) "فاتورة ملغاة" else "فاتورة بيع", right, y, paint(bold, 52f, NAVY))
        y += 44f
        text(QDate.format(sale.date) + " · " + sale.kind.titleAr, right, y, paint(regular, 30f, MUTED))
        y += 46f
        text(customer?.name ?: "زبون نقدي", right, y, paint(bold, 34f, INK))
        y += 26f

        canvas.drawRect(left, y, right, y + 2f, Paint().apply { color = BORDER })
        y += 56f

        // The lines, each with its price and its quantity.
        for (item in sale.items) {
            text(item.name.take(48), right, y, paint(bold, 32f, INK))
            text(item.quantity.toString() + " × " + Money.display(item.unitPrice, sale.currency), left, y, paint(regular, 28f, MUTED, Paint.Align.LEFT))
            y += 44f
            text(Money.display(item.unitPrice * item.quantity, sale.currency), right, y, paint(regular, 30f, MUTED))
            y += 22f
        }

        y += 12f
        canvas.drawRect(left, y, right, y + 2f, Paint().apply { color = BORDER })
        y += 52f

        fun totalLine(label: String, value: String, strong: Boolean, colour: Int) {
            text(label, right, y, paint(if (strong) bold else regular, if (strong) 34f else 30f, if (strong) INK else MUTED))
            text(value, left, y, paint(if (strong) bold else regular, if (strong) 34f else 30f, colour, Paint.Align.LEFT))
            y += if (strong) 56f else 44f
        }
        totalLine("المجموع", Money.display(sale.subtotal, sale.currency), false, INK)
        if (sale.discount > 0L) totalLine("الخصم", "− " + Money.display(sale.discount, sale.currency), false, INK)
        totalLine("الإجمالي", Money.display(sale.total, sale.currency), true, if (sale.status == SaleStatus.VOIDED) FAINT else GREEN)
        val method = sale.payments.firstOrNull()?.method
        totalLine(
            "طريقة الدفع",
            if (sale.kind == SaleKind.CREDIT) "دين على الزبون" else (method ?: PaymentMethod.CASH).titleAr,
            false,
            INK
        )
        if (sale.status == SaleStatus.VOIDED) {
            totalLine("الحالة", "ملغاة", false, RED)
        }

        // Foot: the receipt's own number, short enough to read out loud, and the app's mark.
        y += 18f
        text("رقم الفاتورة " + sale.id.take(8).uppercase(), right, y, paint(regular, 24f, FAINT))
        y += 40f
        text("قيد", right, y, paint(bold, 28f, NAVY))
        text("made by Kira", left, y, paint(regular, 24f, FAINT, Paint.Align.LEFT))

        return bitmap
    }
}
