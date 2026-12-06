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
    SQLiteOpenHelper(context.applicationContext, "history.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE h (house INTEGER, item INTEGER, t INTEGER, min REAL, qty INTEGER, PRIMARY KEY (house, item, t))")
        createSales(db)
    }

    private fun createSales(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS s (house INTEGER, item INTEGER, t INTEGER, sold INTEGER, value REAL, listed INTEGER, PRIMARY KEY (house, item, t))")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createSales(db)
    }

    /** Estimated sales of one snapshot step (see [Analysis]). */
    fun recordSales(house: Long, time: Long, rows: Map<Int, Analysis.ItemSales>) {
        val hour = time / 3600 * 3600
        val db = writableDatabase
        db.beginTransaction()
        try {
            val st = db.compileStatement("INSERT OR REPLACE INTO s (house, item, t, sold, value, listed) VALUES (?, ?, ?, ?, ?, ?)")
            for ((item, r) in rows) {
                st.bindLong(1, house); st.bindLong(2, item.toLong()); st.bindLong(3, hour)
                st.bindLong(4, r.sold.toLong()); st.bindDouble(5, r.value); st.bindLong(6, r.listed.toLong())
                st.executeInsert()
                st.clearBindings()
            }
            // remember that this hour was measured even if nothing sold
            st.bindLong(1, house); st.bindLong(2, 0); st.bindLong(3, hour)
            st.bindLong(4, 0); st.bindDouble(5, 0.0); st.bindLong(6, 0)
            st.executeInsert()
            db.delete("s", "t < ?", arrayOf((Api.now() - 30L * 86400).toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    class SalesSummary(val items: Map<Int, Analysis.ItemSales>, val hours: Int, val perHour: List<Pair<Long, Double>>)

    fun sales(house: Long, since: Long): SalesSummary {
        val db = readableDatabase
        val items = HashMap<Int, Analysis.ItemSales>()
        db.rawQuery(
            "SELECT item, SUM(sold), SUM(value), SUM(listed) FROM s WHERE house = ? AND t >= ? AND item != 0 GROUP BY item",
            arrayOf(house.toString(), since.toString()),
        ).use { c ->
            while (c.moveToNext()) items[c.getInt(0)] = Analysis.ItemSales(c.getInt(1), c.getDouble(2), c.getInt(3))
        }
        val perHour = mutableListOf<Pair<Long, Double>>()
        db.rawQuery(
            "SELECT t, SUM(value) FROM s WHERE house = ? AND t >= ? GROUP BY t ORDER BY t",
            arrayOf(house.toString(), since.toString()),
        ).use { c ->
            while (c.moveToNext()) perHour.add(c.getLong(0) to c.getDouble(1))
        }
        return SalesSummary(items, perHour.size, perHour)
    }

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
