package lb.kiral.qayd.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import lb.kiral.qayd.Currency
import lb.kiral.qayd.EntryKind
import lb.kiral.qayd.QaydApp
import lb.kiral.qayd.QaydState
import lb.kiral.qayd.ReportPeriod
import lb.kiral.qayd.Route
import lb.kiral.qayd.Sound
import lb.kiral.qayd.Tab
import lb.kiral.qayd.data.Store
import lb.kiral.qayd.data.SyncConflict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONArray
import org.json.JSONObject
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The three places, the customer card and the entry screen, drawn and driven in the JVM: each one is
 * rendered with a real ledger in it and kept as a picture, and the flows that matter are walked from
 * the first tap to the saved row.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun seeded(extra: Int = 0): QaydState {
        val dir = File(System.getProperty("java.io.tmpdir"), "qayd-test-" + System.nanoTime())
        dir.mkdirs()
        val state = QaydState(Store(dir))
        state.load()
        state.addCustomer("أحمد صبّاح", "70123456", "صاحب محل قهوة")
        state.addCustomer("علي حسن", "03987654", "")
        state.addCustomer("مروان خليل", "", "يشتري بالجملة")
        state.addCustomer("سامي ناصر", "71555000", "")
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        val ali = state.customers.first { it.name == "علي حسن" }.id
        val marwan = state.customers.first { it.name == "مروان خليل" }.id
        state.saveEntry(ahmed, EntryKind.DEBT, 30_000L, Currency.USD, "2026-12-02", "بضاعة")
        state.saveEntry(ahmed, EntryKind.DEBT, 20_000L, Currency.USD, "2026-12-10", "شاحن")
        state.saveEntry(ahmed, EntryKind.PAYMENT, 10_000L, Currency.USD, "2026-12-15", "")
        state.saveEntry(ahmed, EntryKind.DEBT, 130_000_000L, Currency.LBP, "2026-12-18", "بطارية")
        state.saveEntry(ahmed, EntryKind.PAYMENT, 70_000_000L, Currency.LBP, "2026-12-20", "دفعة أولى")
        state.saveEntry(ali, EntryKind.DEBT, 12_000L, Currency.USD, "2026-12-21", "")
        state.saveEntry(marwan, EntryKind.DEBT, 240_000_000L, Currency.LBP, "2026-12-22", "هواتف")
        repeat(extra) { index ->
            state.addCustomer("زبون إضافي ${index + 1}", "0310${1000 + index}", "")
            val id = state.customers.first { it.name == "زبون إضافي ${index + 1}" }.id
            state.saveEntry(id, EntryKind.DEBT, 5000L + index * 1500L, Currency.USD, "2026-12-1${index % 9}", "")
        }
        // The owner's account, as the server describes it: all three grants on.
        state.seedPermissions(canDiscount = true, canCredit = true, canManageProducts = true)
        state.message = null
        return state
    }

    /** Draws the screen the way the phone would, into a PNG the build keeps as evidence. */
    private fun shot(name: String) {
        compose.waitForIdle()
        val view: View = compose.activity.window.decorView
        if (view.width == 0 || view.height == 0) {
            val density = compose.activity.resources.displayMetrics.density
            val width = (411 * density).toInt()
            val height = (891 * density).toInt()
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, width, height)
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        val file = File("build/screenshots/$name.png")
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("screenshot $name is empty", file.length() > 1024)
    }

    @Test
    fun theShelfOfTheShop() {
        val state = seeded()
        state.saveProduct(
            lb.kiral.qayd.Product(
                id = "p1", name = "كيس رز ٥ كيلو", barcode = "6291041500213",
                unit = lb.kiral.qayd.ProductUnit.PIECE, category = "مواد غذائية",
                priceUsd = 550L, priceLbp = 48950000L, createdAt = 1L
            )
        )
        state.saveProduct(
            lb.kiral.qayd.Product(
                id = "p2", name = "تصليح شاشة", unit = lb.kiral.qayd.ProductUnit.SERVICE,
                category = "تصليح", priceUsd = 1500L, createdAt = 2L
            )
        )
        state.saveProduct(
            lb.kiral.qayd.Product(
                id = "p3", name = "شاحن تايب سي", barcode = "6291041500999", category = "أجهزة",
                priceUsd = 800L, priceLbp = 71200000L, createdAt = 3L
            )
        )
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { lb.kiral.qayd.ui.ProductsScreen(state) } } }
        compose.waitForIdle()
        compose.onNodeWithText("كيس رز", substring = true).assertExists()
        compose.onNodeWithText("تصليح شاشة", substring = true).assertExists()
        shot("68-products")
    }

    @Test
    fun addingAProduct() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { lb.kiral.qayd.ui.ProductFormScreen(state, null) } } }
        compose.waitForIdle()
        compose.onNodeWithTag("product-name").assertExists()
        compose.onNodeWithTag("product-save").assertExists()
        shot("69-product-form")
    }

    @Test
    fun theHomePlace() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { HomeShell(state) } } }
        shot("01-home-dark")
        compose.onNodeWithText("$520", substring = true).assertExists()
        compose.onNodeWithText("3,000,000", substring = true).assertExists()
        compose.onNodeWithText("3 مدينون", substring = true).assertExists()
        compose.onNodeWithText("آخر الحركات", substring = true).assertExists()
        // The newest movement in the shop, with the customer it belongs to.
        compose.onNodeWithText("مروان خليل", substring = true).assertExists()
    }

    @Test
    fun theHomePlaceInLightAndInPureBlack() {
        val state = seeded()
        var mode by mutableStateOf(ThemeMode.LIGHT)
        compose.setContent { QaydTheme(mode) { AppBackground { HomeShell(state) } } }
        shot("02-home-light")
        compose.runOnIdle { mode = ThemeMode.OLED }
        shot("03-home-oled")
    }

    @Test
    fun theCustomersPlace() {
        val state = seeded()
        state.tab = Tab.CUSTOMERS
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { HomeShell(state) } } }
        shot("04-customers-dark")
        compose.onNodeWithText("أحمد صبّاح", substring = true).assertExists()
        compose.onNodeWithText("4 زبائن", substring = true).assertExists()
    }

    @Test
    fun theDebtsPlaceAndItsCurrencyFilter() {
        val state = seeded()
        state.tab = Tab.DEBTS
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { HomeShell(state) } } }
        shot("05-debts-dark")
        compose.onNodeWithText("7 حركات", substring = true).assertExists()

        compose.onNodeWithTag("filter-lbp").performClick()
        compose.waitForIdle()
        assertEquals(Currency.LBP, state.currencyFilter)
        shot("06-debts-lbp")
        compose.onNodeWithText("3 حركات", substring = true).assertExists()
        compose.onNodeWithText("+$300", substring = true).assertDoesNotExist()

        compose.onNodeWithTag("filter-all").performClick()
        compose.waitForIdle()
        assertNull(state.currencyFilter)
    }

    @Test
    fun theDebtsPlaceInLightAndInPureBlack() {
        val state = seeded()
        state.tab = Tab.DEBTS
        var mode by mutableStateOf(ThemeMode.LIGHT)
        compose.setContent { QaydTheme(mode) { AppBackground { HomeShell(state) } } }
        shot("19-debts-light")
        compose.runOnIdle { mode = ThemeMode.OLED }
        shot("20-debts-oled")
    }

    @Test
    fun theCustomerCard() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        var mode by mutableStateOf(ThemeMode.DARK)
        compose.setContent { QaydTheme(mode) { AppBackground { CustomerScreen(state, ahmed) } } }
        shot("07-customer-dark")
        compose.onNodeWithTag("balance-usd").assertExists()
        compose.onNodeWithTag("balance-lbp").assertExists()
        // Three labelled figures per currency, not a line he has to work out in his head.
        compose.onAllNodesWithText("عليه").assertCountEquals(2)
        compose.onAllNodesWithText("دفع").assertCountEquals(2)
        compose.onAllNodesWithText("الباقي").assertCountEquals(2)
        compose.onNode(hasText("500", substring = true) and hasAnyAncestor(hasTestTag("balance-usd"))).assertExists()
        compose.onNode(hasText("100", substring = true) and hasAnyAncestor(hasTestTag("balance-usd"))).assertExists()
        compose.onNode(hasText("400", substring = true) and hasAnyAncestor(hasTestTag("balance-usd"))).assertExists()
        compose.onNode(hasText("1,300,000", substring = true) and hasAnyAncestor(hasTestTag("balance-lbp"))).assertExists()
        compose.onNode(hasText("700,000", substring = true) and hasAnyAncestor(hasTestTag("balance-lbp"))).assertExists()
        compose.onNode(hasText("600,000", substring = true) and hasAnyAncestor(hasTestTag("balance-lbp"))).assertExists()
        compose.onNodeWithText("− 700,000", substring = true).assertDoesNotExist()
        compose.runOnIdle { mode = ThemeMode.OLED }
        shot("17-customer-oled")
        compose.runOnIdle { mode = ThemeMode.LIGHT }
        shot("18-customer-light")
    }

    @Test
    fun theEntryScreenAndItsCalendar() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { EntryFormScreen(state, Route.Form(ahmed, EntryKind.DEBT)) } } }
        compose.onNodeWithTag("key-5").performClick()
        compose.onNodeWithTag("key-0").performClick()
        compose.onNodeWithTag("key-00").performClick()
        shot("08-debt-dark")
        compose.onNodeWithTag("date-row").performClick()
        shot("09-calendar-dark")
    }

    @Test
    fun theMenuOfTheApp() {
        val state = seeded()
        state.showMenu = true
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { HomeShell(state) } } }
        shot("10-menu-dark")
        compose.onNodeWithText("تصدير نسخة احتياطية", substring = true).assertExists()
    }

    @Test
    fun theBandWithALongListRunningUnderIt() {
        val state = seeded(extra = 10)
        state.tab = Tab.CUSTOMERS
        var mode by mutableStateOf(ThemeMode.DARK)
        compose.setContent { QaydTheme(mode) { AppBackground { HomeShell(state) } } }
        // Scroll with the clock running, then freeze it for the picture: the pull-to-refresh
        // indicator needs frames of its own, so a frozen clock cannot drive the scroll.
        compose.onNodeWithTag("customers-list").performScrollToIndex(7)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1000)
        shot("11-customers-scrolled-dark")
        compose.runOnIdle { mode = ThemeMode.OLED }
        shot("12-customers-scrolled-oled")
        compose.mainClock.autoAdvance = true
        compose.runOnIdle { mode = ThemeMode.LIGHT }
        compose.waitForIdle()
        shot("13-customers-scrolled-light")
    }

    @Test
    fun aNewCustomerIsWrittenAndShown() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        val before = state.customers.size
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithTag("fab-new-customer").performClick()
        compose.onNodeWithTag("field-name").performTextInput("حسين درويش")
        compose.onNodeWithTag("field-phone").performTextInput("71333444")
        compose.onNodeWithTag("save-customer").performClick()
        compose.waitForIdle()
        assertEquals(before + 1, state.customers.size)
        assertTrue(state.customers.any { it.name == "حسين درويش" && it.phone == "71333444" })
        compose.onNodeWithText("حسين درويش", substring = true).assertExists()
    }

    @Test
    fun aDebtIsAddedFromTheKeypadAndShowsInHisBalance() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("سامي ناصر", substring = true).performClick()
        compose.onNodeWithTag("add-debt").performClick()
        listOf("1", "2", "3", "00").forEach { compose.onNodeWithTag("key-$it").performClick() }
        compose.onNodeWithTag("currency-LBP").performClick()
        compose.onNodeWithTag("save-entry").performClick()
        compose.waitForIdle()
        val sami = state.customers.first { it.name == "سامي ناصر" }.id
        val saved = state.entries.filter { it.customerId == sami }
        assertEquals(1, saved.size)
        assertEquals(1_230_000L, saved.first().amount)
        assertEquals(Currency.LBP, saved.first().currency)
        compose.onNodeWithText("+12,300 ل.ل", substring = true).assertExists()
    }

    @Test
    fun aPaymentBringsTheBalanceDown() {
        val state = seeded()
        val ali = state.customers.first { it.name == "علي حسن" }.id
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("علي حسن", substring = true).performClick()
        compose.onNodeWithTag("add-payment").performClick()
        listOf("5", "0").forEach { compose.onNodeWithTag("key-$it").performClick() }
        compose.onNodeWithTag("save-entry").performClick()
        compose.waitForIdle()
        assertEquals(12000L - 5000L, state.entries.filter { it.customerId == ali }.sumOf {
            if (it.kind == EntryKind.DEBT) it.amount else -it.amount
        })
        compose.onNodeWithText("70", substring = true).assertExists()
    }

    @Test
    fun theSheetsHeTypesIntoStayAboveTheKeyboard() {
        val state = seeded(extra = 6)
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        // Whose debt this is: a search field over a list that has to scroll in the space left.
        compose.onNodeWithTag("nav-debts").performClick()
        compose.onNodeWithTag("fab-add-debt").performClick()
        compose.onNodeWithTag("picker-search").performTextInput("زبون")
        shot("15-picker-sheet-dark")
        compose.onNodeWithText("زبون إضافي 1", substring = true).performClick()
        compose.waitForIdle()
        compose.runOnIdle { state.back() }
        compose.waitForIdle()
        // A new customer: the sheet scrolls while the name field is being written.
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithTag("fab-new-customer").performClick()
        compose.onNodeWithTag("field-name").performTextInput("حسين")
        compose.onNodeWithTag("field-notes").performTextInput("يفتح المحل عند السابعة")
        shot("16-customer-sheet-dark")
    }

    @Test
    fun aDebtAddedFromTheDebtsPlaceLandsInTheList() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-debts").performClick()
        compose.onNodeWithTag("fab-add-debt").performClick()
        compose.onNodeWithText("سامي ناصر", substring = true).performClick()
        listOf("7", "5", "0").forEach { compose.onNodeWithTag("key-$it").performClick() }
        compose.onNodeWithTag("save-entry").performClick()
        compose.waitForIdle()
        val sami = state.customers.first { it.name == "سامي ناصر" }.id
        assertEquals(1, state.entries.count { it.customerId == sami })
        // He came from الديون, so saving puts him back there with the new movement in the list.
        assertEquals(Tab.DEBTS, state.tab)
        compose.onNodeWithTag("debts-list").assertExists()
        compose.onNodeWithText("8 حركات", substring = true).assertExists()
        shot("14-debts-after-add-dark")
    }

    @Test
    fun theStatementOfACustomer() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        state.entries.firstOrNull { it.customerId == ahmed && it.kind == EntryKind.DEBT }?.let { first ->
            state.saveEntry(ahmed, EntryKind.DEBT, first.amount, first.currency, first.date, first.note, first.id, category = "أجهزة")
        }
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("أحمد صبّاح", substring = true).performClick()
        compose.onNodeWithTag("open-statement").performClick()
        compose.waitForIdle()
        assertTrue(state.route is Route.Statement)
        compose.onNodeWithTag("statement").assertExists()
        // The preview is the sheet itself, page by page.
        compose.onNodeWithTag("statement-page-1").assertExists()
        compose.onNodeWithTag("share-image").assertExists()
        compose.onNodeWithTag("share-pdf").assertExists()
        compose.onNodeWithTag("share-text").assertExists()
        shot("22-statement-dark")
    }

    @Test
    fun aPromiseThatPassedShowsOnTheHomePage() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        state.setPromise(ahmed, "2026-12-10")
        assertEquals("2026-12-10", state.customers.first { it.id == ahmed }.promiseDate)
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("overdue-card").assertExists()
        compose.onNodeWithText("وعود متأخرة", substring = true).assertExists()
        shot("23-home-overdue-dark")
        compose.onNodeWithTag("overdue-card").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("overdue-" + ahmed).assertExists()
        shot("24-overdue-sheet-dark")
        compose.onNodeWithTag("overdue-" + ahmed).performClick()
        compose.waitForIdle()
        assertTrue(state.route is Route.Customer)
    }

    @Test
    fun aCategoryIsChosenForADebt() {
        val state = seeded()
        val sami = state.customers.first { it.name == "سامي ناصر" }.id
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("سامي ناصر", substring = true).performClick()
        compose.onNodeWithTag("add-debt").performClick()
        compose.onNodeWithTag("category-أجهزة").performClick()
        listOf("4", "0").forEach { compose.onNodeWithTag("key-$it").performClick() }
        shot("25-entry-category-dark")
        compose.onNodeWithTag("save-entry").performClick()
        compose.waitForIdle()
        val saved = state.entries.first { it.customerId == sami }
        assertEquals("أجهزة", saved.category)
        assertEquals("أجهزة", state.settings.lastCategory)
    }

    @Test
    fun theReportOfCategories() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        val ali = state.customers.first { it.name == "علي حسن" }.id
        // The report opens on this month, so the movements are dated against today rather than a
        // fixed day that falls out of the month as the calendar moves.
        // Today is the first of a month for part of every month, so subtracting days can land in
        // the previous one: the movements stay on today.
        val recent = java.time.LocalDate.now().toString()
        val older = recent
        state.saveEntry(ahmed, EntryKind.DEBT, 30_000L, Currency.USD, recent, "بضاعة", category = "أجهزة")
        state.saveEntry(ahmed, EntryKind.DEBT, 20_000L, Currency.USD, older, "شاحن", category = "أجهزة")
        state.saveEntry(ali, EntryKind.DEBT, 12_000L, Currency.USD, recent, "", category = "قطع")
        state.tab = Tab.REPORTS
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.waitForIdle()
        compose.onNodeWithTag("reports").assertExists()
        compose.onNodeWithTag("report-summary").assertExists()
        compose.onNodeWithText("محصّل هذا الشهر", substring = true).assertExists()
        compose.onNodeWithTag("reports").performScrollToNode(hasText("قطع", substring = true))
        compose.waitForIdle()
        compose.onNodeWithText("قطع", substring = true).assertExists()
        compose.onNodeWithTag("reports").performScrollToNode(hasTestTag("report-months"))
        compose.waitForIdle()
        compose.onNodeWithTag("report-months").assertExists()
        shot("33-reports-months-dark")
        compose.onNodeWithTag("reports").performScrollToNode(hasText("أجهزة", substring = true))
        compose.waitForIdle()
        compose.onNodeWithText("أجهزة", substring = true).assertExists()
        // The period filter is three chips, and the month one is the one it opens on.
        compose.onNodeWithTag("period-month").performClick()
        assertEquals(ReportPeriod.MONTH, state.reportPeriod)
        compose.onNodeWithTag("period-all").performClick()
        assertEquals(ReportPeriod.ALL, state.reportPeriod)
        shot("26-reports-dark")
    }

    @Test
    fun theReportsPlaceInLightAndInPureBlack() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        state.saveEntry(ahmed, EntryKind.DEBT, 30_000L, Currency.USD, "2026-12-02", "بضاعة", category = "أجهزة")
        state.tab = Tab.REPORTS
        state.theme = ThemeMode.LIGHT
        compose.setContent { QaydTheme(ThemeMode.LIGHT) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        shot("28-reports-light")
        compose.runOnIdle { state.theme = ThemeMode.OLED }
        shot("29-reports-oled")
    }

    @Test
    fun theFourthPlaceIsOnTheBar() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-reports").assertExists()
        compose.onNodeWithTag("nav-reports").performClick()
        compose.waitForIdle()
        assertEquals(Tab.REPORTS, state.tab)
        compose.onNodeWithTag("reports").assertExists()
    }

    @Test
    fun aMovementRowShowsItsCategory() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("أحمد صبّاح", substring = true).performClick()
        compose.onNodeWithTag("add-debt").performClick()
        compose.onNodeWithTag("category-أجهزة").performClick()
        listOf("7", "5").forEach { compose.onNodeWithTag("key-$it").performClick() }
        compose.onNodeWithTag("save-entry").performClick()
        compose.waitForIdle()
        // «دين · أجهزة · 26/12/2026» on the row itself, and the payment row carries a dash.
        compose.onNodeWithText("دين · أجهزة", substring = true).assertExists()
        // Two payments on his card, both without a category, both showing the dash.
        compose.onAllNodesWithText("دفعة · —", substring = true).assertCountEquals(2)
        shot("30-customer-row-category-dark")
    }

    @Test
    fun theSplashPageOpensInDark() {
        compose.mainClock.autoAdvance = false
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { SplashScreen(onDone = {}) } } }
        compose.mainClock.advanceTimeBy(1700)
        shot("31-splash-dark")
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun theSplashPageOpensInLight() {
        compose.mainClock.autoAdvance = false
        compose.setContent { QaydTheme(ThemeMode.LIGHT) { AppBackground { SplashScreen(onDone = {}) } } }
        compose.mainClock.advanceTimeBy(1700)
        shot("32-splash-light")
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun searchFromTheTopFindsByPhone() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithContentDescription("بحث").performClick()
        compose.waitForIdle()
        assertEquals(Tab.CUSTOMERS, state.tab)
        assertTrue(state.searchOpen)
        compose.onNodeWithTag("search-field").performTextInput("03987654")
        compose.waitForIdle()
        compose.onNodeWithText("علي حسن", substring = true).assertExists()
        compose.onNodeWithText("أحمد صبّاح", substring = true).assertDoesNotExist()
        shot("27-search-dark")
    }

    @Test
    fun theWordReachesBothItsEdgesAtALargeFontScale() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            // The phone's font set as large as it goes: the word is a picture, so it cannot grow.
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) {
                QaydTheme(ThemeMode.DARK) { AppBackground { SplashScreen(onDone = {}) } }
            }
        }
        compose.mainClock.advanceTimeBy(1_700)
        val picture = frame()
        shot("34-splash-fontscale-dark")
        assertWordReachesItsEdges(picture, "large font")
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun theWordReachesBothItsEdgesOnANarrowPhone() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            QaydTheme(ThemeMode.DARK) {
                AppBackground {
                    Box(Modifier.width(300.dp).fillMaxHeight()) { SplashScreen(onDone = {}) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_700)
        val picture = frame()
        shot("35-splash-narrow-dark")
        assertWordReachesItsEdges(picture, "narrow phone")
        compose.mainClock.autoAdvance = true
    }

    /**
     * The word's ink has to reach both ends of its own box, with the screen still around it: a word
     * that wrapped, shrank away or got clipped leaves an empty band on one side.
     */
    private fun assertWordReachesItsEdges(picture: Bitmap, label: String) {
        val bounds = compose.onNodeWithTag("splash-word").getBoundsInRoot()
        val density = compose.activity.resources.displayMetrics.density
        val left = (bounds.left.value * density).toInt()
        val right = (bounds.right.value * density).toInt()
        val top = (bounds.top.value * density).toInt()
        val bottom = (bounds.bottom.value * density).toInt()
        val backdrop = picture.getPixel(2, 2)
        var firstInk = -1
        var lastInk = -1
        for (x in left until right) {
            for (y in top until bottom) {
                val p = picture.getPixel(x, y)
                val gap = Math.abs(android.graphics.Color.red(p) - android.graphics.Color.red(backdrop)) +
                    Math.abs(android.graphics.Color.green(p) - android.graphics.Color.green(backdrop)) +
                    Math.abs(android.graphics.Color.blue(p) - android.graphics.Color.blue(backdrop))
                if (gap > 24) {
                    if (firstInk < 0) firstInk = x
                    lastInk = x
                    break
                }
            }
        }
        val width = right - left
        assertTrue("$label: the word is drawn at all", firstInk >= 0)
        assertTrue("$label: ink starts ${firstInk - left} of $width", firstInk - left < width / 6)
        assertTrue("$label: ink ends ${right - lastInk} of $width from the edge", right - lastInk < width / 6)
        assertTrue("$label: the word stays inside the screen", left > 0 && right < picture.width)
    }

    @Test
    fun theRateIsSetFromSettingsAndShowsAsOneQuietLine() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("approx-total").assertDoesNotExist()
        compose.onNodeWithContentDescription("المزيد").performClick()
        compose.onNodeWithText("سعر صرف الدولار", substring = true).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("rate-field").performTextInput("89500")
        shot("36-rate-sheet-dark")
        compose.onNodeWithTag("save-rate").performClick()
        compose.waitForIdle()
        assertEquals(89_500L, state.settings.rateLbpPerUsd)
        compose.onNodeWithTag("approx-total").assertExists()
        compose.onNodeWithText("≈ المجموع", substring = true).assertExists()
        shot("37-home-approx-dark")
        // The customer card carries the same quiet line, and the statement carries none.
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("أحمد صبّاح", substring = true).performClick()
        compose.onNodeWithTag("approx-total").assertExists()
        shot("38-customer-approx-dark")
        compose.onNodeWithTag("open-statement").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("approx-total").assertDoesNotExist()
        compose.onNodeWithText("≈", substring = true).assertDoesNotExist()
    }

    /** Every action keeps its label on one line: a wrapped label shows up as a taller node. */
    private fun assertActionsAreOneLine(fontScale: Float) {
        // One line is about 28dp at the normal font; two would be twice that.
        val limit = 34f * fontScale + 4f
        val seen = StringBuilder()
        for (tag in listOf("share-image", "share-pdf", "share-text", "save-phone")) {
            compose.onNodeWithTag(tag).assertExists()
            val label = compose.onNodeWithTag("label-$tag", useUnmergedTree = true).getBoundsInRoot()
            val tall = label.bottom.value - label.top.value
            val wide = label.right.value - label.left.value
            seen.append("$tag tall=${tall}dp wide=${wide}dp limit=$limit\n")
            val file = File("build/screenshots/34-actions-font-$fontScale.txt")
            file.parentFile?.mkdirs()
            file.writeText(seen.toString())
            assertTrue("$tag label stays on one line at $fontScale:\n$seen", tall <= limit)
        }
    }

    @Test
    fun theFourStatementActionsKeepTheirLabelsOnOneLine() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { StatementScreen(state, ahmed) } } }
        compose.waitForIdle()
        assertActionsAreOneLine(1f)
        shot("32-actions-normal")
    }

    @Test
    fun theFourStatementActionsKeepTheirLabelsOnOneLineOnANarrowPhoneAtALargeFont() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = 2f)) {
                QaydTheme(ThemeMode.DARK) {
                    AppBackground {
                        Box(Modifier.width(300.dp).fillMaxHeight()) { StatementScreen(state, ahmed) }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertActionsAreOneLine(2f)
        shot("33-actions-large-font")
    }

    /** The splash drawn into a bitmap at this instant, so its pixels can be read. */
    private fun frame(): Bitmap {
        val view: View = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        return bitmap
    }

    @Test
    fun theWordIsWholeInTheFirstFrameAndInEveryFrameAfter() {
        var done = false
        compose.mainClock.autoAdvance = false
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { SplashScreen(onDone = { done = true }) } } }
        val first = frame()
        shot("43-splash-first-dark")
        compose.mainClock.advanceTimeBy(800)
        val mid = frame()
        shot("44-splash-mid-dark")
        compose.mainClock.advanceTimeBy(1_600)
        val late = frame()
        shot("45-splash-late-dark")

        val bounds = compose.onNodeWithTag("splash-word").getBoundsInRoot()
        val density = compose.activity.resources.displayMetrics.density
        val left = (bounds.left.value * density).toInt()
        val right = (bounds.right.value * density).toInt()
        val top = (bounds.top.value * density).toInt()
        val bottom = (bounds.bottom.value * density).toInt()
        val backdrop = first.getPixel(2, 2)

        // Which columns of the word's own box carry ink. A clipped word would be missing columns.
        fun inkedColumns(picture: Bitmap): List<Int> {
            val out = ArrayList<Int>()
            for (x in left + 1 until right - 1) {
                for (y in top + 1 until bottom - 1) {
                    val p = picture.getPixel(x, y)
                    val gap = Math.abs(android.graphics.Color.red(p) - android.graphics.Color.red(backdrop)) +
                        Math.abs(android.graphics.Color.green(p) - android.graphics.Color.green(backdrop)) +
                        Math.abs(android.graphics.Color.blue(p) - android.graphics.Color.blue(backdrop))
                    if (gap > 24) {
                        out += x
                        break
                    }
                }
            }
            return out
        }

        val firstInk = inkedColumns(first)
        val midInk = inkedColumns(mid)
        val lateInk = inkedColumns(late)

        for ((name, ink) in listOf("first" to firstInk, "mid" to midInk, "late" to lateInk)) {
            assertTrue("$name frame draws the word: ${ink.size} columns", ink.size > (right - left) / 3)
        }
        // The same word, letter for letter: no letter of it arrives after the first frame.
        val missingAtFirst = lateInk.count { it !in firstInk }
        val missingAtMid = lateInk.count { it !in midInk }
        assertTrue("the first frame is missing part of the word: $missingAtFirst", missingAtFirst <= 2)
        assertTrue("the middle frame is missing part of the word: $missingAtMid", missingAtMid <= 2)

        // The hold runs from the moment the last element arrived, so the opening is still up at 2.4s
        // and has ended by itself before 4.4s.
        assertTrue("the opening holds past 2.4s", !done)
        compose.mainClock.advanceTimeBy(2_000)
        assertTrue("the opening ends on its own", done)
        compose.mainClock.autoAdvance = true
    }

    @Test
    fun theKeypadTicksLikeEveryOtherButton() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("سامي ناصر", substring = true).performClick()
        compose.onNodeWithTag("add-debt").performClick()
        val before = Sound.ticks
        compose.onNodeWithTag("key-5").performClick()
        compose.onNodeWithTag("key-00").performClick()
        compose.onNodeWithTag("keypad-backspace").performClick()
        compose.waitForIdle()
        // A digit, the 00 key and the backspace each went through the same tick as the buttons.
        assertEquals(before + 3, Sound.ticks)
    }

    @Test
    fun theCustomerBalanceBlocksInDark() {
        val state = seeded()
        state.setRate(89_500L)
        state.theme = ThemeMode.DARK
        state.message = null
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("أحمد صبّاح", substring = true).performClick()
        compose.runOnIdle { state.message = null }
        compose.waitForIdle()
        compose.onNodeWithTag("balance-usd").assertExists()
        compose.onNodeWithTag("balance-lbp").assertExists()
        // One approximate line carrying the total in both currencies.
        compose.onNodeWithTag("approx-total").assertExists()
        compose.onNodeWithText("≈ المجموع", substring = true).assertExists()
        shot("41-customer-blocks-dark")
    }

    @Test
    fun theCustomerBalanceBlocksInLight() {
        val state = seeded()
        state.setRate(89_500L)
        state.theme = ThemeMode.LIGHT
        state.message = null
        compose.setContent { QaydTheme(ThemeMode.LIGHT) { QaydApp(state, checkForUpdates = false, requireSession = false) } }
        compose.onNodeWithTag("nav-customers").performClick()
        compose.onNodeWithText("أحمد صبّاح", substring = true).performClick()
        compose.runOnIdle { state.message = null }
        compose.waitForIdle()
        compose.onNodeWithTag("approx-total").assertExists()
        shot("42-customer-blocks-light")
    }

    /** Two edits the server turned down, so the conflict sheet has something real to show. */
    private fun conflicted(): QaydState {
        val state = seeded()
        state.seedSession(
            baseUrl = "https://qayd.test",
            userName = "صاحب المحل",
            shopName = "محل الهواتف",
            conflicts = listOf(
                SyncConflict(
                    "customer", "c1",
                    JSONObject().put("name", "أحمد صبّاح").put("phone", "70123456").put("account_no", 3),
                    JSONObject().put("id", "c1").put("name", "أحمد صباح الحلبي").put("rev", 9).put("account_no", 3),
                    1L
                ),
                SyncConflict(
                    "shop", "shop",
                    JSONObject().put("categories", JSONArray(listOf("أجهزة", "قطع"))).put("rate_lbp_per_usd", JSONObject.NULL),
                    JSONObject().put("rev", 12).put("categories", JSONArray(listOf("أجهزة"))),
                    2L
                )
            )
        )
        return state
    }

    @Test
    fun theConflictsSheet() {
        val state = conflicted()
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { ConflictsSheet(state, onDismiss = {}) } } }
        shot("40-conflicts-dark")
        compose.onNodeWithText("تعارض").assertExists()
        compose.onNodeWithText("أحمد صبّاح", substring = true).assertExists()
        compose.onNodeWithText("إعدادات المحل").assertExists()
        compose.onNodeWithTag("conflict-reapply-0").performClick()
        assertEquals(1, state.sync.conflicts.size)
        assertTrue(state.sync.pending.any { it.id == "c1" && it.baseRev == 9L })
    }

    @Test
    fun theConflictsSheetInPureBlack() {
        val state = conflicted()
        compose.setContent { QaydTheme(ThemeMode.OLED) { AppBackground { ConflictsSheet(state, onDismiss = {}) } } }
        shot("41-conflicts-oled")
        compose.onNodeWithText("نسختك", substring = true).assertExists()
    }

    @Test
    fun theConflictsSheetInLight() {
        val state = conflicted()
        compose.setContent { QaydTheme(ThemeMode.LIGHT) { AppBackground { ConflictsSheet(state, onDismiss = {}) } } }
        shot("42-conflicts-light")
        compose.onNodeWithTag("conflict-dismiss-0").performClick()
        assertEquals(1, state.sync.conflicts.size)
    }

    // ---------------------------------------------------------------- the sign-in front door

    @Test
    fun theSignInScreenIsTheFrontDoor() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false) } }
        compose.waitForIdle()
        compose.onNodeWithTag("login-screen").assertExists()
        compose.onNodeWithTag("login-email").assertExists()
        compose.onNodeWithTag("login-password").assertExists()
        compose.onNodeWithTag("login-submit").assertExists()
        compose.onNodeWithContentDescription("قيد").assertExists()
        // "made by Kira" in Latin, isolated so the RTL page cannot reorder it.
        compose.onNodeWithTag("login-credit").assertTextContains("\u2066made by Kira\u2069")
        // No address to type, and no way out of the door into the app behind it.
        compose.onAllNodesWithTag("login-url").assertCountEquals(0)
        compose.onAllNodesWithTag("login-close").assertCountEquals(0)
        compose.onAllNodesWithTag("fab-add-debt").assertCountEquals(0)
        shot("50-signin-dark")
    }

    @Test
    fun theSignInScreenInPureBlack() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.OLED) { QaydApp(state, checkForUpdates = false) } }
        compose.waitForIdle()
        compose.onNodeWithTag("login-screen").assertExists()
        shot("51-signin-oled")
    }

    @Test
    fun aStoredSessionOpensStraightIntoTheShop() {
        val state = seeded()
        state.seedSession("https://qayd.ispnet.online", "صاحب المحل", "محل الهواتف", emptyList())
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false) } }
        compose.waitForIdle()
        compose.onAllNodesWithTag("login-screen").assertCountEquals(0)
        compose.onNodeWithTag("fab-add-debt").assertExists()
    }

    @Test
    fun signingOutComesBackToTheSignInScreen() {
        val state = seeded()
        state.seedSession("https://qayd.ispnet.online", "صاحب المحل", "محل الهواتف", emptyList())
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false) } }
        compose.waitForIdle()
        compose.onNodeWithTag("fab-add-debt").assertExists()
        compose.runOnIdle { kotlinx.coroutines.runBlocking { state.signOut() } }
        compose.waitForIdle()
        compose.onNodeWithTag("login-screen").assertExists()
        compose.onAllNodesWithTag("fab-add-debt").assertCountEquals(0)
    }

    @Test
    fun anEmployeeIsNotShownTheOwnersControls() {
        val state = seeded()
        val id = state.customers.first().id
        state.seedSession("https://qayd.ispnet.online", "موظف", "محل الهواتف", emptyList(), role = "employee")
        state.showCustomerMenu = true
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { CustomerScreen(state, id) } } }
        compose.waitForIdle()
        // What the server refuses an employee is not on his screen at all.
        compose.onAllNodesWithText("حذف الزبون").assertCountEquals(0)
        // What it allows him stays: editing the customer, and adding movements.
        compose.onNodeWithText("تعديل الزبون").assertExists()
        compose.onNodeWithTag("add-debt").assertExists()
        shot("52-employee-customer-dark")
    }

    @Test
    fun theOwnerKeepsTheDeleteHeIsAllowed() {
        val state = seeded()
        val id = state.customers.first().id
        state.seedSession("https://qayd.ispnet.online", "صاحب المحل", "محل الهواتف", emptyList())
        state.showCustomerMenu = true
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { CustomerScreen(state, id) } } }
        compose.waitForIdle()
        compose.onNodeWithText("حذف الزبون").assertExists()
    }

    // ---------------------------------------------------------------- the wordmark at any width

    /** The mark is one horizontal word: wider than it is tall, and the text is still «قيد». */
    private fun assertTheMarkIsOneLine() {
        val bounds = compose.onNodeWithTag("login-mark").fetchSemanticsNode().boundsInRoot
        assertTrue("the mark is taller than it is wide: $bounds", bounds.width > bounds.height)
        // It is an image, not a string: no text node carries the wordmark any more.
        compose.onAllNodesWithText("قيد").assertCountEquals(0)
        compose.onNodeWithContentDescription("قيد").assertExists()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun theMarkIsOneLineOnANarrowPhone() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false) } }
        compose.waitForIdle()
        assertTheMarkIsOneLine()
        shot("54-signin-360")
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp-xhdpi")
    fun theMarkIsOneLineOnTheNarrowestPhone() {
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false) } }
        compose.waitForIdle()
        assertTheMarkIsOneLine()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun theMarkIsOneLineWithALargeFontScale() {
        org.robolectric.RuntimeEnvironment.setFontScale(1.5f)
        val state = seeded()
        compose.setContent { QaydTheme(ThemeMode.DARK) { QaydApp(state, checkForUpdates = false) } }
        compose.waitForIdle()
        assertTheMarkIsOneLine()
        shot("55-signin-360-large-font")
    }
    @Test
    fun theTill() {
        val state = seeded()
        state.saveProduct(
            lb.kiral.qayd.Product(
                id = "p1", name = "كيس رز ٥ كيلو", barcode = "6291041500213",
                unit = lb.kiral.qayd.ProductUnit.PIECE, category = "مواد غذائية",
                priceUsd = 550L, priceLbp = 48950000L, createdAt = 1L
            )
        )
        state.saveProduct(
            lb.kiral.qayd.Product(
                id = "p2", name = "شاحن تايب سي", barcode = "6291041500999", category = "أجهزة",
                priceUsd = 800L, priceLbp = 71200000L, createdAt = 2L
            )
        )
        state.saveProduct(
            lb.kiral.qayd.Product(
                id = "p3", name = "تصليح شاشة", unit = lb.kiral.qayd.ProductUnit.SERVICE,
                category = "تصليح", priceUsd = 1500L, createdAt = 3L
            )
        )
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { TillScreen(state) } } }
        compose.waitForIdle()
        compose.onNodeWithTag("shelf-p1").performClick()
        compose.onNodeWithTag("shelf-p2").performClick()
        compose.onNodeWithTag("shelf-p2").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("احفظ البيع").assertExists()
        shot("70-till")
        // The bottom of the same screen: the total, the discount and the one action that saves it.
        compose.onNodeWithTag("till-list").performScrollToNode(hasTestTag("till-save"))
        compose.waitForIdle()
        shot("72-till-settle")
    }

    @Test
    fun theReceipt() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        val sale = (state.ringUpSale(
            kind = lb.kiral.qayd.SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = ahmed,
            discount = 5000L,
            lines = listOf(
                lb.kiral.qayd.SaleLine(productId = "p1", name = "كيس رز ٥ كيلو", unitPrice = 55000L, quantity = 2L),
                lb.kiral.qayd.SaleLine(productId = "p2", name = "شاحن تايب سي", unitPrice = 80000L, quantity = 1L)
            )
        ) as lb.kiral.qayd.SaleResult.Saved).sale
        state.route = Route.Receipt(sale.id)
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { ReceiptScreen(state, sale.id) } } }
        compose.waitForIdle()
        compose.onNodeWithText("الفاتورة", substring = true).assertExists()
        compose.onNodeWithTag("receipt-share").assertExists()
        shot("71-receipt")
    }

    @Test
    fun theTillForAnEmployeeWithTheDiscountGrant() {
        val state = seeded()
        state.seedSession(
            baseUrl = "https://qayd.test",
            userName = "سامر",
            shopName = "محل الهواتف",
            conflicts = emptyList(),
            role = "employee",
            canDiscount = true,
            canCredit = false
        )
        state.saveProduct(
            lb.kiral.qayd.Product(
                id = "p1", name = "كيس رز ٥ كيلو", category = "مواد غذائية",
                priceUsd = 550L, priceLbp = 48950000L, createdAt = 1L
            )
        )
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { TillScreen(state) } } }
        compose.waitForIdle()
        // Granted the discount, refused the credit: one control is there, the other is not there at all.
        compose.onNodeWithTag("till-discount").assertExists()
        compose.onAllNodesWithTag("till-credit").assertCountEquals(0)
        shot("73-till-employee-granted")
    }

    @Test
    fun theTillForAnEmployeeWithoutTheGrants() {
        val state = seeded()
        state.seedSession(
            baseUrl = "https://qayd.test",
            userName = "سامر",
            shopName = "محل الهواتف",
            conflicts = emptyList(),
            role = "employee",
            canDiscount = false,
            canCredit = false
        )
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { TillScreen(state) } } }
        compose.waitForIdle()
        compose.onAllNodesWithTag("till-discount").assertCountEquals(0)
        compose.onAllNodesWithTag("till-credit").assertCountEquals(0)
    }

    @Test
    fun theStatementWithASaleRow() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        // A two-line sale on credit: its debt reads «بضاعة — صنفين» on the statement.
        state.ringUpSale(
            kind = lb.kiral.qayd.SaleKind.CREDIT,
            currency = Currency.USD,
            customerId = ahmed,
            discount = 0L,
            lines = listOf(
                lb.kiral.qayd.SaleLine(productId = "p1", name = "كيس رز ٥ كيلو", unitPrice = 55000L, quantity = 2L),
                lb.kiral.qayd.SaleLine(productId = "p2", name = "شاحن تايب سي", unitPrice = 80000L, quantity = 1L)
            )
        )
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { StatementScreen(state, ahmed) } } }
        compose.waitForIdle()
        // The sheet is the printed picture itself, so the wording is read in the unit test and seen
        // here in the pixels rather than searched for as a text node.
        compose.onNodeWithTag("statement").assertExists()
        shot("74-statement-sale-row")
    }

    @Test
    fun theReminderList() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        val ali = state.customers.first { it.name == "علي حسن" }.id
        val marwan = state.customers.first { it.name == "مروان خليل" }.id
        val today = lb.kiral.qayd.QDate.todayIso()
        val firm = java.time.LocalDate.parse(today).minusDays(12).toString()
        val dueToday = today
        state.setPromise(ahmed, firm)
        state.setPromise(ali, dueToday)
        state.setPromise(marwan, java.time.LocalDate.parse(today).minusDays(40).toString())
        state.setShopPhone("70123456")
        // One customer says he already paid: he leaves the list and gets nothing.
        state.setDisputed(marwan, true)

        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { RemindersScreen(state) } } }
        compose.waitForIdle()
        compose.onNodeWithTag("reminder-" + ahmed).assertExists()
        compose.onAllNodesWithTag("reminder-" + marwan).assertCountEquals(0)
        compose.onNodeWithText("معترضون").assertExists()
        shot("75-reminders")
    }

    @Test
    fun theReminderSheet() {
        val state = seeded()
        val ahmed = state.customers.first { it.name == "أحمد صبّاح" }.id
        val today = lb.kiral.qayd.QDate.todayIso()
        state.setPromise(ahmed, java.time.LocalDate.parse(today).minusDays(12).toString())
        state.setShopPhone("70123456")
        // The same stage already went out today from another device.
        state.seedReminderForTest(ahmed, "firm", today + "T09:00:00+02:00")

        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { RemindersScreen(state) } } }
        compose.waitForIdle()
        compose.onNodeWithTag("reminder-" + ahmed).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("already-reminded", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("stage-FIRM").assertExists()
        compose.onNodeWithTag("reminder-send").assertExists()
        shot("76-reminder-sheet")
    }

    @Test
    fun anEmployeeWithoutTheCatalogueGrantCannotAddAProduct() {
        val state = seeded()
        state.seedPermissions(canDiscount = false, canCredit = false, canManageProducts = false)
        compose.setContent { QaydTheme(ThemeMode.DARK) { AppBackground { ProductsScreen(state) } } }
        compose.waitForIdle()
        compose.onAllNodesWithTag("fab-add-product").assertCountEquals(0)
    }

}
