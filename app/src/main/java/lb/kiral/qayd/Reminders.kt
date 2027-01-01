package lb.kiral.qayd

/**
 * The four stages a debt reminder comes in, and the words of each. One text for every situation is
 * either too soft for a month-old debt or too hard for one that is not late yet, so the stage is
 * chosen from the days late and the shopkeeper may change it before he sends.
 *
 * The words are the dashboard's own, to the letter: a customer who gets a reminder from the phone
 * and one from the dashboard must read the same message.
 */
enum class ReminderStage {
    ALERT,
    FIRST,
    FIRM,
    FINAL;

    /** The word the server and the dashboard use. */
    val wire: String get() = when (this) {
        ALERT -> "alert"
        FIRST -> "first"
        FIRM -> "firm"
        FINAL -> "final"
    }

    val titleAr: String get() = when (this) {
        ALERT -> "تنبيه"
        FIRST -> "تذكير أول"
        FIRM -> "حازم"
        FINAL -> "أخير"
    }

    /** What this stage is for, in one line, so he can pick it without reading the text. */
    val hintAr: String get() = when (this) {
        ALERT -> "ثلاثة أيام قبل الاستحقاق أو في يومه."
        FIRST -> "من يوم إلى ستة أيام بعد الاستحقاق."
        FIRM -> "من سبعة إلى تسعة وعشرين يومًا بعد الاستحقاق."
        FINAL -> "ثلاثين يومًا أو أكثر بعد الاستحقاق."
    }

    /** The words before the shop writes its own. */
    val template: String get() = when (this) {
        ALERT -> "تحية طيبة، {الاسم}، مبلغ {المبلغ} مستحق بتاريخ {التاريخ}. نرجو المراجعة عند الاستحقاق، ولأي استفسار: {رقم المحل}. شكرًا لكم."
        FIRST -> "تحية طيبة، {الاسم}، نودّ التذكير بأن مبلغ {المبلغ} المستحق بتاريخ {التاريخ} لم يُسدَّد بعد، وقد يكون ذلك سهوًا. يسعدنا استقبالكم في المحل أو الاتصال على {رقم المحل}. شكرًا لتعاونكم."
        FIRM -> "تحية طيبة، {الاسم}، لا يزال مبلغ {المبلغ} المستحق منذ {التاريخ} دون سداد. نرجو إعلامنا بالموعد المناسب لكم، وإن كان هناك ما يمنع السداد فأخبرونا لنرتّب الأمر معًا، ويمكن تقسيمه على دفعات. للتواصل: {رقم المحل}."
        FINAL -> "تحية طيبة، {الاسم}، مبلغ {المبلغ} المستحق منذ {التاريخ} لم يُسدَّد حتى اليوم. نرجو التواصل على {رقم المحل} لترتيب السداد خلال هذا الأسبوع، وسيُوقف البيع بالدين حتى يُسدَّد الرصيد. شكرًا لتفهمكم."
    }

    companion object {
        fun of(wire: String): ReminderStage = when (wire.lowercase()) {
            "alert" -> ALERT
            "firm" -> FIRM
            "final" -> FINAL
            else -> FIRST
        }
    }
}

object Reminders {

    /**
     * The stage the days late point at. Before the due date and on it, the nudge; then the ladder.
     * A customer with no promise date has no stage to compute, so he starts at the first reminder.
     */
    fun stageFor(daysLate: Long, hasPromise: Boolean): ReminderStage {
        if (!hasPromise) return ReminderStage.FIRST
        return when {
            daysLate <= 0L -> ReminderStage.ALERT
            daysLate <= 6L -> ReminderStage.FIRST
            daysLate <= 29L -> ReminderStage.FIRM
            else -> ReminderStage.FINAL
        }
    }

    /** «$120 و 1,500,000 ل.ل» — what the customer owes, said the way the app says money. */
    fun amountText(usd: Long, lbp: Long): String {
        val parts = ArrayList<String>()
        if (usd > 0L) parts += Money.display(usd, Currency.USD)
        if (lbp > 0L) parts += Money.display(lbp, Currency.LBP)
        return if (parts.isEmpty()) Money.display(0L, Currency.USD) else parts.joinToString(" و ")
    }

    /**
     * The template with the four placeholders filled: the name, what he owes, the due date and the
     * number to call. Anything the shop leaves out of its own text simply does not appear.
     */
    fun fill(
        template: String,
        name: String,
        amount: String,
        dueDate: String,
        shopPhone: String
    ): String = template
        .replace("{الاسم}", name)
        .replace("{المبلغ}", amount)
        .replace("{التاريخ}", dueDate)
        .replace("{رقم المحل}", shopPhone.ifBlank { "—" })
}
