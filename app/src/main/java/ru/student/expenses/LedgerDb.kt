package ru.student.expenses

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.LocalDate
import java.time.YearMonth

data class Category(val id: Long, val name: String) {
    override fun toString() = name
}

class LedgerDb(context: Context) : SQLiteOpenHelper(context, "ledger.db", null, 1) {
    override fun onConfigure(db: SQLiteDatabase) = db.setForeignKeyConstraintsEnabled(true)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE currencies(code TEXT PRIMARY KEY, name TEXT NOT NULL)")
        db.execSQL("CREATE TABLE categories(id INTEGER PRIMARY KEY, name TEXT NOT NULL UNIQUE CHECK(length(trim(name)) > 0))")
        db.execSQL("""CREATE TABLE expenses(
            id INTEGER PRIMARY KEY, added_date TEXT NOT NULL, amount_minor INTEGER NOT NULL CHECK(amount_minor > 0),
            currency_code TEXT NOT NULL REFERENCES currencies(code), category_id INTEGER NOT NULL REFERENCES categories(id),
            comment TEXT NOT NULL DEFAULT '')""")
        db.execSQL("CREATE INDEX expenses_by_date ON expenses(added_date)")
        db.execSQL("INSERT INTO currencies VALUES ('RUB','Рубль'), ('USD','Доллар США'), ('EUR','Евро')")
        db.execSQL("INSERT INTO categories(name) VALUES ('Еда'), ('Транспорт'), ('Учёба'), ('Другое')")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Нет миграции с версии $oldVersion на $newVersion")
    }

    fun currencies(): List<String> =
        readableDatabase.rawQuery("SELECT code FROM currencies ORDER BY code != 'RUB', code", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    fun categories(): List<Category> =
        readableDatabase.rawQuery("SELECT id,name FROM categories ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(Category(c.getLong(0), c.getString(1))) }
        }

    fun saveCategory(name: String, id: Long?): Long {
        val values = ContentValues().apply { put("name", name.trim()) }
        if (id == null) return writableDatabase.insertOrThrow("categories", null, values)
        check(writableDatabase.update("categories", values, "id=?", arrayOf(id.toString())) == 1)
        return id
    }

    fun add(date: LocalDate, amount: Long, currency: String, category: Long, comment: String) {
        require(!date.isAfter(LocalDate.now()) && amount > 0)
        writableDatabase.insertOrThrow("expenses", null, ContentValues().apply {
            put("added_date", date.toString())
            put("amount_minor", amount)
            put("currency_code", currency)
            put("category_id", category)
            put("comment", comment.trim())
        })
    }

    fun entries(month: YearMonth): List<Expense> {
        val sql = """SELECT e.added_date,e.amount_minor,e.currency_code,c.name,e.comment FROM expenses e
            JOIN categories c ON c.id=e.category_id WHERE e.added_date >= ? AND e.added_date < ?
            ORDER BY e.added_date DESC,e.id DESC"""
        val bounds = arrayOf(month.atDay(1).toString(), month.plusMonths(1).atDay(1).toString())
        return readableDatabase.rawQuery(sql, bounds).use { c ->
            buildList {
                while (c.moveToNext()) add(Expense(LocalDate.parse(c.getString(0)), c.getLong(1),
                    c.getString(2), c.getString(3), c.getString(4)))
            }
        }
    }
}
