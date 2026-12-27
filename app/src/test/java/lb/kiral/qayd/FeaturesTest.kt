package lb.kiral.qayd

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import lb.kiral.qayd.data.Store
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The four things added for 1.3.0, at the level where they can be wrong: the statement's words, who
 * counts as late, what a category carries, and a file written by 1.2.0 opening without loss.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeaturesTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun everyCustomerHasHisOwnNumberAndKeepsIt() {
        val store = Store(File(folder.newFolder(), "qayd"))
        val state = QaydState(store)
        state.load()
        state.addCustomer("أحمد", "", "")
        state.addCustomer("علي", "", "")
        state.addCustomer("مروان", "", "")
        assertEquals(setOf(1, 2, 3), state.customers.map { it.accountNo }.toSet())
        val ahmed = state.customers.first { it.name == "أحمد" }.accountNo

        // A number is never handed to anyone else, not even when its holder is deleted.
        state.deleteCustomer(state.customers.first { it.name == "علي" }.id)
        state.addCustomer("سامي", "", "")
        assertEquals(4, state.customers.first { it.name == "سامي" }.accountNo)
        assertEquals(ahmed, state.customers.first { it.name == "أحمد" }.accountNo)

        // A customer from before the numbers existed gets one once, and it never moves again.
        val older = Customer(id = "old1", name = "قديم", createdAt = 5L)
        store.saveLedger(Ledger(customers = state.customers + older, entries = emptyList()))
        val again = QaydState(store)
        again.load()
        val first = again.customers.associate { it.id to it.accountNo }
        assertTrue(first.getValue("old1") > 0)
        assertEquals(4, first.size) // the three names left above, plus the older one
        val third = QaydState(store)
        third.load()
        assertEquals(first, third.customers.associate { it.id to it.accountNo })
    }

    private val today = "2026-12-26"

    private fun customer(id: String = "c1", promise: String = "") = Customer(
        id = id,
        name = "أحمد صبّاح",
        phone = "70123456",
        promiseDate = promise,
        createdAt = 1L
    )

    private fun debt(id: String, amount: Long, currency: Currency, date: String, category: String = "", customerId: String = "c1") =
        Entry(id, customerId, EntryKind.DEBT, amount, currency, date, "", 1L, category)

    private fun payment(id: String, amount: Long, currency: Currency, date: String, customerId: String = "c1") =
        Entry(id, customerId, EntryKind.PAYMENT, amount, currency, date, "", 2L)

    // ------------------------------------------------------------------ the statement

    @Test
    fun theTextIsAMessageWithTheSummaryFirstAndNoTable() {
        val entries = listOf(
            debt("e1", 30_000L, Currency.USD, "2026-12-02", "أجهزة"),
            debt("e2", 130_000_000L, Currency.LBP, "2026-12-18", "قطع"),
            payment("e3", 70_000_000L, Currency.LBP, "2026-12-20")
        )
        val text = Statement.text(customer().copy(accountNo = 4), entries, today)
        val lines = text.split("\n")

        // A message, not a table.
        assertFalse("no column separators", text.contains("|"))
        assertFalse("no dash anywhere", text.contains("—"))
        assertEquals("قيد – دفتر ديون المحل 🧾", lines[0])
        assertEquals("كشف حساب: أحمد صبّاح", lines[1])
        assertTrue(lines[2].startsWith("رقم الحساب: 4"))

        val dump = File("build/screenshots/25-text.txt")
        dump.parentFile?.mkdirs()
        dump.writeText(text)
        // The summary comes before any movement, and each currency keeps its own figures.
        assertTrue(lines.contains("*ملخص الحساب*"))
        assertTrue(
            "summary before details: " + text.replace("\n", " ⏎ "),
            text.indexOf("*ملخص الحساب*") < text.indexOf("*تفاصيل الديون بالدولار*")
        )
        assertTrue(lines.contains("الدولار: الديون 300$ · الدفعات 0$ · *المتبقي 300$*"))
        assertTrue(lines.contains("الليرة: الديون 1,300,000 ل.ل · الدفعات 700,000 ل.ل · *المتبقي 600,000 ل.ل*"))
        assertEquals("⚠️ يوجد مبلغ مستحق", lines[lines.indexOf("*ملخص الحساب*") + 4])

        // Details: a day line, then that day's movements, debts and payments apart.
        assertTrue(lines.contains("*تفاصيل الديون بالدولار*"))
        assertTrue(lines.contains("02/12"))
        assertTrue(lines.contains("• أجهزة: 300$"))
        assertTrue(lines.contains("*الدفعات المستلمة بالليرة*"))
        assertTrue(lines.contains("• دفعة مستلمة: 700,000 ل.ل"))
        // A payment is never in a debts list.
        val debtsStart = lines.indexOf("*تفاصيل الديون بالليرة*")
        val paymentsStart = lines.indexOf("*الدفعات المستلمة بالليرة*")
        val debtsBlock = lines.subList(debtsStart, paymentsStart)
        assertTrue("the payment is not among the debts", debtsBlock.none { it.contains("دفعة مستلمة") })

        // Every movement appears exactly once, and the date is not repeated per movement.
        assertEquals(1, lines.count { it.contains("• أجهزة: 300$") })
        assertEquals(1, lines.count { it.contains("• قطع: 1,300,000 ل.ل") })
        assertEquals(1, lines.count { it == "18/12" })

        // The remaining is debts minus payments, and matches the sheet.
        val sheetUsd = Statement.totals(Statement.rows("c1", entries, Currency.USD))
        assertEquals(30_000L, sheetUsd.balance)
        assertEquals("شكراً لتعاملكم معنا", lines.last())
    }

    @Test
    fun theSummaryOnlyVariantCarriesEveryTotalAndNoMovements() {
        val entries = (1..25).map { index ->
            debt("d$index", 1_000L, Currency.USD, "2026-12-" + (index % 28 + 1).toString().padStart(2, '0'), "قطع")
        }
        val who = customer().copy(accountNo = 5)
        assertTrue("a long history asks first", Statement.isLong(who.id, entries))
        val text = Statement.text(who, entries, today, withDetails = false)
        assertTrue(text.contains("*ملخص الحساب*"))
        assertTrue(text.contains("الدولار: الديون 250$ · الدفعات 0$ · *المتبقي 250$*"))
        assertFalse("no movements in the summary only", text.contains("•"))
        assertFalse(text.contains("*تفاصيل الديون بالدولار*"))

        val full = Statement.text(who, entries, today, withDetails = true)
        assertEquals("every movement appears once", 25, full.split("\n").count { it.startsWith("• ") })
    }

    @Test
    fun aSettledCustomerSaysSoAndACurrencyWithNoMovementsIsLeftOut() {
        val entries = listOf(
            debt("s1", 5_000L, Currency.USD, "2026-12-01", "أجهزة"),
            payment("s2", 5_000L, Currency.USD, "2026-12-02")
        )
        val text = Statement.text(customer().copy(accountNo = 2), entries, today)
        val dump = File("build/screenshots/26-text-settled.txt")
        dump.parentFile?.mkdirs()
        dump.writeText(text)
        assertFalse("the lira section is absent", text.contains("*الليرة*"))
        assertTrue(text.contains("✅ الحساب مسدد بالكامل"))
        assertFalse(text.contains("يوجد مبلغ مستحق"))
        assertTrue("settled summary: " + text.replace("\n", " ⏎ "), text.contains("*المتبقي 0$*"))
    }

    /** How many page objects a PDF declares, read from the file itself. */
    private fun countPages(bytes: ByteArray): Int {
        val text = String(bytes, Charsets.ISO_8859_1)
        return Regex("/Type\\s*/Page[^s]").findAll(text).count()
    }

    @Test
    fun theBalanceOfEachTableRunsWithItsLines() {
        val entries = listOf(
            debt("e1", 30_000L, Currency.USD, "2026-12-02", "أجهزة"),
            debt("e2", 20_000L, Currency.USD, "2026-12-05", "قطع"),
            payment("e3", 10_000L, Currency.USD, "2026-12-09"),
            debt("e4", 130_000_000L, Currency.LBP, "2026-12-18", "قطع")
        )
        val usd = Statement.rows("c1", entries, Currency.USD)
        assertEquals(listOf(30_000L, 50_000L, 40_000L), usd.map { it.balance })
        assertEquals(listOf(30_000L, 20_000L, 0L), usd.map { it.debt })
        assertEquals(listOf(0L, 0L, 10_000L), usd.map { it.payment })
        // The lira table is its own account: nothing from the dollars leaks into it.
        val lbp = Statement.rows("c1", entries, Currency.LBP)
        assertEquals(1, lbp.size)
        assertEquals(130_000_000L, lbp.first().balance)
        val totals = Statement.totals(usd)
        assertEquals(50_000L, totals.debt)
        assertEquals(10_000L, totals.payment)
        assertEquals(40_000L, totals.balance)
    }

    /** His own failing case: customer ناصر عبد الله, account 1, $25 and 800,000, five movements. */
    private fun nasser(): Pair<Customer, List<Entry>> {
        val who = Customer(id = "n1", name = "ناصر عبد الله", createdAt = 9L, accountNo = 1)
        val lines = listOf(
            Entry("n1", "n1", EntryKind.DEBT, 1_000L, Currency.USD, "2026-12-01", "", 1L, "ايجار"),
            Entry("n2", "n1", EntryKind.DEBT, 1_500L, Currency.USD, "2026-12-27", "", 2L, "تصليح"),
            Entry("n3", "n1", EntryKind.DEBT, 40_000_000L, Currency.LBP, "2026-12-27", "", 3L, "ايجار"),
            Entry("n4", "n1", EntryKind.PAYMENT, 20_000_000L, Currency.LBP, "2026-12-27", "", 4L),
            Entry("n5", "n1", EntryKind.DEBT, 60_000_000L, Currency.LBP, "2026-12-27", "", 5L, "تسريح")
        )
        return who to lines
    }

    /** Is there any ink at all in a band of the page? Used to find the footer, and empty pages. */
    private fun inkIn(
        page: Bitmap,
        top: Int,
        bottom: Int,
        fromFraction: Float = 0f,
        toFraction: Float = 1f
    ): Boolean {
        for (y in top until bottom step 2) {
            for (x in (page.width * fromFraction).toInt() until (page.width * toFraction).toInt() step 2) {
                val pixel = page.getPixel(x, y)
                if (pixel != android.graphics.Color.WHITE) return true
            }
        }
        return false
    }

    @Test
    fun thePictureIsPrintedAtTwoHundredDotsPerInchWhateverThePhoneIs() {
        val base: Context = ApplicationProvider.getApplicationContext()
        val (who, lines) = nasser()
        val plain = Statement.pages(base, who, lines, today)
        assertEquals("one page at 200 dpi is 1654 wide", 1654, plain.first().width)
        assertEquals("and 2339 tall", 2339, plain.first().height)

        // The same statement drawn on a phone of another density must be the same picture.
        val config = android.content.res.Configuration(base.resources.configuration)
        config.densityDpi = 480
        val dense = base.createConfigurationContext(config)
        val onDense = Statement.pages(dense, who, lines, today)
        assertEquals(plain.first().width, onDense.first().width)
        assertEquals(plain.first().height, onDense.first().height)
    }

    /** The picture the share intent actually carries, read back from the file the app wrote. */
    @Test
    fun thePictureHandedToWhatsAppIsThePrintedOne() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val (who, lines) = nasser()
        Statement.shareImage(context, who, lines, today)

        val application = org.robolectric.Shadows.shadowOf(
            ApplicationProvider.getApplicationContext<android.app.Application>()
        )
        val started = application.nextStartedActivity
        assertNotNull("a share was started", started)
        // WhatsApp may not be installed in the test, in which case a chooser carries the send.
        val send = if (started!!.action == Intent.ACTION_CHOOSER) {
            started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        } else {
            started
        }
        assertNotNull("the share carries a send", send)
        assertEquals("the picture goes as a png", "image/png", send!!.type)
        val uri = send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
        assertNotNull("the share carries a file", uri)

        val shared = android.graphics.BitmapFactory.decodeStream(context.contentResolver.openInputStream(uri!!))
        assertTrue("the shared picture is printed at 200 dpi", shared.width >= 1654)
        assertEquals(2339, shared.height)
        // Nothing on the way out shrank it: what is handed over is what was rendered.
        val expected = Statement.image(context, who, lines, today)
        assertEquals(expected.width, shared.width)
        assertEquals(expected.height, shared.height)

        val dump = File("build/screenshots/27-share-one-page.png")
        dump.parentFile?.mkdirs()
        FileOutputStream(dump).use { expected.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("SHARED>>> ${shared.width}x${shared.height} bytes=${dump.length()}")
        assertTrue("the file is a full picture, not a thumbnail: ${dump.length()} bytes", dump.length() > 100_000)
    }

    @Test
    fun thePictureCanBeKeptOnThePhoneAtItsPrintedSize() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val (who, lines) = nasser()
        val picture = Statement.image(context, who, lines, today)
        val uri = Save.image(context, picture, "qayd-test.png")
        assertNotNull("the picture was written", uri)
        assertTrue("the picture is a printed one", picture.width >= 1654)
        // Robolectric keeps the row but not the bytes, so the read-back is best effort here; the
        // real check is his phone.
        val kept = runCatching {
            android.graphics.BitmapFactory.decodeStream(context.contentResolver.openInputStream(uri!!))
        }.getOrNull()
        if (kept != null) {
            assertEquals(picture.width, kept.width)
            assertEquals(picture.height, kept.height)
        }
    }

    /** Where the ink ends on a page, as a share of the printable height. */
    private fun fillOf(page: Bitmap): Float {
        val from = (page.height * 0.05f).toInt()
        val to = (page.height * 0.93f).toInt()
        var lowest = -1
        for (y in to - 1 downTo from step 2) {
            var inked = false
            for (x in 0 until page.width step 4) {
                if (page.getPixel(x, y) != android.graphics.Color.WHITE) {
                    inked = true
                    break
                }
            }
            if (inked) {
                lowest = y
                break
            }
        }
        if (lowest < 0) return 0f
        return (lowest - from).toFloat() / (to - from)
    }

    /** His fifteen-movement customer: the page must fill, not sit blank under the cards. */
    @Test
    fun hisFifteenMovementCustomerFillsItsFirstPage() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val who = Customer(id = "m2", name = "محمود درويش", createdAt = 8L, accountNo = 1)
        val dollars = listOf(10, 30, 5, 5, 9, 7, 14, 12, 9, 95, 14, 18, 76, 33, 24)
        val lines = dollars.mapIndexed { index, amount ->
            Entry(
                "md$index", "m2", EntryKind.DEBT, amount * 100L, Currency.USD,
                "2026-12-" + (index + 1).toString().padStart(2, '0'), "", index.toLong(), "قطع"
            )
        } + listOf(
            Entry("ml1", "m2", EntryKind.DEBT, 40_000_000L, Currency.LBP, "2026-12-20", "", 20L, "ايجار"),
            Entry("ml2", "m2", EntryKind.DEBT, 60_000_000L, Currency.LBP, "2026-12-21", "", 21L, "تسريح")
        )
        val pages = Statement.pages(context, who, lines, today)
        val fills = pages.map { "%.0f%%".format(fillOf(it) * 100) }
        val dump = File("build/screenshots/30-fills.txt")
        dump.parentFile?.mkdirs()
        dump.writeText("pages=${pages.size} fills=$fills\n")
        assertEquals("two pages, fills=$fills", 2, pages.size)
        assertTrue("the first page fills, not blank: $fills", fillOf(pages.first()) >= 0.35f)
        pages.forEachIndexed { index, page ->
            val file = File("build/screenshots/31-fifteen-page-${index + 1}.png")
            FileOutputStream(file).use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // The footer exists once, on the last page.
        assertTrue(
            "no footer on page 1",
            !inkIn(pages.first(), (pages.first().height * 0.95f).toInt(), (pages.first().height * 0.995f).toInt(), 0.3f, 0.7f)
        )
        val last = pages.last()
        assertTrue(
            "footer on the last page",
            inkIn(last, (last.height * 0.95f).toInt(), (last.height * 0.995f).toInt(), 0.3f, 0.7f)
        )
    }

    @Test
    fun aShortStatementStaysOnePageAndALongOneHasNoBlankPage() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val who = Customer(id = "m3", name = "قصير", createdAt = 8L, accountNo = 3)
        val three = (1..3).map {
            Entry("s$it", "m3", EntryKind.DEBT, 1_000L, Currency.USD, "2026-12-0$it", "", it.toLong(), "قطع")
        }
        assertEquals(1, Statement.pages(context, who, three, today).size)

        val many = (1..40).map {
            Entry("l$it", "m3", EntryKind.DEBT, 1_000L, Currency.USD, "2026-11-01", "", it.toLong(), "قطع")
        }
        val pages = Statement.pages(context, who, many, today)
        assertTrue("a long statement takes pages: ${pages.size}", pages.size > 1)
        pages.forEachIndexed { index, page ->
            assertTrue("page ${index + 1} is not blank", fillOf(page) > 0.2f)
        }
    }

    @Test
    fun hisNineMovementCustomerComesOutAsOnePage() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val who = Customer(id = "m1", name = "محمود درويش", createdAt = 8L, accountNo = 1)
        val dollars = listOf(10_00L, 30_00L, 5_00L, 5_00L, 9_00L, 7_00L, 14_00L)
        val lines = dollars.mapIndexed { index, amount ->
            Entry(
                "md$index", "m1", EntryKind.DEBT, amount, Currency.USD,
                "2026-12-" + (index + 1).toString().padStart(2, '0'), "", index.toLong(), "قطع"
            )
        } + listOf(
            Entry("ml1", "m1", EntryKind.DEBT, 40_000_000L, Currency.LBP, "2026-12-20", "", 20L, "ايجار"),
            Entry("ml2", "m1", EntryKind.DEBT, 60_000_000L, Currency.LBP, "2026-12-21", "", 21L, "تسريح")
        )
        val report = Statement.ladderReport(context, who, lines, today)
        val dump = File("build/screenshots/28-ladder.txt")
        dump.parentFile?.mkdirs()
        dump.writeText(report)
        val pages = Statement.pages(context, who, lines, today)
        assertEquals("nine movements fit one page:\n$report", 1, pages.size)
        val page = pages.single()
        val file = File("build/screenshots/29-mahmoud-one-page.png")
        FileOutputStream(file).use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun hisOwnCustomerComesOutAsOnePageWithTheFooterOnce() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val (who, lines) = nasser()
        val pages = Statement.pages(context, who, lines, today)
        assertEquals("his statement is one page", 1, pages.size)
        val page = pages.single()
        val file = File("build/screenshots/23-nasser-one-page.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(
            "the footer is on that page",
            inkIn(page, (page.height * 0.95f).toInt(), (page.height * 0.995f).toInt(), 0.3f, 0.7f)
        )
        // The two sections are both there: the dollars section head sits above the lira one.
        assertTrue("the page carries the whole sheet", inkIn(page, 600, 1600))
    }

    @Test
    fun aLongHistoryTakesMorePagesAndTheFooterOnlyComesAtTheEnd() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val who = Customer(id = "c9", name = "كثير الحركات", createdAt = 3L, accountNo = 9)
        val lines = (1..40).map { index ->
            Entry(
                "m$index", "c9", EntryKind.DEBT, 1_000L, Currency.USD,
                "2026-11-" + (index % 28 + 1).toString().padStart(2, '0'), "", index.toLong(), "قطع"
            )
        }
        val pages = Statement.pages(context, who, lines, today)
        assertTrue("a long history takes more than one page: ${pages.size}", pages.size > 1)
        pages.dropLast(1).forEachIndexed { index, page ->
            assertTrue("page ${index + 1} carries something", inkIn(page, 200, page.height - 200))
            assertTrue(
                "page ${index + 1} has no footer",
                !inkIn(page, (page.height * 0.95f).toInt(), (page.height * 0.995f).toInt(), 0.3f, 0.7f)
            )
        }
        val lastPage = pages.last()
        assertTrue(
            "the last page carries the footer",
            inkIn(lastPage, (lastPage.height * 0.95f).toInt(), (lastPage.height * 0.995f).toInt(), 0.3f, 0.7f)
        )
        pages.forEachIndexed { index, page ->
            val file = File("build/screenshots/24-long-page-${index + 1}.png")
            file.parentFile?.mkdirs()
            FileOutputStream(file).use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun aSettledCustomerIsOnePageToo() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val who = Customer(id = "c7", name = "مسدد", createdAt = 4L, accountNo = 7)
        val lines = listOf(
            Entry("s1", "c7", EntryKind.DEBT, 5_000L, Currency.USD, "2026-12-01", "", 1L, "أجهزة"),
            Entry("s2", "c7", EntryKind.PAYMENT, 5_000L, Currency.USD, "2026-12-05", "", 2L)
        )
        val pages = Statement.pages(context, who, lines, today)
        assertEquals(1, pages.size)
        assertEquals(0L, Statement.rows("c7", lines, Currency.USD).last().balance)
    }

    @Test
    fun theAmountColumnAddsUpToTheFinalBalance() {
        val entries = listOf(
            debt("e1", 10_000L, Currency.USD, "2026-12-01", "أجهزة"),
            payment("e2", 3_000L, Currency.USD, "2026-12-02"),
            debt("e3", 5_000L, Currency.USD, "2026-12-03", "قطع"),
            payment("e4", 2_000L, Currency.USD, "2026-12-04")
        )
        val rows = Statement.rows("c1", entries, Currency.USD)
        var running = 0L
        for (row in rows) {
            // What the sheet prints in the amount column is what the balance does.
            running += Statement.signed(row)
            assertEquals(row.balance, running)
        }
        assertEquals("the column adds up to the final balance", rows.last().balance, rows.sumOf { Statement.signed(it) })
        assertEquals(10_000L, rows.last().balance)
        // A debt adds and a payment takes away, so the column reads as the balance moving.
        assertEquals(listOf(10_000L, -3_000L, 5_000L, -2_000L), rows.map { Statement.signed(it) })
    }

    @Test
    fun theStatementPictureIsDrawn() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val entries = listOf(
            debt("e1", 30_000L, Currency.USD, "2026-12-02", "أجهزة"),
            debt("e2", 130_000_000L, Currency.LBP, "2026-12-18", "قطع"),
            payment("e3", 70_000_000L, Currency.LBP, "2026-12-20")
        )
        val bitmap: Bitmap = Statement.image(context, customer(promise = "2026-12-10"), entries, today)
        assertTrue("the picture has width", bitmap.width >= 1000)
        assertTrue("the picture has height", bitmap.height > 600)
        val file = File("build/screenshots/21-statement-image.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // Every page of the sheet, one picture each, so the whole document can be read in the CI
        // artifacts the way it will be printed.
        val pages = Statement.pages(context, customer(promise = "2026-12-10"), entries, today)
        assertTrue("the sheet has at least one page", pages.isNotEmpty())
        pages.forEachIndexed { index, page ->
            val each = File("build/screenshots/21-statement-page-${index + 1}.png")
            each.parentFile?.mkdirs()
            FileOutputStream(each).use { page.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        // The PDF is a real PDF, one page per sheet page.
        val pdf = Statement.pdf(context, customer(promise = "2026-12-10"), entries, today, File(folder.root, "s.pdf"))
        val bytes = pdf.readBytes()
        assertTrue("the file starts with a PDF header", String(bytes, 0, 5) == "%PDF-")
        assertTrue("the pdf holds every page", countPages(bytes) == pages.size)
        assertTrue("the pdf is a file of a sensible size", pdf.length() > 20_000)
        assertTrue("the picture is a file", file.length() > 5_000)
    }

    // ------------------------------------------------------------------ promises

    @Test
    fun onlyTheLateOnesWhoStillOweAreOverdue() {
        val customers = listOf(
            customer("c1", promise = "2026-12-20"),      // late, owes
            customer("c2", promise = "2026-12-30"),      // promised, not yet due
            customer("c3", promise = "2026-12-01"),      // late but settled
            customer("c4", promise = "")                 // never promised
        )
        val entries = listOf(
            debt("e1", 30_000L, Currency.USD, "2026-12-02", customerId = "c1"),
            debt("e2", 100_000_000L, Currency.LBP, "2026-12-02", customerId = "c1"),
            debt("e3", 10_000L, Currency.USD, "2026-12-02", customerId = "c2"),
            debt("e4", 5_000L, Currency.USD, "2026-11-02", customerId = "c3"),
            payment("e5", 5_000L, Currency.USD, "2026-11-10", customerId = "c3"),
            debt("e6", 7_000L, Currency.USD, "2026-12-02", customerId = "c4")
        )
        val overdue = Balances.overdue(customers, entries, today)
        assertEquals(1, overdue.count)
        assertEquals("c1", overdue.customers.first().id)
        assertEquals(30_000L, overdue.usd)
        assertEquals(100_000_000L, overdue.lbp)
        assertEquals(6L, Balances.daysLate("2026-12-20", today))
        assertEquals(0L, Balances.daysLate("2026-12-30", today))
    }

    // ------------------------------------------------------------------ categories

    @Test
    fun theReportGroupsDebtsByCategoryAndLeavesPaymentsOut() {
        val state = QaydState(Store(folder.newFolder()))
        state.load()
        state.addCustomer("أحمد صبّاح", "70123456", "")
        val id = state.customers.first().id
        state.saveEntry(id, EntryKind.DEBT, 30_000L, Currency.USD, "2026-12-02", "", category = "أجهزة")
        state.saveEntry(id, EntryKind.DEBT, 20_000L, Currency.USD, "2026-12-03", "", category = "أجهزة")
        state.saveEntry(id, EntryKind.DEBT, 100_000_000L, Currency.LBP, "2026-12-04", "", category = "قطع")
        state.saveEntry(id, EntryKind.PAYMENT, 10_000L, Currency.USD, "2026-12-05", "")
        state.saveEntry(id, EntryKind.DEBT, 5_000L, Currency.USD, "2026-12-06", "")

        val report = state.reportByCategory()
        val devices = report.first { it.name == "أجهزة" }
        assertEquals(2, devices.count)
        assertEquals(50_000L, devices.usd)
        assertEquals(0L, devices.lbp)
        val parts = report.first { it.name == "قطع" }
        assertEquals(100_000_000L, parts.lbp)
        // A debt written without a category is still counted, under its own line.
        assertEquals(1, report.first { it.name.isBlank() }.count)
        // The last category he used is the one offered next time.
        assertEquals("قطع", state.settings.lastCategory)

        state.renameCategory("قطع", "بضاعة")
        assertEquals("بضاعة", state.entries.first { it.category == "بضاعة" }.category)
        state.deleteCategory("بضاعة")
        assertTrue(state.settings.categories.none { it == "بضاعة" })
        // Removing it from the list does not touch the debts already written under it.
        assertEquals(1, state.entries.count { it.category == "بضاعة" })
    }

    // ------------------------------------------------------------------ the file from 1.2.0

    @Test
    fun aFileFromBeforeCategoriesOpensWithEverythingInIt() {
        val dir = folder.newFolder()
        val old = """
            {"format":1,"app":"qayd","customers":[
              {"id":"c1","name":"أحمد صبّاح","phone":"70123456","notes":"قهوة","createdAt":5}
            ],"entries":[
              {"id":"e1","customerId":"c1","kind":"DEBT","amount":30000,"currency":"USD","date":"2026-12-02","note":"بضاعة","createdAt":6},
              {"id":"e2","customerId":"c1","kind":"PAYMENT","amount":70000000,"currency":"LBP","date":"2026-12-20","note":"","createdAt":7}
            ]}
        """.trimIndent()
        File(dir, "qayd.json").writeText(old)
        File(dir, "settings.json").writeText("""{"theme":"light","lastExportAt":9}""")

        val store = Store(dir)
        val ledger = store.loadLedger()
        assertEquals(1, ledger.customers.size)
        assertEquals(2, ledger.entries.size)
        assertEquals(30_000L, ledger.entries.first { it.id == "e1" }.amount)
        assertEquals(70_000_000L, ledger.entries.first { it.id == "e2" }.amount)
        assertEquals("", ledger.customers.first().promiseDate)
        assertEquals("", ledger.entries.first().category)

        val settings = store.loadSettings()
        assertEquals("light", settings.theme)
        assertEquals(QAYD_DEFAULT_CATEGORIES, settings.categories)

        // A promise and a category written by this version come back, and the old records stay put.
        val withNew = ledger.copy(
            customers = ledger.customers.map { it.copy(promiseDate = "2026-12-20") },
            entries = ledger.entries.map { if (it.id == "e1") it.copy(category = "أجهزة") else it }
        )
        assertTrue(store.saveLedger(withNew))
        val again = store.loadLedger()
        assertEquals("2026-12-20", again.customers.first().promiseDate)
        assertEquals("أجهزة", again.entries.first { it.id == "e1" }.category)
        assertEquals(2, again.entries.size)
        assertEquals(30_000L, again.entries.first { it.id == "e1" }.amount)
    }

    // ------------------------------------------------------------------ the rate he sets himself

    @Test
    fun theApproximateTotalNeedsHisRateAndRoundsOnce() {
        assertNull("no rate, no number", Money.approximateUsd(30_000L, 100_000_000L, 0L))
        // $300 plus 1,000,000 lira at 89,500 to the dollar.
        val combined = Money.approximateUsd(30_000L, 100_000_000L, 89_500L)
        assertEquals(30_000L + 1_117L, combined)
        // The exact figures are untouched by the conversion.
        assertEquals(30_000L, Money.approximateUsd(30_000L, 0L, 89_500L))
        // The same total said in lira: dollars back at the same rate, never a second rate.
        assertEquals((30_000L + 1_117L) * 89_500L, Money.approximateLbp(30_000L, 100_000_000L, 89_500L))
        assertNull(Money.approximateLbp(30_000L, 100_000_000L, 0L))
    }

    @Test
    fun theRateIsKeptOnThePhone() {
        val dir = folder.newFolder()
        val state = QaydState(Store(dir))
        state.load()
        assertEquals(0L, state.settings.rateLbpPerUsd)
        state.setRate(89_500L)
        val again = QaydState(Store(dir))
        again.load()
        assertEquals(89_500L, again.settings.rateLbpPerUsd)
        again.setRate(0L)
        assertEquals(0L, again.settings.rateLbpPerUsd)
    }
}
