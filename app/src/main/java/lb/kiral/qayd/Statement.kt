package lb.kiral.qayd

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import java.io.File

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

    /** One currency's movements, oldest first, in the order the sheet prints them. */
    fun movements(customerId: String, entries: List<Entry>, currency: Currency): List<Entry> =
        Balances.timeline(customerId, entries).filter { it.currency == currency }.reversed()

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

    /** What a line does to the balance: a debt adds to it, a payment takes away from it. */
    fun signed(row: Row): Long = row.debt - row.payment

    fun totals(rows: List<Row>): Totals = Totals(
        debt = rows.sumOf { it.debt },
        payment = rows.sumOf { it.payment },
        balance = rows.lastOrNull()?.balance ?: 0L
    )

    /**
     * What a row that came from a sale says: «بضاعة — صنف واحد», «بضاعة — صنفين», «بضاعة — N أصناف»
     * up to ten, and «بضاعة — N صنفًا» from eleven. It is a description only: the amount, the kind
     * and every total stay exactly what the entry says.
     */
    fun saleLine(itemsCount: Int): String = when {
        itemsCount <= 0 -> "بضاعة"
        itemsCount == 1 -> "بضاعة — صنف واحد"
        itemsCount == 2 -> "بضاعة — صنفين"
        itemsCount in 3..10 -> "بضاعة — $itemsCount أصناف"
        else -> "بضاعة — $itemsCount صنفًا"
    }

    /** «دين · أجهزة», «دفعة», «بضاعة — صنفين» for a sale, and the note when there is one. */
    fun details(entry: Entry): String {
        val parts = ArrayList<String>()
        if (entry.saleId.isNotBlank() && entry.kind == EntryKind.DEBT) {
            parts += saleLine(entry.saleItemsCount)
        } else {
            parts += if (entry.kind == EntryKind.DEBT) "دين" else "دفعة"
            if (entry.kind == EntryKind.DEBT && entry.category.isNotBlank()) parts += entry.category
        }
        if (entry.note.isNotBlank()) parts += entry.note
        return parts.joinToString(" · ")
    }

    // ------------------------------------------------------------------ the text

    /**
     * The statement as a WhatsApp message he would be glad to send: the summary first, then the
     * movements grouped by day, debts and payments in their own lists, and no running balance at all
     * — that belongs to the sheet.
     */
    fun text(customer: Customer, entries: List<Entry>, today: String, withDetails: Boolean = true): String {
        val usd = rows(customer.id, entries, Currency.USD)
        val lbp = rows(customer.id, entries, Currency.LBP)
        val lines = ArrayList<String>()
        lines += "قيد – دفتر ديون المحل 🧾"
        lines += "كشف حساب: ${customer.name}"
        val head = ArrayList<String>()
        if (customer.accountNo > 0) head += "رقم الحساب: ${customer.accountNo}"
        head += QDate.format(today)
        lines += head.joinToString(" · ")

        if (usd.isEmpty() && lbp.isEmpty()) {
            lines += ""
            lines += "لا توجد حركات على هذا الحساب"
            lines += ""
            lines += "شكراً لتعاملكم معنا"
            return lines.joinToString("\n")
        }

        // The summary always comes first, whatever is below it.
        lines += ""
        lines += "*ملخص الحساب*"
        var owed = false
        for (currency in listOf(Currency.USD, Currency.LBP)) {
            val rows = if (currency == Currency.USD) usd else lbp
            if (rows.isEmpty()) continue
            val totals = totals(rows)
            if (totals.balance != 0L) owed = true
            val mark = if (currency == Currency.USD) "$" else " ل.ل"
            val name = if (currency == Currency.USD) "الدولار" else "الليرة"
            lines += "$name: الديون ${Money.format(totals.debt, currency)}$mark · " +
                "الدفعات ${Money.format(totals.payment, currency)}$mark · " +
                "*المتبقي ${Money.format(totals.balance, currency)}$mark*"
        }
        lines += ""
        lines += if (owed) "⚠️ يوجد مبلغ مستحق" else "✅ الحساب مسدد بالكامل"

        if (withDetails) {
            for (currency in listOf(Currency.USD, Currency.LBP)) {
                val rows = if (currency == Currency.USD) usd else lbp
                if (rows.isEmpty()) continue
                val debts = movements(customer.id, entries, currency).filter { it.kind == EntryKind.DEBT }
                val payments = movements(customer.id, entries, currency).filter { it.kind == EntryKind.PAYMENT }
                val plain = if (currency == Currency.USD) "دولار" else "ليرة"
                val mark = if (currency == Currency.USD) "$" else " ل.ل"
                if (debts.isNotEmpty()) {
                    lines += ""
                    lines += "*تفاصيل الديون بال$plain*"
                    lines += bullets(debts, currency, mark)
                }
                if (payments.isNotEmpty()) {
                    lines += ""
                    lines += "*الدفعات المستلمة بال$plain*"
                    lines += bullets(payments, currency, mark)
                }
            }
        }

        lines += ""
        lines += "شكراً لتعاملكم معنا"
        return lines.joinToString("\n")
    }

    /** A day, then that day's movements under it: the date is never repeated on every bullet. */
    private fun bullets(entries: List<Entry>, currency: Currency, mark: String): List<String> {
        val lines = ArrayList<String>()
        var day = ""
        for (entry in entries) {
            val date = QDate.format(entry.date)
            if (date != day) {
                lines += date.split("/").take(2).joinToString("/")
                day = date
            }
            val what = if (entry.kind == EntryKind.PAYMENT) {
                "دفعة مستلمة"
            } else if (entry.category.isNotBlank()) {
                entry.category
            } else if (entry.note.isNotBlank()) {
                entry.note
            } else {
                "دين"
            }
            lines += "• $what: ${Money.format(entry.amount, currency)}$mark"
        }
        return lines
    }

    /** A history long enough that he is asked whether to send it all or only the summary. */
    fun isLong(customerId: String, entries: List<Entry>): Boolean =
        Balances.timeline(customerId, entries).size > 20

    // ------------------------------------------------------------------ the sheet

    /** The drawing is laid out in these units; the picture itself is rendered at 200 dpi. */
    private const val PAGE_W = 1240
    private const val PAGE_H = 1754

    /** A4 at 200 dpi, whatever the phone's own density is: 1654 x 2339 for the whole page. */
    private const val RENDER_W = 1654
    private const val RENDER_H = 2339
    private const val DPI_SCALE = 1654f / 1240f
    private const val M = 56f

    /** A4 in points, which is what a printer expects and what the PDF page is. */
    private const val A4_W = 595
    private const val A4_H = 842

    private const val NAVY = 0xFF16233A.toInt()
    private const val RED = 0xFFC0392B.toInt()
    private const val RED_BG = 0xFFFDEDEC.toInt()
    private const val RED_LINE = 0xFFF5C6C2.toInt()
    private const val GREEN = 0xFF1E8449.toInt()
    private const val GREEN_BG = 0xFFEAF7F0.toInt()
    private const val SLATE = 0xFFF2F6FB.toInt()
    private const val BORDER = 0xFFE3E9F0.toInt()
    private const val INK = 0xFF1B2733.toInt()
    private const val MUTED = 0xFF5D6B7A.toInt()
    private const val FAINT = 0xFF8D9AA8.toInt()
    private const val PAGE = 0xFFFFFFFF.toInt()

    /**
     * How the sheet is spaced. The first is the roomy one he sees; each step after it gives back a
     * little air, and the last is the floor: no smaller text, no tighter rows than a printed page
     * can still be read at.
     */
    private data class Gaps(
        val sectionGap: Float,
        val rowHeight: Float,
        val cardHeight: Float,
        val headerTail: Float,
        val footerTop: Float,
        val totalsHeight: Float
    )

    /** Under this share of the page, moving a section whole would leave a page nearly empty. */
    private const val FILL_ENOUGH = 0.35f

    private val LADDER = listOf(
        Gaps(26f, 104f, 210f, 156f, 96f, 168f),
        Gaps(20f, 96f, 196f, 146f, 88f, 160f),
        Gaps(14f, 88f, 180f, 132f, 80f, 150f),
        Gaps(10f, 80f, 166f, 118f, 72f, 142f),
        Gaps(8f, 74f, 152f, 104f, 64f, 134f),
        Gaps(6f, 68f, 132f, 128f, 84f, 118f)
    )

    /**
     * The statement as A4-shaped pages. The sheet is measured first, at the roomy spacing; if it fits
     * on one page it is drawn as one page. Only when it cannot fit, even at the floor of the ladder,
     * is it paginated — and then a section is never split unless the section alone is longer than a
     * page.
     */
    fun pages(context: Context, customer: Customer, entries: List<Entry>, today: String): List<Bitmap> {
        for (gaps in LADDER) {
            val printable = PAGE_H - gaps.footerTop - M - 4f
            val height = Sheet(context, customer, entries, today, gaps, breaks = false).measure()
            if (height <= printable) {
                return Sheet(context, customer, entries, today, gaps, breaks = false).render()
            }
        }
        return Sheet(context, customer, entries, today, LADDER.last(), breaks = true).render()
    }

    /**
     * What «صورة» does: the printed picture, handed straight to the share. One renderer and one size
     * for the screen preview, the PDF and the share, so nothing can be built at screen density on
     * the way out.
     */
    fun shareImage(context: Context, customer: Customer, entries: List<Entry>, today: String) {
        val picture = image(context, customer, entries, today)
        Share.image(context, picture, "qayd-${customer.id}.png")
    }

    /** For the tests and the log: how tall the sheet is at each step, against the room it has. */
    fun ladderReport(context: Context, customer: Customer, entries: List<Entry>, today: String): String {
        val lines = ArrayList<String>()
        for ((index, gaps) in LADDER.withIndex()) {
            val room = PAGE_H - gaps.footerTop - M - 4f
            val height = Sheet(context, customer, entries, today, gaps, breaks = false).measure()
            lines += "step $index: height=${height.toInt()} room=${room.toInt()} fits=${height <= room}"
        }
        return lines.joinToString("\n")
    }

    /** Every page stacked into one tall picture, which is what WhatsApp gets. */
    fun image(context: Context, customer: Customer, entries: List<Entry>, today: String): Bitmap {
        val pages = pages(context, customer, entries, today)
        val gap = 24
        val height = pages.sumOf { it.height } + gap * (pages.size - 1)
        val bitmap = Bitmap.createBitmap(pages.first().width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(PAGE)
        var top = 0
        for (page in pages) {
            canvas.drawBitmap(page, 0f, top.toFloat(), null)
            top += page.height + gap
        }
        return bitmap
    }

    /**
     * The same pages as a real PDF: one A4 page each, drawn from the sheet itself, so the Arabic is
     * shaped by the same renderer that drew the picture and a printed page cannot differ from it.
     * Rows are never split, because a row is only ever drawn where it fits whole.
     */
    fun pdf(context: Context, customer: Customer, entries: List<Entry>, today: String, file: File): File =
        Pdf.write(pages(context, customer, entries, today), file)

    private class Sheet(
        private val context: Context,
        private val customer: Customer,
        private val entries: List<Entry>,
        private val today: String,
        private val gaps: Gaps,
        private val breaks: Boolean
    ) {
        private val regular = font(context, R.font.cairo, Typeface.NORMAL)
        private val bold = font(context, R.font.cairo_bold, Typeface.BOLD)
        private val pages = ArrayList<Bitmap>()
        private var canvas = Canvas()
        private var y = 0f
        private var pageNumber = 0
        private var measuring = false

        /** How tall the whole sheet is at this spacing, without turning any page. */
        fun measure(): Float {
            measuring = true
            draw()
            return y
        }

        fun render(): List<Bitmap> {
            draw()
            finish()
            return pages
        }

        private fun draw() {
            val usd = rows(customer.id, entries, Currency.USD)
            val lbp = rows(customer.id, entries, Currency.LBP)
            newPage(continued = false)
            summary(usd, lbp)
            section(Currency.USD, usd)
            section(Currency.LBP, lbp)
        }

        // ---- pages

        private fun newPage(continued: Boolean) {
            pageNumber++
            if (measuring) {
                // Nothing is kept while measuring; the drawing is clipped to a single pixel.
                canvas = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
            } else {
                val bitmap = Bitmap.createBitmap(RENDER_W, RENDER_H, Bitmap.Config.ARGB_8888)
                canvas = Canvas(bitmap)
                canvas.drawColor(PAGE)
                canvas.scale(DPI_SCALE, DPI_SCALE)
                pages += bitmap
            }
            y = M
            if (continued) continuationHeader() else header()
        }

        /** The foot of the document: the thank-you, and the page count, drawn once at the end. */
        private fun finish() {
            if (pages.isEmpty()) return
            canvas = Canvas(pages.last())
            canvas.scale(DPI_SCALE, DPI_SCALE)
            footer()
            if (pages.size > 1) {
                val mark = paint(regular, 20f, FAINT).apply { textAlign = Paint.Align.LEFT }
                pages.forEachIndexed { index, page ->
                    val paper = Canvas(page)
                    paper.scale(DPI_SCALE, DPI_SCALE)
                    paper.drawText("صفحة ${index + 1} من ${pages.size}", M, PAGE_H - gaps.footerTop + 62f, mark)
                }
            }
        }

        /** A row or a block only starts where it fits whole; otherwise the sheet turns the page. */
        private fun ensure(needed: Float) {
            if (!breaks) return
            if (y + needed > PAGE_H - gaps.footerTop) newPage(continued = true)
        }

        private fun header() {
            // The mark: a navy page with a fold, the same shape as the one on his card.
            val mark = RectF(PAGE_W - M - 92f, M, PAGE_W - M, M + 92f)
            canvas.drawRoundRect(mark, 22f, 22f, fill(NAVY))
            canvas.drawRoundRect(
                RectF(mark.left + 26f, mark.top + 20f, mark.right - 26f, mark.bottom - 20f),
                6f, 6f, fill(PAGE)
            )
            canvas.drawRect(RectF(mark.left + 34f, mark.top + 32f, mark.right - 34f, mark.top + 40f), fill(NAVY))
            canvas.drawRect(RectF(mark.left + 34f, mark.top + 50f, mark.right - 44f, mark.top + 58f), fill(NAVY))

            canvas.text("كشف حساب", PAGE_W - M - 112f, M + 48f, paint(bold, 50f, NAVY))
            canvas.text("Account Statement", PAGE_W - M - 112f, M + 86f, paint(regular, 24f, MUTED))

            // The chip on the other side of the head.
            val chip = RectF(M, M + 6f, M + 216f, M + 58f)
            canvas.drawRoundRect(chip, 26f, 26f, fill(SLATE))
            canvas.drawCircle(chip.left + 34f, chip.centerY(), 13f, fill(GREEN))
            canvas.drawCircle(chip.left + 34f, chip.centerY(), 13f, stroke(GREEN, 2f))
            canvas.drawLine(chip.left + 28f, chip.centerY(), chip.left + 32f, chip.centerY() + 5f, line(GREEN, 3f))
            canvas.drawLine(chip.left + 32f, chip.centerY() + 5f, chip.left + 40f, chip.centerY() - 5f, line(GREEN, 3f))
            canvas.text("كشف رسمي", chip.right - 18f, chip.centerY() + 9f, paint(bold, 24f, NAVY))

            val line = M + 132f
            canvas.drawRect(RectF(M, line, PAGE_W - M, line + 2f), fill(BORDER))

            // Who the sheet is for, and when it was drawn.
            canvas.text(customer.name, PAGE_W - M, line + gaps.headerTail * 0.56f, paint(bold, 46f, NAVY))
            val parts = ArrayList<String>()
            if (customer.accountNo > 0) parts += "رقم الحساب: ${customer.accountNo}"
            if (customer.phone.isNotBlank()) parts += customer.phone
            if (parts.isNotEmpty()) {
                canvas.text(
                    parts.joinToString("  ·  "),
                    PAGE_W - M,
                    line + gaps.headerTail * 0.86f,
                    paint(regular, 24f, MUTED)
                )
            }
            canvas.text(QDate.format(today), M, line + gaps.headerTail * 0.56f, paint(bold, 28f, NAVY), Paint.Align.LEFT)
            canvas.text("تاريخ الإصدار", M, line + gaps.headerTail * 0.86f, paint(regular, 22f, FAINT), Paint.Align.LEFT)
            y = line + gaps.headerTail
        }

        private fun continuationHeader() {
            canvas.text(customer.name, PAGE_W - M, M + 34f, paint(bold, 34f, NAVY))
            canvas.text("كشف حساب — تابع", PAGE_W - M, M + 72f, paint(regular, 22f, MUTED))
            if (customer.accountNo > 0) {
                canvas.text("رقم الحساب: ${customer.accountNo}", M, M + 34f, paint(regular, 22f, MUTED), Paint.Align.LEFT)
            }
            val line = M + 96f
            canvas.drawRect(RectF(M, line, PAGE_W - M, line + 2f), fill(BORDER))
            y = line + 32f
        }

        private fun footer() {
            val top = PAGE_H - gaps.footerTop
            canvas.drawRect(RectF(M, top - 18f, PAGE_W - M, top - 16f), fill(BORDER))
            canvas.text(
                "تم إصدار هذا الكشف بواسطة تطبيق قيد",
                PAGE_W / 2f,
                top + 26f,
                paint(regular, 22f, FAINT).apply { textAlign = Paint.Align.CENTER }
            )
            canvas.text(
                "شكرًا لثقتكم بنا",
                PAGE_W / 2f,
                top + 60f,
                paint(bold, 24f, NAVY).apply { textAlign = Paint.Align.CENTER }
            )
        }

        // ---- what he owes, in each currency, kept apart

        private fun summary(usd: List<Row>, lbp: List<Row>) {
            val usdTotal = totals(usd)
            val lbpTotal = totals(lbp)
            val cardW = (PAGE_W - 2 * M - 24f) / 2f
            val cardH = gaps.cardHeight
            card(
                left = PAGE_W - M - cardW,
                top = y,
                width = cardW,
                height = cardH,
                title = "إجمالي الدين المتبقي بالدولار",
                value = usdTotal.balance,
                currency = Currency.USD
            )
            card(
                left = M,
                top = y,
                width = cardW,
                height = cardH,
                title = "إجمالي الدين المتبقي بالليرة",
                value = lbpTotal.balance,
                currency = Currency.LBP
            )
            y += cardH + 22f

            // One word on the whole account, so the sheet answers the question before the tables do.
            val owed = usdTotal.balance != 0L || lbpTotal.balance != 0L
            val chipW = 300f
            val chipHeight = 52f * tight
            val chip = RectF(PAGE_W - M - chipW, y, PAGE_W - M, y + chipHeight)
            canvas.drawRoundRect(chip, 26f, 26f, fill(if (owed) RED_BG else GREEN_BG))
            canvas.drawCircle(chip.right - 32f, chip.centerY(), 9f, fill(if (owed) RED else GREEN))
            canvas.text(
                if (owed) "يوجد مبلغ مستحق" else "مسدد بالكامل",
                chip.right - 52f,
                chip.centerY() + 9f,
                paint(bold, 24f, if (owed) RED else GREEN)
            )
            y += chipHeight + 26f * tight
        }

        private fun card(
            left: Float,
            top: Float,
            width: Float,
            height: Float,
            title: String,
            value: Long,
            currency: Currency
        ) {
            val settled = value == 0L
            val body = RectF(left, top, left + width, top + height)
            canvas.drawRoundRect(body, 22f, 22f, fill(if (settled) GREEN_BG else RED_BG))
            canvas.drawRoundRect(body, 22f, 22f, stroke(if (settled) GREEN else RED_LINE, 2f))
            canvas.text(
                title,
                body.right - 22f,
                body.top + height * 0.20f,
                paint(bold, 24f, if (settled) GREEN else NAVY)
            )
            if (settled) {
                canvas.text("مسدد بالكامل", body.right - 22f, body.top + height * 0.60f, paint(bold, 44f, GREEN))
                canvas.text("لا مبلغ متبقٍ في هذه العملة", body.right - 22f, body.top + height * 0.84f, paint(regular, 22f, MUTED))
            } else {
                canvas.money(value, currency, body.right - 22f, body.top + height * 0.60f, paint(bold, 52f, RED), RED)
                canvas.text("المبلغ المطلوب تسديده", body.right - 22f, body.top + height * 0.84f, paint(regular, 22f, MUTED))
            }
        }

        // ---- the movements, one currency at a time

        private fun section(currency: Currency, rows: List<Row>) {
            val total = totals(rows)
            val headHeight = 56f * tight + 46f * tight
            val footHeight = gaps.totalsHeight + gaps.sectionGap + 18f
            val lines = rows.size.coerceAtLeast(1)
            val whole = headHeight + lines * ROW_H + footHeight
            // Room a section has when it starts at the top of a fresh page.
            val bottom = PAGE_H - gaps.footerTop
            val roomOnAFreshPage = bottom - (M + 60f)
            val left = bottom - y
            val fill = ((y - M) / (bottom - M)).coerceIn(0f, 1f)
            // How many whole rows would fit here if the section were split at this point.
            val rowsThatFit = ((left - headHeight - 4f) / ROW_H).toInt()

            when {
                // It fits where it stands: draw it whole.
                whole <= left -> Unit
                // Longer than a page: it has to split, head and one whole row on this page.
                whole > roomOnAFreshPage -> ensure(headHeight + ROW_H)
                // The page would be left nearly empty by moving the section: fill it instead, as
                // long as that leaves a proper run of rows and not a one or two row stub.
                fill < FILL_ENOUGH && rowsThatFit >= 3 -> ensure(headHeight + ROW_H)
                // Otherwise a short page is better than a broken section: move it whole.
                else -> ensure(whole)
            }
            sectionHead(currency)

            if (rows.isEmpty()) {
                canvas.text("لا حركات في هذه العملة", COL_DETAILS, y + 48f, paint(regular, 26f, FAINT))
                y += 84f
            } else {
                for ((index, row) in rows.withIndex()) {
                    // The last row keeps the section's totals under it, so a page never ends with
                    // a row stranded from the figures that belong to it.
                    val last = index == rows.size - 1
                    val page = pageNumber
                    ensure(ROW_H + 4f + if (last) 200f else 0f)
                    // A long section that turned the page says again what the columns are.
                    if (pageNumber != page) sectionHead(currency)
                    movement(row, currency)
                    y += ROW_H
                    canvas.drawRect(RectF(M, y, PAGE_W - M, y + 1f), fill(BORDER))
                }
            }
            y += 18f
            totalsBlock(total, currency)
            y += gaps.sectionGap
        }

        /** The navy bar and the column heads, drawn again whenever a section carries on a page. */
        private fun sectionHead(currency: Currency) {
            val barHeight = 56f * tight
            val bar = RectF(M, y, PAGE_W - M, y + barHeight)
            canvas.drawRoundRect(bar, 14f, 14f, fill(NAVY))
            canvas.text(
                if (currency == Currency.USD) "حركة الحساب بالدولار" else "حركة الحساب بالليرة",
                bar.right - 24f,
                bar.top + barHeight * 0.66f,
                paint(bold, 28f, PAGE)
            )
            canvas.text(
                currency.tag, bar.left + 24f, bar.top + barHeight * 0.66f,
                paint(bold, 26f, PAGE), Paint.Align.LEFT
            )
            y += barHeight + 18f * tight

            // The column heads, right to left: what happened, what kind, how much, and what is left.
            val headRow = 38f * tight
            val head = paint(bold, 22f, MUTED)
            canvas.text("البيان", COL_DETAILS, y + headRow * 0.63f, head)
            canvas.text("النوع", COL_KIND, y + headRow * 0.63f, head)
            canvas.text("المبلغ", COL_AMOUNT, y + headRow * 0.63f, head)
            canvas.text("الرصيد بعد الحركة", COL_BALANCE, y + headRow * 0.63f, head)
            y += headRow
            canvas.drawRect(RectF(M, y, PAGE_W - M, y + 2f), fill(BORDER))
            y += 4f
        }

        private fun movement(row: Row, currency: Currency) {
            val baseline = y + 40f
            canvas.text(fit(row.details, paint(regular, 26f, NAVY), COL_DETAILS - COL_KIND - 20f), COL_DETAILS, baseline, paint(bold, 26f, NAVY))
            canvas.text(row.date, COL_DETAILS, baseline + 34f, paint(regular, 22f, FAINT))

            val debt = row.debt != 0L
            val kind = if (debt) "دين مضاف" else "دفعة مستلمة"
            val colour = if (debt) RED else GREEN
            val chip = RectF(COL_KIND - 168f, y + 14f, COL_KIND, y + 52f)
            canvas.drawRoundRect(chip, 19f, 19f, fill(if (debt) RED_BG else GREEN_BG))
            canvas.text(kind, chip.right - 14f, chip.centerY() + 8f, paint(bold, 21f, colour))

            // The amount column is what the line does to the balance: + for a debt, − for a payment.
            canvas.money(signed(row), currency, COL_AMOUNT, baseline + 8f, paint(bold, 28f, colour), colour, sign = true)
            canvas.money(row.balance, currency, COL_BALANCE, baseline + 8f, paint(bold, 26f, NAVY), NAVY)
        }

        private fun totalsBlock(total: Totals, currency: Currency) {
            val height = gaps.totalsHeight
            ensure(height + 22f)
            val box = RectF(M, y, PAGE_W - M, y + height)
            canvas.drawRoundRect(box, 18f, 18f, fill(SLATE))
            val first = box.top + height * 0.26f
            val second = box.top + height * 0.54f
            val third = box.top + height * 0.82f
            canvas.text("إجمالي الديون", box.right - 24f, first, paint(regular, 24f, MUTED))
            canvas.money(total.debt, currency, box.right - 24f - 300f, first, paint(bold, 26f, RED), RED)
            canvas.text("إجمالي الدفعات", box.right - 24f, second, paint(regular, 24f, MUTED))
            canvas.money(total.payment, currency, box.right - 24f - 300f, second, paint(bold, 26f, GREEN), GREEN)
            canvas.text("الرصيد النهائي", box.right - 24f, third, paint(bold, 26f, NAVY))
            canvas.money(
                total.balance,
                currency,
                box.right - 24f - 300f,
                third,
                paint(bold, 30f, if (total.balance == 0L) GREEN else NAVY),
                if (total.balance == 0L) GREEN else NAVY
            )
            y += height
        }

        // ---- drawing helpers

        private val ROW_H: Float get() = gaps.rowHeight

        /** 1 at the roomy spacing, smaller as the ladder tightens the page. */
        private val tight: Float get() = gaps.rowHeight / 104f
        private val COL_DETAILS = PAGE_W - M - 16f
        private val COL_KIND = COL_DETAILS - 430f
        private val COL_AMOUNT = COL_KIND - 250f
        private val COL_BALANCE = COL_AMOUNT - 250f

        /** An amount right-aligned at [right], its currency mark sitting to its left, as he writes it. */
        private fun Canvas.money(
            value: Long,
            currency: Currency,
            right: Float,
            baseline: Float,
            p: Paint,
            colour: Int,
            sign: Boolean = false
        ) {
            val digits = if (sign) {
                (if (value < 0) "−" else "+") + Money.format(if (value < 0) -value else value, currency)
            } else {
                Money.format(value, currency)
            }
            p.color = colour
            val digitsWidth = p.measureText(digits)
            val tag = currency.tag
            drawText(digits, right, baseline, p)
            // The mark sits to the left of the digits, its own right edge clear of them.
            val before = p.textAlign
            p.textAlign = Paint.Align.RIGHT
            drawText(tag, right - digitsWidth - 10f, baseline, p)
            p.textAlign = before
        }

        /** A cell is written from its column's right edge; only the page-edge marks are left-aligned. */
        private fun Canvas.text(text: String, x: Float, y: Float, paint: Paint, align: Paint.Align = Paint.Align.RIGHT) {
            val before = paint.textAlign
            paint.textAlign = align
            drawText(text, x, y, paint)
            paint.textAlign = before
        }

        private fun paint(typeface: Typeface, size: Float, colour: Int): Paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.typeface = typeface
                textSize = size
                color = colour
                textAlign = Paint.Align.RIGHT
            }

        private fun fill(colour: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = colour
        }

        private fun stroke(colour: Int, width: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = colour
            strokeWidth = width
        }

        private fun line(colour: Int, width: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = colour
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
        }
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

    private fun font(context: Context, id: Int, style: Int): Typeface =
        runCatching { ResourcesCompat.getFont(context, id) }.getOrNull()
            ?: Typeface.create(Typeface.DEFAULT, style)
}
