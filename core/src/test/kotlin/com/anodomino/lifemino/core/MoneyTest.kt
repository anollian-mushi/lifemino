package com.anodomino.lifemino.core

import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

private fun d(text: String) = Amounts.parse(text)!!
private fun same(expected: String, actual: BigDecimal, message: String = "") = assertEquals(message, 0, d(expected).compareTo(actual).also { if (it != 0) println("$expected / $actual") })
private fun day(m: Int, d: Int, y: Int = 2026) = LocalDate.of(y, m, d)

class MoneyTest {
    @Test fun exactAndStoredAsText() {
        same("1", List(10) { d("0.1") }.total())
        for (text in listOf("0", "0.01", "-12.5", "999999999999999.99", "0.1", "25000")) assertEquals(text, Amounts.text(d(text)))
        for (bad in listOf("", "-", ".", "12abc", "1.2.3", "1,000", "1e5", "٣")) assertNull(bad, Amounts.parse(bad))
    }

    @Test fun typedAmountsFollowTheRegion() {
        same("1234.5", Amounts.typed("1,234.50", Locale.US)!!)
        same("1234.5", Amounts.typed("1.234,50", Locale.GERMANY)!!)
        same("25000", Amounts.typed(" 25 000 ", Locale.US)!!)
        same("25000", Amounts.typed("25,000", Locale.US)!!)
        same("25000", Amounts.typed("25.000", Locale.GERMANY)!!)
        assertNull(Amounts.typed("ten", Locale.US))
        // Number keys that offer only the other separator.
        same("12.5", Amounts.typed("12.50", Locale.GERMANY)!!)
        same("12.5", Amounts.typed("12,5", Locale.US)!!)
        same("0.125", Amounts.typed("0.125", Locale.GERMANY)!!)
    }

    @Test fun currenciesAndLimits() {
        same("11", Amounts.round(d("10.6"), "JPY"))
        same("2.34", Amounts.round(d("2.345"), "USD"))
        same("2.36", Amounts.round(d("2.355"), "USD"))
        assertEquals(3, Amounts.decimals("KWD"))
        assertEquals(2, Amounts.decimals("QQQ"))
        assertFalse(Amounts.isCurrency("US1"))
        assertThrows(InputProblem::class.java) { Amounts.checked("0.001", "USD", locale = Locale.US) }
        assertThrows(InputProblem::class.java) { Amounts.checked("9999999999999999", "USD", locale = Locale.US) }
        assertThrows(InputProblem::class.java) { Amounts.checked("-5", "USD", locale = Locale.US) }
        assertEquals("0", Amounts.checked("0", "TZS", zeroAllowed = true, locale = Locale.US))
        assertEquals("TZS 25,000", Amounts.show(d("25000"), "TZS", Locale.US))
        assertEquals("−USD 12.50", Amounts.show(d("-12.5"), "USD", Locale.US))
    }

    @Test fun reportsKeepCurrenciesAndPeriodsApart() {
        fun entry(kind: MoneyKind, amount: String, currency: String, category: String, day: Int) = MoneyEntry(kind, d(amount), currency, category, day(3, day))
        val entries = listOf(entry(MoneyKind.INCOME, "100.10", "USD", "Salary", 1), entry(MoneyKind.EXPENSE, "20.05", "USD", "Food", 15),
            entry(MoneyKind.EXPENSE, "30", "USD", "Rent", 15), entry(MoneyKind.EXPENSE, "9.95", "USD", "Food", 19),
            entry(MoneyKind.EXPENSE, "5", "USD", "Food", 20), entry(MoneyKind.EXPENSE, "7000", "TZS", "Food", 15))
        val report = MoneyReport(entries, "USD", day(3, 1)..day(3, 19))
        same("100.1", report.income); same("60", report.expenses); same("40.1", report.balance)
        assertEquals(listOf("Food", "Rent"), report.byCategory.map { it.first })
        same("7000", MoneyReport(entries, "TZS").expenses)
        same("0", MoneyReport(emptyList(), "EUR").balance)
    }

