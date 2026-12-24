package com.anodomino.lifemino.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale

/** Money is always decimal and stored as plain text. Halves are rounded to the even neighbour. */
object Amounts {
    val MAXIMUM: BigDecimal = BigDecimal("1000000000000000")
    private val plain = Regex("-?[0-9]*(\\.[0-9]*)?")

    fun parse(stored: String): BigDecimal? =
        if (stored.length <= 30 && plain.matches(stored) && stored.any { it in '0'..'9' }) BigDecimal(stored) else null

    fun text(amount: BigDecimal): String = if (amount.signum() == 0) "0" else amount.stripTrailingZeros().toPlainString()

    /**
     * What a person typed, in the way of their region. A phone's number keys often offer only a dot
     * or only a comma, so a single separator that cannot be a thousands separator is the decimal one:
     * "12.50" is twelve and a half in Germany as well.
     */
    fun typed(input: String, locale: Locale = Locale.getDefault()): BigDecimal? {
        val symbols = DecimalFormatSymbols.getInstance(locale)
        var text = input.filterNot { it.isWhitespace() || it == '\u00A0' || it == '\u202F' || it == '\'' || it == '’' }
        val decimal = symbols.decimalSeparator
        val other = if (decimal == ',') '.' else ','
        if (decimal in text || other !in text) return parse(text.replace(other.toString(), "").replace(decimal, '.'))
        val groups = text.removePrefix("-").split(other)
        val isGrouped = groups[0].length in 1..3 && groups[0] != "0" && groups.drop(1).all { it.length == 3 }
        text = if (isGrouped) text.replace(other.toString(), "") else text.replace(other, '.')
        return parse(text)
    }

    fun decimals(currency: String): Int =
        runCatching { Currency.getInstance(currency).defaultFractionDigits }.getOrDefault(2).coerceAtLeast(0)

    fun round(amount: BigDecimal, currency: String): BigDecimal = amount.setScale(decimals(currency), RoundingMode.HALF_EVEN)

    fun isCurrency(code: String) = code.length == 3 && code.all { it in 'A'..'Z' }

    /** A positive, rounded amount as text for storage, or a clear explanation. */
    fun checked(input: String, currency: String, zeroAllowed: Boolean = false, locale: Locale = Locale.getDefault()): String {
        if (!isCurrency(currency)) throw InputProblem("Please choose a currency.")
        val amount = typed(input, locale) ?: throw InputProblem("Please enter an amount, using only numbers.")
        val rounded = round(amount, currency)
        if (rounded.signum() < 0 || rounded.signum() == 0 && !zeroAllowed) throw InputProblem("The amount must be more than zero.")
        if (rounded > MAXIMUM) throw InputProblem("This amount is too large.")
        return text(rounded)
    }

    /** For reading: "TZS 25,000" or "USD 12.50". Whole amounts are shown without empty decimals. */
    fun show(amount: BigDecimal, currency: String, locale: Locale = Locale.getDefault()): String {
        val rounded = round(amount, currency)
        val whole = rounded.stripTrailingZeros().scale() <= 0
        val format = NumberFormat.getNumberInstance(locale).apply {
            minimumFractionDigits = if (whole) 0 else decimals(currency)
            maximumFractionDigits = decimals(currency)
            roundingMode = RoundingMode.HALF_EVEN
        }
        val sign = if (rounded.signum() < 0) "−" else ""
        return "$sign$currency ${format.format(rounded.abs())}"
    }
}

fun Iterable<BigDecimal>.total(): BigDecimal = fold(BigDecimal.ZERO, BigDecimal::add)

enum class MoneyKind(val key: String, val title: String) {
    INCOME("income", "Income"), EXPENSE("expense", "Expense"),
    /** Money that was already there when recording began. It is not income. */
    OPENING("opening", "Starting balance");

    companion object { fun of(key: String) = entries.first { it.key == key } }
}

data class MoneyEntry(val kind: MoneyKind, val amount: BigDecimal, val currency: String, val category: String, val day: LocalDate)

/** Totals for one currency. Different currencies are never added together. */
class MoneyReport(entries: List<MoneyEntry>, currency: String, period: ClosedRange<LocalDate>? = null) {
    val income: BigDecimal
    val expenses: BigDecimal
    val byCategory: List<Pair<String, BigDecimal>>
    val balance: BigDecimal get() = income - expenses

    init {
        val relevant = entries.filter { it.currency == currency && (period == null || it.day in period) }
        income = relevant.filter { it.kind == MoneyKind.INCOME }.map { it.amount }.total()
        val spent = relevant.filter { it.kind == MoneyKind.EXPENSE }
        expenses = spent.map { it.amount }.total()
        byCategory = spent.groupBy { it.category }.map { (name, list) -> name to list.map { it.amount }.total() }
            .sortedWith(compareByDescending<Pair<String, BigDecimal>> { it.second }.thenBy { it.first })
    }
}

data class Holding(val cost: BigDecimal, val value: BigDecimal, val returns: BigDecimal, val paidFromBalance: Boolean)

