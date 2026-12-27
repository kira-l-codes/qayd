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
 * The account a customer is shown when there is an argument: two tables, one for dollars and one for
 * lira, each with the date, what happened, what was taken, what was paid and the balance running down
 * the side. It leaves the phone as WhatsApp text, or as one clean white sheet drawn here, so it reads
 * the same printed on paper and sent as a picture.
 */
object Statement {

    /** One line of a currency table: the balance is what is left after that line. */
    data class Row(
        val date: String,
        val details: String,
        val debt: Long,
        val payment: Long,
        val balance: Long
    )

    data class Totals(val debt: Long, val payment: Long, val balance: Long)

    /** The rows of one currency, oldest first, with the balance moving with every line. */
    fun rows(customerId: String, entries: List<Entry>, currency: Currency): List<Row> {
        var running = 0L
        return Balances.timeline(customerId, entries)
            .filter { it.currency == currency }
            .reversed()
            .map { entry ->
                val debt = if (entry.kind == EntryKind.DEBT) entry.amount else 0L
                val payment = if (entry.kind == EntryKind.PAYMENT) entry.amount else 0L
                running += debt - payment
                Row(
                    date = QDate.format(entry.date),
                    details = details(entry),
                    debt = debt,
                    payment = payment,
                    balance = running
                )
            }
    }

    fun totals(rows: List<Row>): Totals = Totals(
        debt = rows.sumOf { it.debt },
        payment = rows.sumOf { it.payment },
        balance = rows.lastOrNull()?.balance ?: 0L
    )

    /** «دين · أجهزة», «دفعة», and the note when there is one. */
    fun details(entry: Entry): String {
        val kind = if (entry.kind == EntryKind.DEBT) "دين" else "دفعة"
        val parts = ArrayList<String>()
        parts += kind
        if (entry.kind == EntryKind.DEBT && entry.category.isNotBlank()) parts += entry.category
        if (entry.note.isNotBlank()) parts += entry.note
        return parts.joinToString(" · ")
    }

    // ------------------------------------------------------------------ the text

    /** The statement as WhatsApp text: the same two tables, the same columns, in plain lines. */
    fun text(customer: Customer, entries: List<Entry>, today: String): String {
        val lines = ArrayList<String>()
        lines += "*قيد — دفتر ديون المحل*"
        lines += "كشف حساب: ${customer.name}"
        if (customer.accountNo > 0) lines += "رقم الحساب: ${customer.accountNo}"
        if (customer.phone.isNotBlank()) lines += customer.phone
        lines += "التاريخ: ${QDate.format(today)}"
        for (currency in listOf(Currency.USD, Currency.LBP)) {
            lines += ""
            lines += if (currency == Currency.USD) "*دولار*" else "*ليرة*"
            lines += "التاريخ | التفاصيل | دين | دفعة | الرصيد"
            val rows = rows(customer.id, entries, currency)
            if (rows.isEmpty()) {
                lines += "— | لا حركات | — | — | —"
            } else {
                for (row in rows) {
                    lines += listOf(
                        row.date,
                        row.details,
                        if (row.debt == 0L) "—" else Money.format(row.debt, currency),
                        if (row.payment == 0L) "—" else Money.format(row.payment, currency),
                        Money.format(row.balance, currency)
                    ).joinToString(" | ")
                }
            }
            val totals = totals(rows)
            lines += listOf(
                "*الإجمالي*",
                "—",
                "*" + Money.format(totals.debt, currency) + "*",
                "*" + Money.format(totals.payment, currency) + "*",
                "*" + Money.format(totals.balance, currency) + "*"
            ).joinToString(" | ")
        }
        return lines.joinToString("\n")
    }

    // ------------------------------------------------------------------ the sheet

    private const val W = 1080
    private const val PAD = 64f
    private const val HEADER = 48f
    private const val LINE = 60f
    private const val TOTAL = 70f

