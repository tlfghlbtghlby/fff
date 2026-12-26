package iq.halaqi

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalTime

@Composable
fun SettingsScreen(x: Ctx, v: Int, theme: String, setTheme: (String) -> Unit, guard: (() -> Unit) -> Unit, logout: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }
    val shop = x.shop

    /** إعدادات المحل تُحفظ مباشرة (تحتاج إنترنت) حتى يظهر خطأ الرابط المكرر فوراً. */
    fun saveShop(data: JSONObject) = guard {
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val r = x.app.api.call("/rest/v1/shops?id=eq.${shop.getString("id")}", "PATCH", data, "return=representation") as JSONArray
                    if (r.length() == 0) throw ApiError(403, "تعذر الحفظ، تحقق من الاشتراك")
                    x.store.setMeta("shop", r.getJSONObject(0).toString())
                }
            }.onSuccess { x.version++; open = ""; c.toast("حُفظ") }.onFailure {
                c.toast(when ((it as? ApiError)?.status) {
                    409 -> "هذا الرابط مستخدم، اختر غيره"
                    400 -> "تحقق من القيم (الرابط: حروف إنكليزية وأرقام وشرطة، 3 أحرف على الأقل)"
                    else -> errText(it)
                })
            }
        }
    }

    @Composable
    fun item(label: String, key: String) = Tile({ open = key }) { Text(label) }

    LazyColumn {
        item {
            Title("الإعدادات")
            item("موقع الحجز الخاص بك", "link"); item("معلومات المحل", "shop"); item("الخدمات والأسعار", "services")
            item("الحلاقون", "staff"); item("الدوام والحجز", "hours"); item("الإجازات وإيقاف الحجز", "off"); item("المحذوفات", "trash")
            Muted("المظهر")
            Chips(listOf("auto" to "حسب الجهاز", "light" to "فاتح", "dark" to "داكن"), { it == theme }, setTheme)
            Tile {
                Text("الاشتراك لغاية ${dayOf(ms(shop.str("expires_at")))}")
                val at = x.store.meta("syncedAt")?.toLongOrNull()
                Muted(listOf(at?.let { "آخر مزامنة ${clock(it)}" } ?: "", if (x.store.pending > 0) "بانتظار الرفع ${x.store.pending}" else "",
                    if (x.store.failed > 0) "تعذر حفظ ${x.store.failed}" else "").filter { it.isNotEmpty() }.joinToString(" · "))
                BigButton(if (syncing) "جارٍ المزامنة…" else "مزامنة الآن", !syncing) {
                    syncing = true
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) { x.store.sync(force = true) } }
                            .onSuccess { c.toast(if (x.store.failed > 0) "تعذر حفظ ${x.store.failed} تعديل" else "تمت المزامنة") }
                            .onFailure { c.toast(errText(it)) }
                        syncing = false; x.version++
                    }
                }
            }
            val contact = x.store.me.optJSONObject("contact")
            contact?.str("whatsapp")?.takeIf { it.isNotEmpty() }?.let { wa -> GhostButton("تواصل واتساب") { c.whatsapp(wa, "مرحباً، أريد تجديد اشتراك برنامج حلاقي لمحل ${shop.str("name")}") } }
            contact?.str("telegram")?.takeIf { it.startsWith("https://t.me/") }?.let { tg -> GhostButton("قناة تيليغرام") { c.open(tg) } }
            GhostButton("تسجيل الخروج", true) { open = "logout" }
            Spacer(Modifier.height(24.dp))
        }
    }

    val close = { open = "" }
    when (open) {
        "logout" -> AlertDialog(close, confirmButton = { TextButton({ close(); logout() }) { Text("خروج") } }, dismissButton = { TextButton(close) { Text("رجوع") } },
            text = { Text(if (x.store.pending + x.store.failed > 0) "توجد تعديلات لم تُرفع وستضيع عند الخروج" else "تسجيل الخروج؟") })
        "link" -> Sheet("موقع الحجز", close) {
            var slug by remember { mutableStateOf(shop.str("slug")) }
            val image = remember(x.link) { qr(x.link).asImageBitmap() }
            Text(x.link)
            Image(image, "رمز موقع الحجز", Modifier.size(230.dp).align(Alignment.CenterHorizontally))
            BigButton("نسخ الرابط") { c.copy(x.link) }
            GhostButton("مشاركة") {
                c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "احجز موعدك في ${shop.str("name")}: ${x.link}"), "مشاركة"))
            }
            GhostButton("فتح الموقع") { c.open(x.link) }
            Input("اسم الرابط (بالإنكليزي)", slug, { slug = it }, max = 30)
            GhostButton("تغيير الرابط") { saveShop(obj("slug" to slug.trim().lowercase())) }
        }
        "shop" -> Sheet("معلومات المحل", close) {
            val fields = listOf("name" to "اسم المحل", "owner_name" to "اسم صاحب المحل", "phone" to "هاتف المحل", "city" to "المدينة", "address" to "العنوان", "about" to "نبذة تظهر للزبون")
            val values = remember { mutableStateMapOf<String, String>().apply { fields.forEach { put(it.first, shop.str(it.first)) } } }
            fields.forEach { (k, l) -> Input(l, values[k]!!, { values[k] = it }, max = when (k) { "about" -> 500; "address" -> 200; "phone" -> 30; else -> 60 }) }
            BigButton("حفظ") { saveShop(obj(*fields.map { it.first to values[it.first]!!.trim() }.toTypedArray())) }
        }
        "hours" -> HoursSheet(shop, close, ::saveShop)
        "services" -> ItemsSheet(x, v, "services", "الخدمات والأسعار", guard, close)
        "staff" -> ItemsSheet(x, v, "staff", "الحلاقون", guard, close)
        "off" -> OffSheet(x, v, guard, close)
        "trash" -> Sheet("المحذوفات", close) {
            val names = mapOf("bookings" to "حجز", "services" to "خدمة", "staff" to "حلاق", "time_off" to "إجازة")
            val items = remember(v) { TABLES.flatMap { t -> x.store.trash(t).map { t to it } }.sortedByDescending { ms(it.second.str("deleted_at")) } }
            Muted("تُحذف نهائياً بعد 30 يوماً.")
            if (items.isEmpty()) Muted("فارغة")
            items.take(100).forEach { (t, r) ->
                Tile {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${names[t]}: ${r.str("customer_name").ifEmpty { r.str("name").ifEmpty { r.str("note") } }}", Modifier.weight(1f))
                        TextButton({ guard { x.store.restore(t, r.getString("id")) } }) { Text("استرجاع") }
                    }
                }
            }
        }
    }
}

