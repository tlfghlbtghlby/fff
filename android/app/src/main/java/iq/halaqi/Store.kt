package iq.halaqi

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

val TABLES = listOf("staff", "services", "time_off", "bookings")

class Op(val seq: Long, val table: String, val op: String, val id: String, val data: JSONObject, var failed: Boolean)

/** القاعدة المحلية أولاً: الشاشات تقرأ من الهاتف، والتعديلات تدخل طابور الإرسال. */
class Store(context: Context, private val api: Api) : SQLiteOpenHelper(context, "halaqi.db", null, 1) {
    private val data = TABLES.associateWith { ConcurrentHashMap<String, JSONObject>() }
    private val outbox = mutableListOf<Op>()
    private val kv = ConcurrentHashMap<String, String>()
    private val syncLock = Any()
    @Volatile var onChange: () -> Unit = {}

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("create table rows(t text, id text, json text, primary key(t,id))")
        db.execSQL("create table outbox(seq integer primary key, t text, op text, id text, json text, failed int)")
        db.execSQL("create table kv(k text primary key, v text)")
    }
    override fun onUpgrade(db: SQLiteDatabase, o: Int, n: Int) {}

    init {
        val db = readableDatabase
        db.rawQuery("select t,id,json from rows", null).use { while (it.moveToNext()) data[it.getString(0)]?.put(it.getString(1), JSONObject(it.getString(2))) }
        db.rawQuery("select seq,t,op,id,json,failed from outbox order by seq", null).use {
            while (it.moveToNext()) outbox.add(Op(it.getLong(0), it.getString(1), it.getString(2), it.getString(3), JSONObject(it.getString(4)), it.getInt(5) == 1))
        }
        db.rawQuery("select k,v from kv", null).use { while (it.moveToNext()) kv[it.getString(0)] = it.getString(1) }
    }

    fun meta(k: String) = kv[k]
    fun setMeta(k: String, v: String) {
        kv[k] = v
        writableDatabase.insertWithOnConflict("kv", null, ContentValues().apply { put("k", k); put("v", v) }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    val shop: JSONObject? get() = meta("shop")?.let { JSONObject(it) }
    val me: JSONObject get() = meta("me")?.let { JSONObject(it) } ?: JSONObject()

    fun wipe() = synchronized(syncLock) {
        writableDatabase.apply { delete("rows", null, null); delete("outbox", null, null); delete("kv", null, null) }
        data.values.forEach { it.clear() }; synchronized(outbox) { outbox.clear() }; kv.clear()
    }

    fun row(t: String, id: String) = data[t]!![id]
    fun list(t: String) = data[t]!!.values.filter { it.str("deleted_at").isEmpty() }
    fun trash(t: String) = data[t]!!.values.filter { it.str("deleted_at").isNotEmpty() }
    val pending get() = synchronized(outbox) { outbox.count { !it.failed } }
    val failed get() = synchronized(outbox) { outbox.count { it.failed } }

    private fun setRow(t: String, row: JSONObject) {
        data[t]!![row.getString("id")] = row
        writableDatabase.insertWithOnConflict("rows", null, ContentValues().apply {
            put("t", t); put("id", row.getString("id")); put("json", row.toString())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    private fun saveOp(o: Op) {
        writableDatabase.insertWithOnConflict("outbox", null, ContentValues().apply {
            put("seq", o.seq); put("t", o.table); put("op", o.op); put("id", o.id); put("json", o.data.toString()); put("failed", if (o.failed) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    private fun queue(t: String, op: String, id: String, body: JSONObject) = synchronized(outbox) {
        val o = Op(maxOf(System.currentTimeMillis(), (outbox.lastOrNull()?.seq ?: 0) + 1), t, op, id, body, false)
        outbox.add(o); saveOp(o)
    }

    fun insert(t: String, values: JSONObject): JSONObject {
        val row = values.copy().put("id", UUID.randomUUID().toString()).put("shop_id", shop!!.getString("id")).put("deleted_at", JSONObject.NULL)
        setRow(t, row); queue(t, "insert", row.getString("id"), row); onChange(); return row
    }
    fun patch(t: String, id: String, values: JSONObject) {
        val row = row(t, id)!!.copy()
        values.keys().forEach { row.put(it, values.get(it)) }
        setRow(t, row); queue(t, "patch", id, values); onChange()
    }
    fun remove(t: String, id: String) = patch(t, id, obj("deleted_at" to iso(System.currentTimeMillis())))
    fun restore(t: String, id: String) = patch(t, id, obj("deleted_at" to null))

    private fun push() {
        for (o in synchronized(outbox) { outbox.toList() }) {
            if (o.failed) continue
            try {
                if (o.op == "insert") api.call("/rest/v1/${o.table}?on_conflict=id", "POST", o.data, "resolution=ignore-duplicates,return=minimal")
                else {
                    val r = api.call("/rest/v1/${o.table}?id=eq.${o.id}&select=id", "PATCH", o.data, "return=representation") as? JSONArray
                    if (r == null || r.length() == 0) throw ApiError(403, "رفض الحفظ")
                }
            } catch (e: ApiError) {
                if (e.status in 400..499 && e.status !in listOf(401, 408, 429)) { o.failed = true; saveOp(o); continue }
                throw e
            }
            synchronized(outbox) { outbox.remove(o) }
            writableDatabase.delete("outbox", "seq=?", arrayOf(o.seq.toString()))
        }
    }

    private fun pull(t: String): Boolean {
        var filter = meta("cur:$t")?.let { "&updated_at=gt.${api.enc(iso(ms(it) - 10_000))}" } ?: ""
        var changed = false
        while (true) {
            val rows = (api.call("/rest/v1/$t?select=*&order=updated_at.asc,id.asc&limit=500$filter") as JSONArray).objects()
            val held = synchronized(outbox) { outbox.filter { it.table == t }.map { it.id }.toSet() }
            writableDatabase.beginTransaction()
            try {
                for (r in rows) {
                    if (r.getString("id") in held) continue
                    if (data[t]!![r.getString("id")]?.str("updated_at") != r.str("updated_at")) { setRow(t, r); changed = true }
                }
                writableDatabase.setTransactionSuccessful()
            } finally { writableDatabase.endTransaction() }
            val last = rows.lastOrNull() ?: return changed
            setMeta("cur:$t", last.str("updated_at"))
            if (rows.size < 500) return changed
            val u = api.enc(last.str("updated_at"))
            filter = "&or=(updated_at.gt.$u,and(updated_at.eq.$u,id.gt.${last.getString("id")}))"
        }
    }

    fun refreshShop() {
        val me = api.rpc("me") as JSONObject
        me.optJSONObject("shop")?.let { setMeta("shop", it.toString()) }
        setMeta("me", obj("is_admin" to me.optBoolean("is_admin"), "writable" to me.optBoolean("writable"), "contact" to me.optJSONObject("contact")).toString())
    }

    /** مزامنة واحدة في كل وقت؛ force تعيد محاولة ما فشل سابقاً. */
    fun sync(force: Boolean = false, only: List<String>? = null) = synchronized(syncLock) {
        if (api.session == null) return@synchronized
        if (force) synchronized(outbox) { outbox.forEach { if (it.failed) { it.failed = false; saveOp(it) } } }
        push()
        if (only == null) refreshShop()
        var changed = only == null
        for (t in only ?: TABLES) changed = pull(t) || changed
        setMeta("syncedAt", System.currentTimeMillis().toString())
        if (changed) onChange()
    }
}