/** Where things stand in one currency, from what was recorded. */
class MoneyPosition(entries: List<MoneyEntry>, currency: String, val setAside: BigDecimal, holdings: List<Holding>, loans: List<LoanStatus> = emptyList()) {
    /** Starting balance and income, less expenses and investments paid from it, plus returns and loans. */
    val balance: BigDecimal = entries.filter { it.currency == currency }.map { if (it.kind == MoneyKind.EXPENSE) -it.amount else it.amount }.total() +
        holdings.map { it.returns - if (it.paidFromBalance) it.cost else BigDecimal.ZERO }.total() + loans.map { it.effectOnBalance }.total()
    val investments: BigDecimal = holdings.map { it.value }.total()
    val owedToMe: BigDecimal = loans.filter { it.lent }.map { it.outstanding }.total()
    val owedByMe: BigDecimal = loans.filterNot { it.lent }.map { it.outstanding }.total()
    val available: BigDecimal get() = balance - setAside
    /** An estimate: it depends on complete records and up-to-date values. */
    val netWorth: BigDecimal get() = balance + investments + owedToMe - owedByMe
}

enum class InterestKind(val key: String, val title: String) {
    NONE("none", "No interest"), FLAT("flat", "Once, in percent"), YEARLY("yearly", "Percent per year");

    companion object { fun of(key: String) = entries.first { it.key == key } }
}

/** What a loan amounts to on a given day. Yearly interest is simple interest on the original amount. */
class LoanStatus(
    val lent: Boolean, val principal: BigDecimal, currency: String, kind: InterestKind, percent: BigDecimal,
    started: LocalDate, settled: LocalDate?, repayments: List<BigDecimal>, private val affectsBalance: Boolean, on: LocalDate,
) {
    val repaid: BigDecimal = repayments.total()
    val interest: BigDecimal = when (kind) {
        InterestKind.NONE -> BigDecimal.ZERO
        InterestKind.FLAT -> Amounts.round(principal * percent / HUNDRED, currency)
        InterestKind.YEARLY -> {
            val end = if (settled != null && settled < on) settled else on
            val days = maxOf(0, ChronoUnit.DAYS.between(started, end))
            Amounts.round((principal * percent * BigDecimal(days)).divide(BigDecimal(36500), 12, RoundingMode.HALF_EVEN), currency)
        }
    }
    val total: BigDecimal get() = principal + interest
    /** Never negative. Zero once settled, even if not everything was paid. */
    val outstanding: BigDecimal = if (settled != null) BigDecimal.ZERO else (principal + interest - repaid).max(BigDecimal.ZERO)
    val progress: Float get() = if (total.signum() > 0) repaid.divide(total, MathContext.DECIMAL32).toFloat().coerceIn(0f, 1f) else 0f
    /** Lending takes money away, repayments bring it back. A loan is never income or an expense. */
    val effectOnBalance: BigDecimal get() = if (!affectsBalance) BigDecimal.ZERO else if (lent) repaid - principal else principal - repaid

    companion object { val HUNDRED = BigDecimal(100) }
}

/** A what-if calculation. It uses assumptions, not market data, and predicts nothing. */
object GrowthSimulation {
    data class Year(val number: Int, val paidIn: BigDecimal, val value: BigDecimal, val valueToday: BigDecimal)

    fun run(initial: BigDecimal, monthly: BigDecimal, years: Int, yearlyPercent: BigDecimal, inflation: BigDecimal, periodsPerYear: Int): List<Year> {
        val exact = MathContext(40, RoundingMode.HALF_EVEN)
        val rate = yearlyPercent.divide(BigDecimal(100 * periodsPerYear), exact)
        val monthsPerPeriod = 12 / periodsPerYear
        var value = initial
        var paidIn = initial
        var waiting = BigDecimal.ZERO
        var prices = BigDecimal.ONE
        return (1..years.coerceIn(1, 60)).map { year ->
            for (month in 1..12) {
                waiting += monthly
                paidIn += monthly
                if (month % monthsPerPeriod == 0) {
                    value = (value * (BigDecimal.ONE + rate) + waiting).setScale(12, RoundingMode.HALF_EVEN)
                    waiting = BigDecimal.ZERO
                }
            }
            prices = (prices * (BigDecimal.ONE + inflation.divide(BigDecimal(100), exact))).setScale(20, RoundingMode.HALF_EVEN)
            val today = if (prices.signum() > 0) value.divide(prices, 2, RoundingMode.HALF_EVEN) else value
            Year(year, paidIn, value.setScale(2, RoundingMode.HALF_EVEN), today.setScale(2, RoundingMode.HALF_EVEN))
        }
    }
}

object Csv {
    fun text(rows: List<List<String>>): String = rows.joinToString("") { row -> row.joinToString(",", transform = ::field) + "\r\n" }

    private fun field(raw: String): String {
        val first = raw.firstOrNull()
        // A cell that starts like a formula could run when opened in a spreadsheet.
        val risky = first != null && (first in "=+@\t\r" || first == '-' && Amounts.parse(raw) == null)
        val value = if (risky) "'$raw" else raw
        return if (value.any { it in ",\"\n\r" }) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    /** Reads comma, semicolon or tab separated text, with quotes. */
    fun parse(text: String, separator: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() { row += cell.toString(); cell.clear() }
        fun endRow() { endCell(); if (row.any { it.isNotBlank() }) rows += row; row = mutableListOf() }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                quoted -> cell.append(c)
                c == separator -> endCell()
                c == '\n' -> endRow()
                c != '\r' -> cell.append(c)
            }
            i++
        }
        endRow()
        return rows
    }
}