private fun time(s: String?): LocalTime? = s?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
private class DayHours(val d: Int, o: JSONObject?) {
    var on by mutableStateOf(o?.optBoolean("on") ?: false)
    var from by mutableStateOf(time(o?.str("from")) ?: LocalTime.of(10, 0))
    var to by mutableStateOf(time(o?.str("to")) ?: LocalTime.of(22, 0))
    var bfrom by mutableStateOf(time(o?.str("bfrom")))
    var bto by mutableStateOf(time(o?.str("bto")))
    fun json() = obj("on" to on, "from" to from.toString(), "to" to to.toString(), "bfrom" to (bfrom?.toString() ?: ""), "bto" to (bto?.toString() ?: ""))
}

@Composable
private fun HoursSheet(shop: JSONObject, close: () -> Unit, save: (JSONObject) -> Unit) = Sheet("أوقات الدوام والحجز", close) {
    val hours = shop.getJSONObject("hours")
    val days = remember { listOf(6, 0, 1, 2, 3, 4, 5).map { DayHours(it, hours.optJSONObject(it.toString())) } }
    var auto by remember { mutableStateOf(shop.optBoolean("auto_confirm")) }
    var open by remember { mutableStateOf(shop.optBoolean("booking_open")) }
    var slot by remember { mutableIntStateOf(shop.optInt("slot_min")) }
    var notice by remember { mutableIntStateOf(shop.optInt("min_notice_min")) }
    var ahead by remember { mutableIntStateOf(shop.optInt("max_days_ahead")) }
    SwitchRow("الحجز من الموقع مفتوح", open) { open = it }
    SwitchRow("قبول حجوزات الموقع تلقائياً", auto) { auto = it }
    Muted("المواعيد المعروضة للزبون كل (دقيقة)")
    Chips(listOf(10, 15, 20, 30, 45, 60).map { it to "$it" }, { it == slot }) { slot = it }
    Muted("أقل مهلة قبل الموعد")
    Chips(listOf(0 to "بلا مهلة", 15 to "ربع ساعة", 30 to "نصف ساعة", 60 to "ساعة", 180 to "3 ساعات", 1440 to "يوم"), { it == notice }) { notice = it }
    Muted("يمكن الحجز لغاية")
    Chips(listOf(0, 1, 3, 7, 14, 30, 60).map { it to if (it == 0) "اليوم فقط" else "$it يوماً" }, { it == ahead }) { ahead = it }
    days.forEach { d ->
        Tile {
            SwitchRow(DAYS[d.d], d.on) { d.on = it }
            if (d.on) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton("من", d.from, Modifier.weight(1f)) { d.from = it }
                    TimeButton("إلى", d.to, Modifier.weight(1f)) { d.to = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeButton("استراحة من", d.bfrom, Modifier.weight(1f)) { d.bfrom = it }
                    TimeButton("إلى", d.bto, Modifier.weight(1f)) { d.bto = it }
                }
                if (d.bfrom != null || d.bto != null) TextButton({ d.bfrom = null; d.bto = null }) { Text("بلا استراحة") }
            }
        }
    }
    BigButton("حفظ") {
        save(obj("hours" to JSONObject().apply { days.forEach { put(it.d.toString(), it.json()) } }, "auto_confirm" to auto, "booking_open" to open,
            "slot_min" to slot, "min_notice_min" to notice, "max_days_ahead" to ahead))
    }
}

