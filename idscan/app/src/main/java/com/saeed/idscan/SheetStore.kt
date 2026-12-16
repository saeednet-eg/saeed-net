package com.saeed.idscan

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** One sheet: its own rows, its own name. */
data class SheetRecord(
    val id: String,
    val name: String,
    val created: String,
    val rows: List<CardRecord> = emptyList()
)

/**
 * Keeps every sheet separate.
 *
 * Each row belongs to exactly one sheet and the sheet the user is working on is
 * remembered by id. A new sheet starts with no rows at all and never inherits the
 * rows of the sheet before it; the old sheet keeps its own rows untouched.
 *
 * The file is read once and kept in memory; writes happen on a background thread so
 * neither the keystore nor the disk is ever touched from the UI thread.
 */
object SheetStore {
    private const val FILE_NAME = "sheets.json"
    private const val PREFS = "idscan"
    private const val KEY_CURRENT = "currentSheetId"

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "sheets-io").apply { isDaemon = true }
    }
    private val lock = Any()

    @Volatile private var cache: MutableList<SheetRecord>? = null

    private fun now(): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date())

    private fun loadAll(context: Context): MutableList<SheetRecord> {
        val out = ArrayList<SheetRecord>()
        val text = SecureStore.read(File(context.filesDir, FILE_NAME)) ?: return out
        if (text.isBlank()) return out
        return try {
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val rows = ArrayList<CardRecord>()
                val ra = o.optJSONArray("rows") ?: JSONArray()
                for (k in 0 until ra.length()) {
                    val r = ra.getJSONObject(k)
                    rows.add(
                        CardRecord(
                            name = r.optString("name"),
                            mobile = r.optString("mobile"),
                            nationalId = r.optString("nationalId"),
                            file = r.optString("file"),
                            date = r.optString("date"),
                            favorite = r.optBoolean("favorite", false)
                        )
                    )
                }
                out.add(SheetRecord(o.optString("id"), o.optString("name"), o.optString("created"), rows))
            }
            out
        } catch (t: Throwable) {
            out
        }
    }

    /** The one in-memory copy. The first call reads the file; every later call is free. */
    private fun sheets(context: Context): MutableList<SheetRecord> = synchronized(lock) {
        cache ?: loadAll(context).toMutableList().also { cache = it }
    }

    /** True once the file has been read; the UI shows a loading line until then. */
    fun isReady(): Boolean = cache != null

    /** Reads the file on a background thread, then calls back on the UI thread. */
    fun warm(context: Context, onReady: () -> Unit) {
        val app = context.applicationContext
        io.execute {
            sheets(app)
            android.os.Handler(android.os.Looper.getMainLooper()).post { onReady() }
        }
    }

    private fun toJson(sheets: List<SheetRecord>): String {
        val arr = JSONArray()
        sheets.forEach { s ->
            val o = JSONObject()
            o.put("id", s.id)
            o.put("name", s.name)
            o.put("created", s.created)
            val ra = JSONArray()
            s.rows.forEach { r ->
                ra.put(
                    JSONObject().apply {
                        put("name", r.name)
                        put("mobile", r.mobile)
                        put("nationalId", r.nationalId)
                        put("file", r.file)
                        put("date", r.date)
                        put("favorite", r.favorite)
                    }
                )
            }
            o.put("rows", ra)
            arr.put(o)
        }
        return arr.toString()
    }

    /** Serialises now (cheap) and encrypts + writes on the io thread (never on the UI thread). */
    private fun persist(context: Context, sheets: List<SheetRecord>) {
        val text = toJson(sheets)
        val app = context.applicationContext
        val file = File(app.filesDir, FILE_NAME)
        io.execute { SecureStore.write(app, file, text) }
    }

    fun all(context: Context): List<SheetRecord> = sheets(context).toList()

    fun setCurrent(context: Context, id: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CURRENT, id).apply()
    }

    /** The sheet the user is on. Creates the very first sheet on demand. */
    fun current(context: Context): SheetRecord {
        val all = sheets(context)
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CURRENT, null)
        all.firstOrNull { it.id == id }?.let { return it }
        if (all.isNotEmpty()) {
            setCurrent(context, all.last().id)
            return all.last()
        }
        return newSheet(context)
    }

    /** A brand-new empty sheet. Every older sheet stays exactly as it was. */
    fun newSheet(context: Context): SheetRecord {
        val all = sheets(context)
        val sheet = SheetRecord(
            id = "s" + System.currentTimeMillis(),
            name = "شيت " + (all.size + 1),
            created = now(),
            rows = emptyList()
        )
        all.add(sheet)
        persist(context, all.toList())
        setCurrent(context, sheet.id)
        return sheet
    }

    fun addRows(context: Context, records: List<CardRecord>) {
        if (records.isEmpty()) return
        val cur = current(context)
        val all = sheets(context)
        val i = all.indexOfFirst { it.id == cur.id }
        if (i < 0) return
        all[i] = all[i].copy(rows = all[i].rows + records)
        persist(context, all.toList())
    }

    fun removeRow(context: Context, record: CardRecord) {
        val cur = current(context)
        val all = sheets(context)
        val i = all.indexOfFirst { it.id == cur.id }
        if (i < 0) return
        val rows = all[i].rows.toMutableList()
        val k = rows.indexOfLast { it.file == record.file && it.date == record.date && it.name == record.name && it.mobile == record.mobile }
        if (k < 0) return
        rows.removeAt(k)
        all[i] = all[i].copy(rows = rows)
        persist(context, all.toList())
    }

    fun rename(context: Context, id: String, name: String) {
        val all = sheets(context)
        val i = all.indexOfFirst { it.id == id }
        if (i < 0 || name.isBlank()) return
        all[i] = all[i].copy(name = name.trim())
        persist(context, all.toList())
    }

    fun clearRows(context: Context, id: String) {
        val all = sheets(context)
        val i = all.indexOfFirst { it.id == id }
        if (i < 0) return
        all[i] = all[i].copy(rows = emptyList())
        persist(context, all.toList())
    }

    fun delete(context: Context, id: String) {
        val all = sheets(context)
        all.removeAll { it.id == id }
        persist(context, all.toList())
        if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CURRENT, null) == id) {
            all.lastOrNull()?.let { setCurrent(context, it.id) }
        }
    }
}
