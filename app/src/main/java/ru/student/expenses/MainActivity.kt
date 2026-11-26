package ru.student.expenses

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.database.sqlite.SQLiteConstraintException
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private lateinit var db: LedgerDb
    private val worker = Executors.newSingleThreadExecutor()
    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.uuuu")
    private val monthFormat = DateTimeFormatter.ofPattern("LLLL uuuu", Locale.forLanguageTag("ru"))
    private var date = LocalDate.now()
    private var month = YearMonth.now()
    private val category get() = findViewById<Spinner>(R.id.category)
    private val currency get() = findViewById<Spinner>(R.id.currency)
    private val amount get() = findViewById<EditText>(R.id.amount)
    private val comment get() = findViewById<EditText>(R.id.comment)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        db = LedgerDb(applicationContext)
        setContentView(R.layout.ledger)
        val page = findViewById<View>(R.id.page)
        page.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            view.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            insets
        }
        date = state?.getString("date")?.let(LocalDate::parse) ?: LocalDate.now()
        month = state?.getString("month")?.let(YearMonth::parse) ?: YearMonth.now()
        // Keep pasted text intact so validation can reject malformed amounts.
        amount.setRawInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)
        showDate()
        findViewById<Button>(R.id.date).setOnClickListener {
            DatePickerDialog(this, { _, year, m, day ->
                date = LocalDate.of(year, m + 1, day)
                showDate()
            }, date.year, date.monthValue - 1, date.dayOfMonth).apply {
                datePicker.maxDate = System.currentTimeMillis()
                show()
            }
        }
        findViewById<Button>(R.id.previous).setOnClickListener { month = month.minusMonths(1); reload() }
        findViewById<Button>(R.id.next).setOnClickListener { month = month.plusMonths(1); reload() }
        findViewById<Button>(R.id.save).setOnClickListener { saveExpense() }
        findViewById<Button>(R.id.editCategories).setOnClickListener {
            AlertDialog.Builder(this).setItems(arrayOf("Создать категорию", "Переименовать выбранную")) { _, index ->
                editCategory(if (index == 1) category.selectedItem as? Category else null)
            }.show()
        }
        runDb({ db.currencies() to db.categories() }) { (codes, categories) ->
            setItems(currency, codes, state?.getString("currency"))
            setItems(category, categories, categories.find { it.id == state?.getLong("category") })
        }
    }

    private fun showDate() {
        findViewById<Button>(R.id.date).text = "Дата траты · ${date.format(dateFormat)}"
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("date", date.toString())
        outState.putString("month", month.toString())
        outState.putString("currency", currency.selectedItem as? String)
        (category.selectedItem as? Category)?.let { outState.putLong("category", it.id) }
    }

    override fun onDestroy() {
        worker.execute { db.close() }
        worker.shutdown()
        super.onDestroy()
    }

    private fun <T> runDb(operation: () -> T, finished: () -> Unit = {}, success: (T) -> Unit) {
        worker.execute {
            val result = runCatching(operation)
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                finished()
                result.onSuccess(success).onFailure { error ->
                    val message = if (error is SQLiteConstraintException) "Проверьте данные. Такое название уже может существовать."
                        else "Не удалось открыть или сохранить данные. Проверьте свободное место."
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun <T> setItems(spinner: Spinner, items: List<T>, selected: T?) {
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        spinner.setSelection(items.indexOf(selected).coerceAtLeast(0))
    }

    private fun editCategory(current: Category?) {
        val input = EditText(this).apply { isSingleLine = true; setText(current?.name.orEmpty()); selectAll() }
        AlertDialog.Builder(this).setTitle(if (current == null) "Новая категория" else "Название категории")
            .setView(input).setNegativeButton("Отмена", null).setPositiveButton("Сохранить", null)
            .create().apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val name = input.text.toString().trim()
                        if (name.isEmpty()) { input.error = "Введите название"; return@setOnClickListener }
                        dismiss()
                        runDb({ db.saveCategory(name, current?.id) to db.categories() }) { (id, categories) ->
                            setItems(category, categories, categories.first { it.id == id })
                            reload()
                        }
                    }
                }
                show()
            }
    }

    private fun saveExpense() {
        val minor = parseMinor(amount.text.toString())
        if (minor == null) {
            amount.error = "Введите сумму больше нуля, максимум две цифры после запятой"
            amount.requestFocus()
            return
        }
        val selected = category.selectedItem as? Category ?: return
        val code = currency.selectedItem as? String ?: return
        val savedDate = date
        val note = comment.text.toString()
        val save = findViewById<Button>(R.id.save)
        save.isEnabled = false
        runDb({ db.add(savedDate, minor, code, selected.id, note) }, { save.isEnabled = true }) {
            amount.text.clear()
            comment.text.clear()
            month = YearMonth.from(savedDate)
            date = LocalDate.now()
            showDate()
            reload()
            Toast.makeText(this, "Трата сохранена", Toast.LENGTH_SHORT).show()
        }
    }

    private fun reload() {
        val target = month
        findViewById<TextView>(R.id.month).text = month.format(monthFormat)
        findViewById<Button>(R.id.next).isEnabled = month < YearMonth.now()
        runDb({ db.entries(target) }) { entries ->
            if (month != target) return@runDb
            val totals = report(entries, target)
            findViewById<TextView>(R.id.summary).text = totals.entries.joinToString("\n\n") { (code, group) ->
                val lines = group.categories.map { (name, sum) -> "$name   ${money(sum, code)}" }
                (listOf("Итого   ${money(group.total, code)}") + lines).joinToString("\n")
            }.ifEmpty { "За этот месяц трат пока нет" }
            val history = findViewById<LinearLayout>(R.id.history)
            history.removeAllViews()
            for (entry in entries) {
                history.addView(TextView(this).apply {
                    textSize = 16f
                    setPadding(0, 12, 0, 12)
                    text = listOf("${entry.category}  ·  ${money(entry.amount.toBigInteger(), entry.currency)}",
                        entry.date.format(dateFormat), entry.comment).filter(String::isNotEmpty).joinToString("\n")
                })
            }
        }
    }
}
