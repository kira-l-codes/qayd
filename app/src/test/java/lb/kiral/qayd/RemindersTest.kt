package lb.kiral.qayd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reminder's two decisions: which stage the days late point at, and what the message says once
 * the placeholders are filled. The words are the dashboard's, so both ends send the same text.
 */
class RemindersTest {

    @Test
    fun theStageFollowsTheDaysLateTheWayTheDashboardDoes() {
        assertEquals(ReminderStage.ALERT, Reminders.stageFor(0, true))
        assertEquals(ReminderStage.ALERT, Reminders.stageFor(-3, true))
        assertEquals(ReminderStage.FIRST, Reminders.stageFor(1, true))
        assertEquals(ReminderStage.FIRST, Reminders.stageFor(6, true))
        assertEquals(ReminderStage.FIRM, Reminders.stageFor(7, true))
        assertEquals(ReminderStage.FIRM, Reminders.stageFor(29, true))
        assertEquals(ReminderStage.FINAL, Reminders.stageFor(30, true))
        assertEquals(ReminderStage.FINAL, Reminders.stageFor(400, true))
        // No promise date is no due date: he starts at the first reminder rather than at a nudge.
        assertEquals(ReminderStage.FIRST, Reminders.stageFor(0, false))
    }

    @Test
    fun everyStageHasItsOwnWordsAndItsOwnHint() {
        assertEquals(4, ReminderStage.entries.size)
        assertEquals("تنبيه", ReminderStage.ALERT.titleAr)
        assertEquals("تذكير أول", ReminderStage.FIRST.titleAr)
        assertEquals("حازم", ReminderStage.FIRM.titleAr)
        assertEquals("أخير", ReminderStage.FINAL.titleAr)
        assertEquals(ReminderStage.entries.size, ReminderStage.entries.map { it.template }.toSet().size)
        for (stage in ReminderStage.entries) {
            assertTrue(stage.template.contains("{الاسم}"))
            assertTrue(stage.template.contains("{المبلغ}"))
            assertTrue(stage.template.contains("{التاريخ}"))
            assertTrue(stage.template.contains("{رقم المحل}"))
            assertTrue(stage.hintAr.isNotBlank())
        }
        assertEquals(ReminderStage.FIRM, ReminderStage.of("firm"))
        assertEquals(ReminderStage.ALERT, ReminderStage.of("alert"))
    }

    @Test
    fun theTemplateIsFilledWithWhatTheCustomerOwesAndWhereToCall() {
        val text = Reminders.fill(
            template = ReminderStage.FIRST.template,
            name = "أحمد صبّاح",
            amount = Reminders.amountText(12000L, 150000000L),
            dueDate = "02/12/2026",
            shopPhone = "70123456"
        )
        assertTrue(text.contains("أحمد صبّاح"))
        assertTrue(text.contains("02/12/2026"))
        assertTrue(text.contains("70123456"))
        assertTrue(text.contains("\$120"))
        assertTrue(text.contains("1,500,000"))
        // No placeholder is left behind for the customer to read.
        assertTrue(!text.contains("{"))
    }

    @Test
    fun aShopWithNoNumberSaysSoRatherThanAskingHimToCallNothing() {
        val text = Reminders.fill(
            template = ReminderStage.ALERT.template,
            name = "علي",
            amount = Reminders.amountText(5000L, 0L),
            dueDate = "—",
            shopPhone = ""
        )
        assertTrue(text.contains("—"))
        assertTrue(!text.contains("{"))
    }

    @Test
    fun theAmountIsSaidTheWayTheAppSaysMoney() {
        assertEquals("\$120", Reminders.amountText(12000L, 0L))
        assertEquals("1,500,000 ل.ل", Reminders.amountText(0L, 150000000L))
        assertEquals("\$120 و 1,500,000 ل.ل", Reminders.amountText(12000L, 150000000L))
        assertEquals("\$0", Reminders.amountText(0L, 0L))
    }

    @Test
    fun theCustomersNumberKeepsItsOwnOrderInTheArabicLine() {
        val customer = Customer(id = "c1", name = "أحمد", phone = "70123456", accountNo = 12)
        val line = lb.kiral.qayd.ui.customerSubtitle(customer)!!
        assertTrue(line.contains("رقم الحساب"))
        // The digits sit inside an isolate, so «12» can never be drawn as «21».
        assertTrue(line.contains("\u2066" + "12" + "\u2069"))
    }
}
