package lb.kiral.qayd

/**
 * Money is counted in hundredths of a unit for both currencies (dollars and lira), so a balance is
 * always the same kind of number and no conversion ever happens. Formatting keeps Western digits
 * and groups the thousands with commas, which is how the shop writes amounts on paper.
 */
object Money {

    const val SCALE = 100L

    /** Reads typed text such as "1,300,000" or "12.5" into hundredths. Null when it is not a number. */
    fun parse(text: String): Long? {
        val cleaned = text.trim().replace(",", "").replace("٬", "").replace(" ", "")
        if (cleaned.isEmpty()) return null
        if (cleaned.count { it == '.' } > 1) return null
        val dot = cleaned.indexOf('.')
        val whole = if (dot >= 0) cleaned.substring(0, dot) else cleaned
        val frac = if (dot >= 0) cleaned.substring(dot + 1) else ""
        if (whole.isEmpty() && frac.isEmpty()) return null
        if (whole.any { !it.isDigit() }) return null
        if (frac.any { !it.isDigit() }) return null
        if (frac.length > 2) return null
        val wholeValue = if (whole.isEmpty()) 0L else whole.toLongOrNull() ?: return null
        val fracValue = if (frac.isEmpty()) 0L else frac.padEnd(2, '0').toLong()
        if (wholeValue > Long.MAX_VALUE / SCALE) return null
        return wholeValue * SCALE + fracValue
    }

    /** "1300000" -> "1,300,000". Negative input keeps its minus sign at the front. */
    fun group(digits: String): String {
        val negative = digits.startsWith('-')
        val body = if (negative) digits.substring(1) else digits
        val builder = StringBuilder()
        for ((index, char) in body.withIndex()) {
            if (index > 0 && (body.length - index) % 3 == 0) builder.append(',')
            builder.append(char)
        }
        return if (negative) "-$builder" else builder.toString()
    }

    /** Hundredths -> the digits only, e.g. 130000000 -> "1,300,000" and 1250 -> "12.5". */
    fun format(amount: Long, currency: Currency): String {
        val negative = amount < 0
        val absolute = if (negative) -amount else amount
        val whole = absolute / SCALE
        val fraction = (absolute % SCALE).toInt()
        val builder = StringBuilder()
        if (negative) builder.append('-')
        builder.append(group(whole.toString()))
        if (fraction != 0) {
            val text = fraction.toString().padStart(2, '0').trimEnd('0')
            builder.append('.').append(text)
        }
        return builder.toString()
    }

    /**
     * The two balances added up in dollars at the rate the shop owner set, in hundredths. Both
     * balances are in hundredths, so lira hundredths divided by "lira to the dollar" are already
     * dollar hundredths. Null when he has not set a rate: no rate, no number, rather than a wrong one.
     */
    fun approximateUsd(usd: Long, lbp: Long, rateLbpPerUsd: Long): Long? {
        if (rateLbpPerUsd <= 0L) return null
        val inDollars = (lbp + rateLbpPerUsd / 2) / rateLbpPerUsd
        return usd + inDollars
    }

    /** The same total said in lira, at the same rate, so both currencies show the combined figure. */
    fun approximateLbp(usd: Long, lbp: Long, rateLbpPerUsd: Long): Long? {
        val inDollars = approximateUsd(usd, lbp, rateLbpPerUsd) ?: return null
        return inDollars * rateLbpPerUsd
    }

    /** The amount as it is written in the app: "$1,300" or "1,300,000 ل.ل". */
    fun display(amount: Long, currency: Currency): String {
        val sign = if (amount < 0) "-" else ""
        val body = format(if (amount < 0) -amount else amount, currency)
        return when (currency) {
            Currency.USD -> "${sign}\$${body}"
            Currency.LBP -> "$sign$body ل.ل"
        }
    }


    /** Groups what has been typed so far, keeping any decimal part as it is: "1300000.5" -> "1,300,000.5". */
    fun formatInput(text: String): String {
        if (text.isEmpty()) return ""
        val dot = text.indexOf('.')
        val whole = if (dot >= 0) text.substring(0, dot) else text
        val fraction = if (dot >= 0) text.substring(dot + 1) else null
        val grouped = group(whole.ifEmpty { "0" })
        return if (fraction != null) "$grouped.$fraction" else grouped
    }

    /**
     * An amount keeps its own left-to-right order inside an Arabic line: without this the minus of
     * "500 − 100" and the sign of a payment land on the wrong side of the number.
     */
    fun ltr(text: String): String = "\u2066" + text + "\u2069"

    /** The plain digits an edit screen starts from, e.g. 130000000 -> "1300000". */
    fun editText(amount: Long): String {
        val whole = amount / SCALE
        val fraction = (amount % SCALE).toInt()
        return if (fraction == 0) whole.toString() else "$whole." + fraction.toString().padStart(2, '0')
    }
}
