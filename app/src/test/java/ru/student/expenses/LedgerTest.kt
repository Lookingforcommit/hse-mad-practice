package ru.student.expenses

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class LedgerTest {
    @Test fun exactMinorUnits() {
        assertEquals(19950L, parseMinor("199,50"))
        assertEquals(19950L, parseMinor(" 199.5 "))
        assertEquals(35000L, parseMinor("350"))
        assertEquals(1L, parseMinor("0,01"))
        assertEquals(Long.MAX_VALUE, parseMinor("92233720368547758,07"))
    }

    @Test fun invalidAmounts() {
        for (text in listOf("", " ", "0", "0,00", "-5", "1,234", "1.2.3", "5e3", "92233720368547758,08")) {
            assertNull(text, parseMinor(text))
        }
    }

    @Test fun separateCurrenciesCategoriesAndMonths() {
        val january = YearMonth.of(2026, 1)
        fun item(date: String, amount: Long, currency: String, category: String) =
            Expense(LocalDate.parse(date), amount, currency, category, "")
        val items = listOf(item("2025-12-31", 500, "RUB", "Еда"), item("2026-01-01", 19950, "RUB", "Транспорт"),
            item("2026-01-31", 35000, "RUB", "Еда"), item("2026-01-31", 100, "EUR", "Еда"),
            item("2026-02-01", 900, "EUR", "Еда"))
        val result = report(items, january)
        assertEquals("549,50 RUB", money(result.getValue("RUB").total, "RUB"))
        assertEquals(35000.toBigInteger(), result.getValue("RUB").categories["Еда"])
        assertEquals(100.toBigInteger(), result.getValue("EUR").total)
    }

    @Test fun aggregateCanExceedLong() {
        val item = Expense(LocalDate.of(2026, 1, 1), Long.MAX_VALUE, "RUB", "Еда", "")
        val sum = report(listOf(item, item), YearMonth.from(item.date)).getValue("RUB").total
        assertEquals(BigInteger("18446744073709551614"), sum)
    }
}