    @Test fun nothingIsCountedTwice() {
        fun entry(kind: MoneyKind, amount: String) = MoneyEntry(kind, d(amount), "TZS", "", day(1, 1))
        val position = MoneyPosition(listOf(entry(MoneyKind.OPENING, "1000"), entry(MoneyKind.INCOME, "500"), entry(MoneyKind.EXPENSE, "200")), "TZS", d("100"),
            listOf(Holding(d("300"), d("350"), d("20"), true), Holding(d("999"), d("50"), d("0"), false)))
        same("1020", position.balance); same("920", position.available); same("400", position.investments); same("1420", position.netWorth)
        same("0", MoneyReport(listOf(entry(MoneyKind.OPENING, "1000")), "TZS").income)
    }

    private fun loan(lent: Boolean = true, kind: InterestKind = InterestKind.NONE, percent: String = "0", repaid: List<String> = emptyList(),
                     settled: LocalDate? = null, affects: Boolean = true, on: LocalDate = day(3, 1)) =
        LoanStatus(lent, d("100000"), "TZS", kind, d(percent), day(1, 1), settled, repaid.map(::d), affects, on)

    @Test fun loans() {
        same("50000", loan(repaid = listOf("30000", "20000")).outstanding)
        assertEquals(0.5f, loan(repaid = listOf("50000")).progress)
        same("0", loan(repaid = listOf("120000")).outstanding, "paying too much is not a new debt")
        same("110000", loan(kind = InterestKind.FLAT, percent = "10").total)
        same("12000", loan(kind = InterestKind.YEARLY, percent = "12", on = day(1, 1, 2027)).interest)
        same("0", loan(kind = InterestKind.YEARLY, percent = "12", on = day(12, 31, 2025)).interest, "before it began")
        same("1000", loan(kind = InterestKind.YEARLY, percent = "36.5", settled = day(1, 11), on = day(6, 1)).interest, "stops when settled")
    }

    @Test fun loansNeverLookLikeIncomeAndKeepNetWorthRight() {
        val salary = MoneyEntry(MoneyKind.INCOME, d("500000"), "TZS", "", day(1, 1))
        fun position(vararg loans: LoanStatus) = MoneyPosition(listOf(salary), "TZS", BigDecimal.ZERO, emptyList(), loans.toList())
        position(loan(repaid = listOf("40000"))).let { same("440000", it.balance); same("60000", it.owedToMe); same("500000", it.netWorth) }
        position(loan(false, repaid = listOf("40000"))).let { same("560000", it.balance); same("60000", it.owedByMe); same("500000", it.netWorth) }
        same("400000", position(loan(settled = day(2, 1))).netWorth, "a forgiven loan is a loss")
        same("500000", position(loan(affects = false)).balance)
    }

    @Test fun simulationMatchesKnownResults() {
        fun run(initial: Int, monthly: Int, years: Int, rate: Int, inflation: Int, periods: Int) =
            GrowthSimulation.run(BigDecimal(initial), BigDecimal(monthly), years, BigDecimal(rate), BigDecimal(inflation), periods).last()
        same("1331", run(1000, 0, 3, 10, 0, 1).value)
        same("1126.83", run(1000, 0, 1, 12, 0, 12).value)
        same("1268.25", run(0, 100, 1, 12, 0, 12).value)
        same("1082.43", run(1000, 0, 1, 8, 0, 4).value)
        same("1700", run(500, 50, 2, 0, 0, 4).value)
        same("1000", run(1100, 0, 1, 0, 10, 1).valueToday)
        same("500", run(1000, 0, 1, -50, 0, 1).value)
        assertTrue(run(1_000_000, 100_000, 60, 30, 20, 12).let { it.value > it.paidIn })
        assertEquals(60, GrowthSimulation.run(BigDecimal.ONE, BigDecimal.ZERO, 500, BigDecimal.ONE, BigDecimal.ZERO, 1).size)
    }

    @Test fun csv() {
        assertEquals("\"a,b\",\"say \"\"hi\"\"\",-5.20,'=SUM(A1),'-cmd,\"line\nbreak\"\r\n",
            Csv.text(listOf(listOf("a,b", "say \"hi\"", "-5.20", "=SUM(A1)", "-cmd", "line\nbreak"))))
        assertEquals(listOf(listOf("a;b", "c \"d\""), listOf("e", "f\ng")), Csv.parse("\"a;b\";\"c \"\"d\"\"\"\r\n\ne;\"f\ng\"", ';'))
    }
}
