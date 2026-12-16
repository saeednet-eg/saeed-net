package com.saeed.idscan
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
/** One scanned card and the fields that go with it. */
data class CardRecord(
    val name: String = "",
    val mobile: String = "",
    val nationalId: String = "",
    val file: String = "",
    val date: String = "",
    val favorite: Boolean = false
)
/**
 * Stores the scanned cards (with whatever fields the user typed or the OCR filled) so the
 * Excel export can list them all. The file is encrypted with a keystore key.
 */
object CardStore {
    private const val FILE_NAME = "cards.json"
    fun load(context: android.content.Context): MutableList<CardRecord> {
        val out = ArrayList<CardRecord>()
        val text = SecureStore.read(File(context.filesDir, FILE_NAME)) ?: return out
        if (text.isBlank()) return out
        return try {
            val arr = JSONArray(text)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(
                    CardRecord(
                        name = o.optString("name"),
                        mobile = o.optString("mobile"),
                        nationalId = o.optString("nationalId"),
                        file = o.optString("file"),
                        date = o.optString("date"),
                        favorite = o.optBoolean("favorite", false)
                    )
                )
            }
            out
        } catch (t: Throwable) {
            out
        }
    }
    fun save(context: android.content.Context, records: List<CardRecord>) {
        val arr = JSONArray()
        records.forEach { r ->
            arr.put(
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
        SecureStore.write(context, File(context.filesDir, FILE_NAME), arr.toString())
    }
    /**
     * Adds a card, or updates the one it repeats: same file first, then the same national
     * id, so the sheet never lists the same person twice.
     */
    fun upsert(context: android.content.Context, record: CardRecord): Boolean {
        val list = load(context)
        var index = list.indexOfLast { it.file.isNotEmpty() && it.file == record.file }
        if (index < 0 && record.nationalId.isNotEmpty()) {
            index = list.indexOfLast { it.nationalId == record.nationalId }
        }
        val duplicate = index >= 0 && list[index].file.isNotEmpty() &&
                record.file.isNotEmpty() && list[index].file != record.file
        if (index >= 0) list[index] = record else list.add(record)
        save(context, list)
        return duplicate
    }
    fun remove(context: android.content.Context, record: CardRecord): Boolean {
        val list = load(context)
        val index = list.indexOfLast { it.file == record.file && it.date == record.date }
        if (index < 0) return false
        list.removeAt(index)
        save(context, list)
        return true
    }
    fun toggleFavorite(context: android.content.Context, record: CardRecord): CardRecord? {
        val list = load(context)
        val index = list.indexOfLast { it.file == record.file && it.date == record.date }
        if (index < 0) return null
        val updated = list[index].copy(favorite = !list[index].favorite)
        list[index] = updated
        save(context, list)
        return updated
    }
    /** Name, mobile or national id contains the query. */
    fun search(context: android.content.Context, query: String): List<CardRecord> {
        val all = load(context)
        val q = query.trim()
        if (q.isEmpty()) return all
        return all.filter {
            it.name.contains(q, true) || it.mobile.contains(q) || it.nationalId.contains(q)
        }
    }
}