@Composable
private fun ItemsSheet(x: Ctx, v: Int, table: String, title: String, guard: (() -> Unit) -> Unit, close: () -> Unit) {
    val c = LocalContext.current
    var editing by remember { mutableStateOf<Pair<Boolean, JSONObject?>>(false to null) }
    val services = table == "services"
    if (!editing.first) Sheet(title, close) {
        remember(v) { x.sorted(table) }.forEach { r ->
            Tile({ guard { editing = true to r } }) {
                Text(if (services) "${r.str("name")} · ${money(r.num("price"))} · ${r.optInt("duration_min")} د" else r.str("name"))
                if (!r.optBoolean("active", true)) Muted("موقوف")
            }
        }
        BigButton("+ إضافة") { guard { editing = true to null } }
    } else Sheet(if (editing.second == null) "إضافة" else "تعديل", { editing = false to null }) {
        val r = editing.second
        var name by remember { mutableStateOf(r?.str("name") ?: "") }
        var price by remember { mutableStateOf(r?.num("price")?.toString() ?: "") }
        var mins by remember { mutableStateOf(r?.optInt("duration_min")?.toString() ?: "30") }
        var active by remember { mutableStateOf(r?.optBoolean("active", true) ?: true) }
        var confirm by remember { mutableStateOf(false) }
        Input(if (services) "اسم الخدمة" else "اسم الحلاق", name, { name = it }, max = 60)
        if (services) {
            Input("السعر بالدينار", price, { price = it }, number = true, max = 9)
            Input("المدة بالدقائق", mins, { mins = it }, number = true, max = 3)
        }
        SwitchRow("ظاهر في الحجز", active) { active = it }
        BigButton("حفظ") {
            val p = digits(price).toLongOrNull() ?: 0
            val m = digits(mins).toIntOrNull() ?: 0
            if (name.isBlank()) c.toast("اكتب الاسم")
            else if (services && (p < 0 || m !in 5..480)) c.toast("المدة من 5 إلى 480 دقيقة والسعر رقم موجب")
            else {
                val data = obj("name" to name.trim(), "active" to active)
                if (services) data.put("price", p).put("duration_min", m)
                if (r == null) x.store.insert(table, data.put("sort", x.store.list(table).size + 1)) else x.store.patch(table, r.getString("id"), data)
                editing = false to null
            }
        }
        if (r != null) GhostButton(if (confirm) "اضغط مرة أخرى للحذف" else "حذف", true) {
            if (confirm) { x.store.remove(table, r.getString("id")); editing = false to null } else confirm = true
        }
    }
}

@Composable
private fun OffSheet(x: Ctx, v: Int, guard: (() -> Unit) -> Unit, close: () -> Unit) = Sheet("الإجازات وإيقاف الحجز", close) {
    val c = LocalContext.current
    val staff = remember(v) { x.sorted("staff") }
    var who by remember { mutableStateOf<String?>(null) }
    var d1 by remember { mutableStateOf(today()) }
    var d2 by remember { mutableStateOf(today()) }
    var t1 by remember { mutableStateOf(LocalTime.of(0, 0)) }
    var t2 by remember { mutableStateOf(LocalTime.of(23, 59)) }
    var note by remember { mutableStateOf("") }
    remember(v) { x.store.list("time_off").filter { ms(it.str("end_at")) > System.currentTimeMillis() }.sortedBy { ms(it.str("start_at")) } }.forEach { o ->
        val a = ms(o.str("start_at")); val b = ms(o.str("end_at"))
        Tile {
            Text("${x.store.row("staff", o.str("staff_id"))?.str("name") ?: "المحل كله"}: ${dayLabel(dayOf(a))} ${clock(a)} ← ${dayLabel(dayOf(b))} ${clock(b)}")
            if (o.str("note").isNotEmpty()) Muted(o.str("note"))
            TextButton({ guard { x.store.remove("time_off", o.getString("id")) } }) { Text("حذف") }
        }
    }
    Muted("لمن")
    Chips(listOf<Pair<String?, String>>(null to "المحل كله") + staff.map { it.getString("id") as String? to it.str("name") }, { it == who }) { who = it }
    DateButton("من يوم", d1) { d1 = it; if (d2 < it) d2 = it }
    TimeButton("الساعة", t1) { t1 = it }
    DateButton("إلى يوم", d2) { d2 = it }
    TimeButton("الساعة", t2) { t2 = it }
    Input("السبب (اختياري)", note, { note = it })
    BigButton("إضافة") {
        guard {
            val a = at(d1, t1); val b = at(d2, t2)
            if (b <= a) c.toast("وقت النهاية قبل البداية")
            else { x.store.insert("time_off", obj("staff_id" to who, "start_at" to iso(a), "end_at" to iso(b), "note" to note.trim())); note = ""; c.toast("أضيفت") }
        }
    }
}
