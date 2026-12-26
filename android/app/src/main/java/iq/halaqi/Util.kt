package iq.halaqi

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.Locale

val TZ: ZoneOffset = ZoneOffset.ofHours(3) // بغداد
val DAYS = listOf("الأحد", "الإثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")
val STATUS = mapOf("pending" to "بانتظار الموافقة", "confirmed" to "مؤكد", "done" to "تم", "cancelled" to "ملغى", "no_show" to "لم يحضر")

fun ms(iso: String): Long = runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrDefault(0L)
fun iso(ms: Long): String = Instant.ofEpochMilli(ms).toString()
fun local(ms: Long): OffsetDateTime = Instant.ofEpochMilli(ms).atOffset(TZ)
fun dayOf(ms: Long): LocalDate = local(ms).toLocalDate()
fun at(d: LocalDate, t: LocalTime): Long = d.atTime(t).toInstant(TZ).toEpochMilli()
fun today(): LocalDate = dayOf(System.currentTimeMillis())
fun time12(t: LocalTime): String = String.format(Locale.US, "%d:%02d %s", if (t.hour % 12 == 0) 12 else t.hour % 12, t.minute, if (t.hour < 12) "ص" else "م")
fun clock(ms: Long) = time12(local(ms).toLocalTime())
fun dayLabel(d: LocalDate) = "${DAYS[d.dayOfWeek.value % 7]} ${d.dayOfMonth}/${d.monthValue}"
fun money(n: Long) = String.format(Locale.US, "%,d د.ع", n)

fun digits(s: String) = s.map { c -> "٠١٢٣٤٥٦٧٨٩".indexOf(c).let { if (it >= 0) '0' + it else c } }.joinToString("")
fun intlPhone(s: String): String {
    val d = digits(s).filter { it in '0'..'9' }
    return when {
        Regex("07\\d{9}").matches(d) -> "964" + d.drop(1)
        Regex("7\\d{9}").matches(d) -> "964$d"
        Regex("009647\\d{9}").matches(d) -> d.drop(2)
        else -> d
    }
}
fun showPhone(p: String) = if (Regex("9647\\d{9}").matches(p)) "0" + p.drop(3) else p

fun JSONObject.str(k: String): String = if (isNull(k)) "" else optString(k)
fun JSONObject.num(k: String): Long = if (isNull(k)) 0 else optDouble(k, 0.0).toLong()
fun JSONObject.copy() = JSONObject(toString())
fun obj(vararg p: Pair<String, Any?>) = JSONObject().apply { p.forEach { put(it.first, it.second ?: JSONObject.NULL) } }
fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
fun JSONArray.strings() = (0 until length()).map { getString(it) }
