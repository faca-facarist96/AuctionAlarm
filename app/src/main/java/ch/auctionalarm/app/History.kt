package ch.auctionalarm.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class PricePoint(val time: Long, val min: Double, val qty: Int)

/**
 * Hourly price history per auction house and item (lowest unit price and
 * quantity on offer). Kept for 30 days.
 */
class History private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "history.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE h (house INTEGER, item INTEGER, t INTEGER, min REAL, qty INTEGER, PRIMARY KEY (house, item, t))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    /** Records one snapshot; [time] is rounded down to the hour. */
    fun record(house: Long, time: Long, rows: Collection<Triple<Int, Double, Int>>) {
        if (rows.isEmpty()) return
        val hour = time / 3600 * 3600
        val db = writableDatabase
        db.beginTransaction()
        try {
            val st = db.compileStatement("INSERT OR REPLACE INTO h (house, item, t, min, qty) VALUES (?, ?, ?, ?, ?)")
            for ((item, min, qty) in rows) {
                st.bindLong(1, house); st.bindLong(2, item.toLong()); st.bindLong(3, hour)
                st.bindDouble(4, min); st.bindLong(5, qty.toLong())
                st.executeInsert()
                st.clearBindings()
            }
            db.delete("h", "t < ?", arrayOf((Api.now() - 30L * 86400).toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun series(house: Long, item: Int, since: Long): List<PricePoint> {
        val out = mutableListOf<PricePoint>()
        readableDatabase.rawQuery(
            "SELECT t, min, qty FROM h WHERE house = ? AND item = ? AND t >= ? ORDER BY t",
            arrayOf(house.toString(), item.toString(), since.toString()),
        ).use { c ->
            while (c.moveToNext()) out.add(PricePoint(c.getLong(0), c.getDouble(1), c.getInt(2)))
        }
        return out
    }

    /**
     * Typical price per item: median of the hourly lowest prices over the last
     * [days] days, for items with at least [minPoints] data points.
     */
    fun typical(house: Long, days: Int = 7, minPoints: Int = 3): Map<Int, Double> {
        val byItem = HashMap<Int, MutableList<Double>>()
        readableDatabase.rawQuery(
            "SELECT item, min FROM h WHERE house = ? AND t >= ?",
            arrayOf(house.toString(), (Api.now() - days * 86400L).toString()),
        ).use { c ->
            while (c.moveToNext()) byItem.getOrPut(c.getInt(0)) { mutableListOf() }.add(c.getDouble(1))
        }
        val out = HashMap<Int, Double>()
        for ((item, values) in byItem) {
            if (values.size < minPoints) continue
            values.sort()
            out[item] = values[values.size / 2]
        }
        return out
    }

    /** Number of hours with data, to tell the user how much history exists. */
    fun hours(house: Long): Int {
        readableDatabase.rawQuery("SELECT COUNT(DISTINCT t) FROM h WHERE house = ?", arrayOf(house.toString())).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    companion object {
        @Volatile private var instance: History? = null
        fun get(context: Context): History = instance ?: synchronized(this) {
            instance ?: History(context).also { instance = it }
        }
    }
}
