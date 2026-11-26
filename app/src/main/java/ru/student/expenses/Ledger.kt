package ru.student.expenses

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth

private val amountPattern = Regex("""[0-9]+(?:[.,][0-9]{1,2})?""")

fun parseMinor(input: String): Long? {
    val text = input.trim()
    if (!amountPattern.matches(text)) return null
    val parts = text.replace(',', '.').split('.')
    val fraction = parts.getOrElse(1) { "" }.padEnd(2, '0')
    return (parts.first() + fraction).toLongOrNull()?.takeIf { it > 0 }
}

fun money(minor: BigInteger, currency: String): String {
    val digits = minor.toString().padStart(3, '0')
    return "${digits.dropLast(2)},${digits.takeLast(2)} $currency"
}

data class Expense(val date: LocalDate, val amount: Long, val currency: String, val category: String, val comment: String)
data class CurrencyReport(val categories: Map<String, BigInteger>) {
    val total: BigInteger = categories.values.fold(BigInteger.ZERO, BigInteger::add)
}

fun report(expenses: List<Expense>, month: YearMonth): Map<String, CurrencyReport> =
    expenses.filter { YearMonth.from(it.date) == month }
        .groupBy { it.currency }.toSortedMap()
        .mapValues { (_, entries) ->
            CurrencyReport(entries.groupBy { it.category }.toSortedMap().mapValues { (_, items) ->
                items.fold(BigInteger.ZERO) { sum, item -> sum + item.amount.toBigInteger() }
            })
        }
