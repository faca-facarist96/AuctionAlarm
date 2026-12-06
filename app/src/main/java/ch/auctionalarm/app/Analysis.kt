package ch.auctionalarm.app

import android.content.Context
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Estimates sales by comparing two consecutive auction-house snapshots:
 * - an auction that is gone although it still had a long time left counts as sold,
 * - a commodity auction whose quantity went down sold the difference.
 * Cancelled auctions are counted as sold too, so the numbers are estimates.
 */
object Analysis {
    /** Compact auction record for diffing. */
    class Rec(val id: Long, val item: Int, val qty: Int, val unit: Double, val timeLeft: Byte)

    class ItemSales(var sold: Int = 0, var value: Double = 0.0, var listed: Int = 0)

    private const val MAX_GAP = 4 * 3600L

    fun timeLeftCode(s: String): Byte = when (s.uppercase()) {
        "SHORT" -> 0
        "MEDIUM" -> 1
        "LONG" -> 2
        "VERY_LONG" -> 3
        else -> 9
    }

    private fun file(context: Context, house: Long, part: String) =
        File(context.applicationContext.filesDir, "snap_${house}_$part.bin")

    /**
     * Compares [current] with the previously saved snapshot of the same house/part,
     * stores the result in the history database and saves [current] for next time.
     */
    fun process(context: Context, house: Long, part: String, current: List<Rec>, now: Long) {
        val f = file(context, house, part)
        val previous = read(f)
        write(f, current, now)
        if (previous == null) return
        val (prevTime, prevRecs) = previous
        val gap = now - prevTime
        if (gap <= 600 || gap > MAX_GAP) return     // same snapshot again, or too far apart

        val curById = HashMap<Long, Rec>(current.size * 2)
        for (r in current) curById[r.id] = r
        val prevIds = HashSet<Long>(prevRecs.size * 2)
        val result = HashMap<Int, ItemSales>()

        for (p in prevRecs) {
            prevIds.add(p.id)
            val c = curById[p.id]
            if (c == null) {
                // gone: only count it as sold if it would not have expired by now
                if (p.timeLeft == 2.toByte() || p.timeLeft == 3.toByte()) {
                    val s = result.getOrPut(p.item) { ItemSales() }
                    s.sold += p.qty
                    s.value += p.unit * p.qty
                }
            } else if (c.qty < p.qty) {
                val s = result.getOrPut(p.item) { ItemSales() }
                val d = p.qty - c.qty
                s.sold += d
                s.value += p.unit * d
            }
        }
        for (c in current) {
            if (c.id !in prevIds) result.getOrPut(c.item) { ItemSales() }.listed += c.qty
        }
        History.get(context).recordSales(house, now, result)
    }

    private fun write(f: File, recs: List<Rec>, time: Long) {
        val tmp = File(f.path + ".tmp")
        DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), 1 shl 16)).use { out ->
            out.writeInt(1)
            out.writeLong(time)
            out.writeInt(recs.size)
            for (r in recs) {
                out.writeLong(r.id); out.writeInt(r.item); out.writeInt(r.qty)
                out.writeDouble(r.unit); out.writeByte(r.timeLeft.toInt())
            }
        }
        tmp.renameTo(f)
    }

    private fun read(f: File): Pair<Long, List<Rec>>? {
        if (!f.exists()) return null
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(f), 1 shl 16)).use { inp ->
                if (inp.readInt() != 1) return null
                val time = inp.readLong()
                val n = inp.readInt()
                val list = ArrayList<Rec>(n)
                repeat(n) {
                    list.add(Rec(inp.readLong(), inp.readInt(), inp.readInt(), inp.readDouble(), inp.readByte()))
                }
                time to list
            }
        } catch (e: Exception) {
            null
        }
    }
}