    private const val COL_DATE = 150f
    private const val COL_DETAILS = 300f
    private const val COL_DEBT = 160f
    private const val COL_PAY = 160f
    private const val COL_BALANCE = 182f

    private const val INK = 0xFF101A16.toInt()
    private const val MUTED = 0xFF5A6B65.toInt()
    private const val FAINT = 0xFF8B9A94.toInt()
    private const val MINT = 0xFF0FA96F.toInt()
    private const val CLAY = 0xFFA85C43.toInt()
    private const val HAIR = 0xFFDDE4E0.toInt()
    private const val PAGE = 0xFFFFFFFF.toInt()
    private const val BAND = 0xFFF4F7F5.toInt()

    /** The whole statement as one white sheet, sized to its two tables. */
    fun image(context: Context, customer: Customer, entries: List<Entry>, today: String): Bitmap {
        val regular = font(context, R.font.cairo, Typeface.NORMAL)
        val bold = font(context, R.font.cairo_bold, Typeface.BOLD)
        val usd = rows(customer.id, entries, Currency.USD)
        val lbp = rows(customer.id, entries, Currency.LBP)

        val height = (300f + tableHeight(usd) + 50f + tableHeight(lbp) + 120f).toInt()
        val bitmap = Bitmap.createBitmap(W, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(PAGE)

        val ink = paint(regular, 32f, INK)
        val small = paint(regular, 26f, MUTED)
        val faint = paint(regular, 24f, FAINT)
        val strong = paint(bold, 52f, INK)

        canvas.text("قيد", W - PAD, 104f, strong)
        canvas.text("دفتر ديون المحل", W - PAD, 148f, small)
        canvas.text("كشف حساب", PAD, 104f, ink, Paint.Align.LEFT)
        canvas.text(QDate.format(today), PAD, 146f, faint, Paint.Align.LEFT)

        canvas.text(customer.name, W - PAD, 232f, paint(bold, 44f, INK))
        if (customer.phone.isNotBlank()) canvas.text(customer.phone, W - PAD, 274f, faint)
        if (customer.promiseDate.isNotBlank()) {
            canvas.text("الوعد: " + QDate.format(customer.promiseDate), PAD, 232f, faint, Paint.Align.LEFT)
        }

        var y = 320f
        y = table(canvas, regular, bold, Currency.USD, usd, y)
        y += 50f
        table(canvas, regular, bold, Currency.LBP, lbp, y)

        val footer = paint(regular, 24f, FAINT).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("صدر من تطبيق قيد", W / 2f, height - 50f, footer)
        return bitmap
    }

    private fun tableHeight(rows: List<Row>): Float =
        46f + HEADER + rows.size.coerceAtLeast(1) * LINE + TOTAL + 30f

    /** One currency as a ruled table: heading, column heads, the lines, then the totals. */
    private fun table(
        canvas: Canvas,
        regular: Typeface,
        bold: Typeface,
        currency: Currency,
        rows: List<Row>,
        top: Float
    ): Float {
        var y = top
        canvas.text(currency.titleAr, W - PAD, y, paint(bold, 34f, INK))
        canvas.text(currency.tag, PAD, y, paint(regular, 26f, FAINT), Paint.Align.LEFT)
        y += 26f

        // The column heads, right to left: the date at the right edge, the balance at the left.
        val head = paint(bold, 24f, MUTED)
        canvas.text("التاريخ", W - PAD, y + 30f, head)
        canvas.text("التفاصيل", W - PAD - COL_DATE, y + 30f, head)
        canvas.text("دين", W - PAD - COL_DATE - COL_DETAILS, y + 30f, head)
        canvas.text("دفعة", W - PAD - COL_DATE - COL_DETAILS - COL_DEBT, y + 30f, head)
        canvas.text("الرصيد", PAD + COL_BALANCE, y + 30f, head)
        y += HEADER
        canvas.drawRect(PAD, y, W - PAD, y + 2f, paint(regular, 1f, INK).apply { style = Paint.Style.FILL })
        y += 6f

        val cell = paint(regular, 26f, INK)
        val number = paint(bold, 26f, INK)
        val dash = paint(regular, 26f, FAINT)
        val detailsPaint = paint(regular, 26f, INK)

        if (rows.isEmpty()) {
            canvas.text("لا حركات", W - PAD - COL_DATE, y + 36f, dash)
            y += LINE
            canvas.drawRect(PAD, y, W - PAD, y + 1f, paint(regular, 1f, HAIR).apply { style = Paint.Style.FILL })
        } else {
            for (row in rows) {
                canvas.text(row.date, W - PAD, y + 36f, cell)
                canvas.text(
                    fit(row.details, detailsPaint, COL_DETAILS - 12f),
                    W - PAD - COL_DATE,
                    y + 36f,
                    detailsPaint
                )
                canvas.text(
                    if (row.debt == 0L) "—" else Money.format(row.debt, currency),
                    W - PAD - COL_DATE - COL_DETAILS,
                    y + 36f,
                    if (row.debt == 0L) dash else paint(bold, 26f, CLAY)
                )
                canvas.text(
                    if (row.payment == 0L) "—" else Money.format(row.payment, currency),
                    W - PAD - COL_DATE - COL_DETAILS - COL_DEBT,
                    y + 36f,
                    if (row.payment == 0L) dash else paint(bold, 26f, MINT)
                )
                canvas.text(
                    Money.format(row.balance, currency),
                    PAD + COL_BALANCE,
                    y + 36f,
                    number
                )
                y += LINE
                canvas.drawRect(PAD, y, W - PAD, y + 1f, paint(regular, 1f, HAIR).apply { style = Paint.Style.FILL })
            }
        }

        // The foot of the table: what came in, what went out, and what is left.
        val totals = totals(rows)
        val foot = RectF(PAD - 14f, y + 8f, W - PAD + 14f, y + 8f + TOTAL - 12f)
        canvas.drawRoundRect(foot, 18f, 18f, paint(regular, 1f, BAND).apply { style = Paint.Style.FILL })
        val footBold = paint(bold, 28f, INK)
        canvas.text("الإجمالي", W - PAD, y + 46f, footBold)
        canvas.text(Money.format(totals.debt, currency), W - PAD - COL_DATE - COL_DETAILS, y + 46f, paint(bold, 28f, CLAY))
        canvas.text(Money.format(totals.payment, currency), W - PAD - COL_DATE - COL_DETAILS - COL_DEBT, y + 46f, paint(bold, 28f, MINT))
        canvas.text(Money.format(totals.balance, currency), PAD + COL_BALANCE, y + 46f, paint(bold, 30f, if (totals.balance < 0) CLAY else MINT))
        return y + TOTAL
    }

    /** A detail that is too long for its column is cut with an ellipsis, never wrapped. */
    private fun fit(text: String, paint: Paint, width: Float): String {
        if (paint.measureText(text) <= width) return text
        var cut = text
        while (cut.isNotEmpty() && paint.measureText(cut + "…") > width) {
            cut = cut.dropLast(1)
        }
        return cut + "…"
    }

    private fun paint(typeface: Typeface, size: Float, color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = size
        this.color = color
        textAlign = Paint.Align.RIGHT
    }

    /** A cell is written from its column's right edge; only the page-edge marks are left-aligned. */
    private fun Canvas.text(
        text: String,
        x: Float,
        y: Float,
        paint: Paint,
        align: Paint.Align = Paint.Align.RIGHT
    ) {
        val before = paint.textAlign
        paint.textAlign = align
        drawText(text, x, y, paint)
        paint.textAlign = before
    }

    private fun font(context: Context, id: Int, style: Int): Typeface =
        runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
            ?: Typeface.create(Typeface.DEFAULT, style)
}
