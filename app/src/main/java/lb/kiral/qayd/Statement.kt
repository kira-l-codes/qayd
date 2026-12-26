package lb.kiral.qayd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat

/**
 * The account a customer is shown when there is an argument: every debt and every payment with its
 * date, and what is left in each currency. It leaves the phone as WhatsApp text, or as one clean
 * picture drawn here so the shared image carries no phone chrome around it.
 */
object Statement {

    /** The statement as WhatsApp text; *stars* are WhatsApp's own bold. */
    fun text(customer: Customer, entries: List<Entry>, today: String): String {
        val balance = Balances.balance(customer.id, entries)
        val lines = ArrayList<String>()
        lines += "*قيد — دفتر ديون المحل*"
        lines += "كشف حساب: ${customer.name}"
        if (customer.phone.isNotBlank()) lines += customer.phone
        lines += "التاريخ: ${QDate.format(today)}"
        lines += ""
        val timeline = Balances.timeline(customer.id, entries).reversed()
        if (timeline.isEmpty()) {
            lines += "لا حركات بعد."
        } else {
            for (entry in timeline) {
                val parts = ArrayList<String>()
                parts += QDate.format(entry.date)
                parts += if (entry.kind == EntryKind.DEBT) "دين" else "دفعة"
                parts += Money.display(entry.amount, entry.currency)
                if (entry.category.isNotBlank()) parts += entry.category
                if (entry.note.isNotBlank()) parts += entry.note
                lines += "• " + parts.joinToString(" · ")
            }
        }
        lines += ""
        lines += "عليه: " + both(balance.usdDebts, balance.lbpDebts)
        lines += "دفع: " + both(balance.usdPayments, balance.lbpPayments)
        lines += "*الباقي: " + both(balance.usd, balance.lbp) + "*"
        return lines.joinToString("\n")
    }

    /** Both currencies on one line, never added together. */
    fun both(usd: Long, lbp: Long): String =
        Money.display(usd, Currency.USD) + "  ·  " + Money.display(lbp, Currency.LBP)

    // ------------------------------------------------------------------ the picture

    private const val W = 1080
    private const val PAD = 64f
    private const val ROW = 78f

    private const val INK = 0xFF0A1512.toInt()
    private const val MUTED = 0xFF5A6B65.toInt()
    private const val FAINT = 0xFF8B9A94.toInt()
    private const val MINT = 0xFF0FA96F.toInt()
    private const val CLAY = 0xFFA85C43.toInt()
    private const val HAIR = 0xFFE6EAE8.toInt()
    private const val PAGE = 0xFFFFFFFF.toInt()
    private const val MINT_SOFT = 0xFFE8F6EF.toInt()

    /** The whole statement as one PNG-ready bitmap, sized to its content. */
    fun image(context: Context, customer: Customer, entries: List<Entry>, today: String): Bitmap {
        val balance = Balances.balance(customer.id, entries)
        val timeline = Balances.timeline(customer.id, entries).reversed()
        val regular = font(context, R.font.cairo, Typeface.NORMAL)
        val bold = font(context, R.font.cairo_bold, Typeface.BOLD)

        val rows = timeline.size.coerceAtLeast(1)
        val height = (330f + rows * ROW + 60f + 3 * 96f + 120f).toInt()

        val bitmap = Bitmap.createBitmap(W, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(PAGE)

        val ink = paint(regular, 34f, INK)
        val small = paint(regular, 28f, MUTED)
        val faint = paint(regular, 26f, FAINT)
        val strong = paint(bold, 58f, INK)
        val name = paint(bold, 46f, INK)
        val amount = paint(bold, 34f, INK)

        // The mint strip at the top is the app's own mark, and the only colour above the rows.
        canvas.drawRect(0f, 0f, W.toFloat(), 14f, paint(regular, 1f, MINT).apply { style = Paint.Style.FILL })

        canvas.text("قيد", W - PAD, 108f, strong)
        canvas.text("دفتر ديون المحل", W - PAD, 156f, small)
        canvas.text("كشف حساب", PAD, 108f, ink)
        canvas.text(QDate.format(today), PAD, 152f, faint)

        canvas.text(customer.name, W - PAD, 246f, name)
        if (customer.phone.isNotBlank()) canvas.text(customer.phone, W - PAD, 292f, faint)
        if (customer.promiseDate.isNotBlank()) {
            canvas.text("الوعد: " + QDate.format(customer.promiseDate), PAD, 246f, faint)
        }

        canvas.drawRect(PAD, 330f, W - PAD, 332f, paint(regular, 1f, HAIR).apply { style = Paint.Style.FILL })

        var y = 400f
        if (timeline.isEmpty()) {
            canvas.text("لا حركات بعد.", W - PAD, y, small)
            y += ROW
        } else {
            for (entry in timeline) {
                val isDebt = entry.kind == EntryKind.DEBT
                val head = ArrayList<String>()
                head += QDate.format(entry.date)
                head += if (isDebt) "دين" else "دفعة"
                if (entry.category.isNotBlank()) head += entry.category
                if (entry.note.isNotBlank()) head += entry.note
                canvas.text(head.joinToString(" · "), W - PAD, y, ink)
                canvas.text(
                    (if (isDebt) "+" else "−") + Money.display(entry.amount, entry.currency),
                    PAD,
                    y,
                    paint(bold, 34f, if (isDebt) CLAY else MINT)
                )
                canvas.drawRect(PAD, y + 26f, W - PAD, y + 27f, paint(regular, 1f, HAIR).apply { style = Paint.Style.FILL })
                y += ROW
            }
        }

        y += 30f
        canvas.drawRect(PAD, y, W - PAD, y + 2f, paint(regular, 1f, HAIR).apply { style = Paint.Style.FILL })
        y += 60f

        val labels = listOf(
            Triple("عليه", balance.usdDebts, balance.lbpDebts),
            Triple("دفع", balance.usdPayments, balance.lbpPayments)
        )
        for ((label, usd, lbp) in labels) {
            canvas.text(label, W - PAD, y, small)
            canvas.text(Money.display(usd, Currency.USD) + "  ·  " + Money.display(lbp, Currency.LBP), PAD, y, amount)
            y += 58f
        }

        y += 8f
        canvas.drawRoundRect(RectF(PAD - 16f, y - 44f, W - PAD + 16f, y + 44f), 26f, 26f, paint(regular, 1f, MINT_SOFT).apply { style = Paint.Style.FILL })
        canvas.text("الباقي", W - PAD, y + 8f, paint(bold, 34f, MINT))
        canvas.text(
            Money.display(balance.usd, Currency.USD) + "  ·  " + Money.display(balance.lbp, Currency.LBP),
            PAD,
            y + 12f,
            paint(bold, 42f, if (balance.usd < 0 || balance.lbp < 0) CLAY else MINT)
        )
        y += 96f

        val footer = paint(regular, 26f, FAINT).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("صدر من تطبيق قيد", W / 2f, y + 20f, footer)

        return bitmap
    }

    private fun paint(typeface: Typeface, size: Float, color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = size
        this.color = color
        textAlign = Paint.Align.RIGHT
    }

    /** Right edge for Arabic, left edge for the amount on the other side of the row. */
    private fun Canvas.text(text: String, x: Float, y: Float, paint: Paint) {
        val align = paint.textAlign
        paint.textAlign = if (x > W / 2f) Paint.Align.RIGHT else Paint.Align.LEFT
        drawText(text, x, y, paint)
        paint.textAlign = align
    }

    private fun font(context: Context, id: Int, style: Int): Typeface =
        runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
            ?: Typeface.create(Typeface.DEFAULT, style)
}
