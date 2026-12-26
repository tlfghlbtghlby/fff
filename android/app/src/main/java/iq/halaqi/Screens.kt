package iq.halaqi

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

fun errText(e: Throwable) = if (e is ApiError) e.message ?: "تعذر الاتصال" else "لا يوجد اتصال بالإنترنت"

/** حالة مشتركة: version يزيد مع كل تغيير في القاعدة المحلية فتُعاد قراءة الشاشات. */
class Ctx(val app: App) {
    var version by mutableIntStateOf(0)
    val store get() = app.store
    val shop get() = store.shop!!
    val writable get() = store.me.optBoolean("writable") && ms(shop.str("expires_at")) > System.currentTimeMillis() && !shop.optBoolean("blocked")
    val link get() = "${BuildConfig.SITE_URL}/${shop.str("slug")}"
    fun sorted(t: String) = store.list(t).sortedWith(compareBy({ it.optInt("sort") }, { it.str("name") }))
}

@Composable
fun HalaqiApp(app: App) {
    var logged by remember { mutableStateOf(app.api.session != null) }
    val prefs = remember { app.getSharedPreferences("ui", 0) }
    var theme by remember { mutableStateOf(prefs.getString("theme", "auto")!!) }
    app.api.onSignedOut = { logged = false }
    HalaqiTheme(theme) {
        Surface(Modifier.fillMaxSize()) {
            if (!logged) AuthScreen(app) { logged = true }
            else Main(app, theme, { theme = it; prefs.edit().putString("theme", it).apply() }) { logged = false }
        }
    }
}

@Composable
fun AuthScreen(app: App, done: () -> Unit) {
    var signup by remember { mutableStateOf(false) }
    var login by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var shop by remember { mutableStateOf("") }
    var owner by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val c = LocalContext.current
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), Alignment.Center) {
        LazyColumn(Modifier.padding(24.dp).widthIn(max = 420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            item {
                Title("حلاقي"); Muted("مواعيد محلك مرتبة"); Spacer(Modifier.height(16.dp))
                if (signup) { Input("اسم المحل", shop, { shop = it }, max = 60); Input("اسمك", owner, { owner = it }, max = 60) }
                Input("رقم الهاتف أو البريد", login, { login = it }, max = 100)
                Input(if (signup) "كلمة المرور (8 أحرف على الأقل)" else "كلمة المرور", pass, { pass = it }, password = true, max = 72)
                BigButton(if (signup) "إنشاء الحساب" else "دخول", !busy) {
                    busy = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                if (signup) app.api.signUp(login, pass, shop, owner) else app.api.signIn(login, pass)
                                if (app.store.meta("owner") != app.api.userId) app.store.wipe()
                                app.store.setMeta("owner", app.api.userId)
                            }
                        }.onSuccess { done() }.onFailure { c.toast(errText(it)) }
                        busy = false
                    }
                }
                TextButton({ signup = !signup }) { Text(if (signup) "لدي حساب" else "إنشاء حساب جديد") }
            }
        }
    }
}

@Composable
fun Main(app: App, theme: String, setTheme: (String) -> Unit, loggedOut: () -> Unit) {
    val x = remember { Ctx(app) }
    val scope = rememberCoroutineScope()
    val c = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Pair<JSONObject?, Long?>?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf(today()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(Unit) {
        app.store.onChange = { x.version++ }
        onDispose { app.store.onChange = {} }
    }
    // التغيير المحلي يُرفع فوراً
    LaunchedEffect(x.version) {
        if (app.store.pending > 0) withContext(Dispatchers.IO) { runCatching { app.store.sync(only = emptyList()) } }
    }
    LaunchedEffect(retry) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var first = true
            while (true) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        app.store.sync(only = if (first) null else listOf("bookings"))
                        if (first) runCatching { app.api.rpc("purge_trash") }
                        app.announce()
                    }
                }.onSuccess { error = null; first = false }.onFailure { error = errText(it) }
                x.version++
                delay(30_000)
            }
        }
    }
    val v = x.version
    if (app.store.shop == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            if (error == null) { CircularProgressIndicator(); Muted("لحظة…") }
            else { Text(error!!, textAlign = TextAlign.Center); BigButton("إعادة المحاولة") { error = null; retry++ } }
            TextButton({ scope.launch { withContext(Dispatchers.IO) { app.api.signOut(); app.store.wipe() }; loggedOut() } }) { Text("خروج") }
        }
        return
    }
    LaunchedEffect(Unit) { runCatching { app.schedule() } }
    val guard: (() -> Unit) -> Unit = { if (x.writable) it() else c.toast("انتهى الاشتراك، يمكنك التصفح فقط") }
    val requests = remember(v) { app.pendingBookings() }
    val names = listOf("المواعيد", "الطلبات", "التقارير", "الإعدادات")

    Scaffold(
        bottomBar = {
            NavigationBar {
                names.forEachIndexed { i, n ->
                    NavigationBarItem(tab == i, { tab = i }, { Text(listOf("🗓", "🔔", "📊", "⚙")[i]) },
                        label = { Text(if (i == 1 && requests.isNotEmpty()) "$n (${requests.size})" else n) })
                }
            }
        },
        floatingActionButton = { if (tab == 0) ExtendedFloatingActionButton({ guard { editing = Pair(null, null) } }) { Text("+ حجز") } },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            ExpiryBar(x, v)
            Box(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                when (tab) {
                    0 -> DayScreen(x, v, date, { date = it }, { viewing = it }, { at -> guard { editing = Pair(null, at) } })
                    1 -> LazyColumn {
                        item { Title("طلبات الحجز") }
                        if (requests.isEmpty()) item { Muted("لا توجد طلبات جديدة.") }
                        items(requests, key = { it.getString("id") }) { b ->
                            BookingRow(x, b, true) { viewing = b.getString("id") }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button({ guard { app.store.patch("bookings", b.getString("id"), obj("status" to "confirmed")) } }, Modifier.weight(1f)) { Text("قبول") }
                                GhostButton("رفض", true, Modifier.weight(1f)) { guard { app.store.patch("bookings", b.getString("id"), obj("status" to "cancelled")) } }
                            }
                        }
                    }
                    2 -> ReportsScreen(x, v)
                    else -> SettingsScreen(x, v, theme, setTheme, guard) {
                        scope.launch { withContext(Dispatchers.IO) { app.api.signOut(); app.store.wipe() }; loggedOut() }
                    }
                }
            }
        }
    }
    editing?.let { (b, start) -> BookingForm(x, b, start, date, { date = it }) { editing = null } }
    viewing?.let { id ->
        app.store.row("bookings", id)?.let { b -> BookingActions(x, b, guard, { viewing = null }) { viewing = null; editing = Pair(b, null) } }
    }
}

@Composable
fun ExpiryBar(x: Ctx, v: Int) {
    val c = LocalContext.current
    val left = Math.ceil((ms(x.shop.str("expires_at")) - System.currentTimeMillis()) / 864e5).toInt()
    if (x.writable && left > 10) return
    val wa = x.store.me.optJSONObject("contact")?.str("whatsapp") ?: ""
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (!x.writable) "انتهى الاشتراك: التصفح فقط." else "ينتهي الاشتراك بعد $left يوم. تواصل معنا للتجديد.", Modifier.weight(1f))
            if (wa.isNotEmpty()) TextButton({ c.whatsapp(wa, "مرحباً، أريد تجديد اشتراك حلاقي لمحل ${x.shop.str("name")}") }) { Text("واتساب") }
        }
    }
}

@Composable
fun BookingRow(x: Ctx, b: JSONObject, showDate: Boolean, onClick: () -> Unit) = Tile(onClick) {
    val t = ms(b.str("start_at"))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(clock(t), Modifier.width(86.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Column(Modifier.weight(1f)) {
            Text(b.str("customer_name"), fontWeight = FontWeight.Bold)
            Muted(listOf(if (showDate) dayLabel(dayOf(t)) else "", b.str("service_names"),
                if (x.store.list("staff").size > 1) x.store.row("staff", b.str("staff_id"))?.str("name") ?: "" else "").filter { it.isNotEmpty() }.joinToString(" · "))
        }
        Muted(if (b.str("status") == "pending") "جديد" else STATUS[b.str("status")] ?: "")
    }
}

@Composable
fun DayScreen(x: Ctx, v: Int, date: LocalDate, setDate: (LocalDate) -> Unit, view: (String) -> Unit, addAt: (Long) -> Unit) {
    var who by remember { mutableStateOf<String?>(null) }
    val staff = remember(v) { x.sorted("staff").filter { it.optBoolean("active", true) } }
    val all = remember(v, who) { x.store.list("bookings").filter { who == null || it.str("staff_id") == who }.sortedBy { ms(it.str("start_at")) } }
    val list = all.filter { dayOf(ms(it.str("start_at"))) == date }
    val now = System.currentTimeMillis()
    val next = all.firstOrNull { it.str("status") == "confirmed" && ms(it.str("end_at")) > now }
    val days = (-1..14).map { today().plusDays(it.toLong()) }.let { if (date in it) it else listOf(date) + it }
    val rowState = rememberLazyListState(1)
    val live = list.filter { it.str("status") in listOf("pending", "confirmed", "done") }
    LazyColumn {
        item { Title(x.shop.str("name")) }
        if (next != null) item {
            val t = ms(next.str("start_at"))
            val mins = (t - now) / 60000
            Tile({ view(next.getString("id")) }) {
                Muted("الزبون التالي · " + when { mins <= 0 -> "الآن"; mins < 60 -> "بعد $mins دقيقة"; else -> "${dayLabel(dayOf(t))} ${clock(t)}" })
                Text(next.str("customer_name"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(next.str("service_names"))
            }
        }
        item {
            LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(days) { d -> FilterChip(d == date, { setDate(d) }, { Text(if (d == today()) "اليوم" else if (d == today().plusDays(1)) "غداً" else dayLabel(d)) }) }
            }
            if (staff.size > 1) Chips(listOf<Pair<String?, String>>(null to "الكل") + staff.map { it.getString("id") as String? to it.str("name") }, { it == who }) { who = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("${live.size} حجز · المنجز ${money(list.filter { it.str("status") == "done" }.sumOf { it.num("price") })}", Modifier.weight(1f))
                DateButton("يوم", date, Modifier, setDate)
            }
        }
        if (list.isEmpty()) item { Muted("لا توجد حجوزات في هذا اليوم.", Modifier.padding(24.dp)) }
        var end = 0L
        list.forEach { b ->
            val s = ms(b.str("start_at"))
            val status = b.str("status")
            if ((who != null || staff.size < 2) && status in listOf("pending", "confirmed") && end > 0 && s - end >= 15 * 60000) {
                val from = end
                item { TextButton({ addAt(from) }, Modifier.fillMaxWidth()) { Text("فراغ ${(s - from) / 60000} دقيقة من ${clock(from)}") } }
            }
            if (status != "cancelled" && status != "no_show") end = maxOf(end, ms(b.str("end_at")))
            item(key = b.getString("id")) { BookingRow(x, b, false) { view(b.getString("id")) } }
        }
        item { Spacer(Modifier.height(88.dp)) }
    }
}

@Composable
fun BookingForm(x: Ctx, b: JSONObject?, startAt: Long?, day: LocalDate, setDay: (LocalDate) -> Unit, close: () -> Unit) {
    val c = LocalContext.current
    val staff = remember { x.sorted("staff").filter { it.optBoolean("active", true) } }
    val services = remember { x.sorted("services").filter { it.optBoolean("active", true) } }
    if (staff.isEmpty()) { LaunchedEffect(Unit) { c.toast("أضف حلاقاً أولاً من الإعدادات"); close() }; return }
    val start0 = remember { b?.let { ms(it.str("start_at")) } ?: startAt ?: ((System.currentTimeMillis() / 300000 + 1) * 300000) }
    var name by remember { mutableStateOf(b?.str("customer_name") ?: "") }
    var phone by remember { mutableStateOf(showPhone(b?.str("customer_phone") ?: "")) }
    var chosen by remember { mutableStateOf(b?.optJSONArray("service_ids")?.strings()?.toSet() ?: emptySet()) }
    var who by remember { mutableStateOf(b?.str("staff_id") ?: staff[0].getString("id")) }
    var date by remember { mutableStateOf(if (b != null || startAt != null) dayOf(start0) else day) }
    var time by remember { mutableStateOf(local(start0).toLocalTime().withSecond(0).withNano(0)) }
    var mins by remember { mutableStateOf(b?.let { ((ms(it.str("end_at")) - start0) / 60000).toString() } ?: "30") }
    var price by remember { mutableStateOf(b?.num("price")?.toString() ?: "0") }
    var note by remember { mutableStateOf(b?.str("note") ?: "") }
    var clash by remember { mutableStateOf<String?>(null) }

    fun save(force: Boolean) {
        if (name.isBlank()) return c.toast("اكتب اسم الزبون").let {}
        val start = at(date, time)
        val end = start + (digits(mins).toLongOrNull() ?: 30).coerceIn(5, 480) * 60000
        val other = x.store.list("bookings").firstOrNull {
            it.str("id") != b?.str("id") && it.str("staff_id") == who && it.str("status") in listOf("pending", "confirmed", "done")
                && ms(it.str("start_at")) < end && ms(it.str("end_at")) > start
        }
        if (other != null && !force) { clash = "الوقت يتعارض مع حجز ${other.str("customer_name")} (${clock(ms(other.str("start_at")))})"; return }
        val picked = services.filter { it.getString("id") in chosen }
        val data = obj("staff_id" to who, "customer_name" to name.trim(), "customer_phone" to if (phone.isBlank()) "" else intlPhone(phone),
            "start_at" to iso(start), "end_at" to iso(end), "service_ids" to JSONArray(picked.map { it.getString("id") }),
            "service_names" to picked.joinToString("، ") { it.str("name") }, "price" to (digits(price).toLongOrNull() ?: 0).coerceAtLeast(0), "note" to note.trim())
        if (b == null) x.store.insert("bookings", data.put("status", "confirmed").put("source", "manual").put("created_at", iso(System.currentTimeMillis())))
        else x.store.patch("bookings", b.getString("id"), data)
        setDay(date); c.toast("حُفظ الحجز"); close()
    }

    Sheet(if (b == null) "حجز جديد" else "تعديل الحجز", close) {
        Input("اسم الزبون", name, { name = it }, max = 60)
        Input("الهاتف (اختياري)", phone, { phone = it }, phone = true, max = 16)
        Muted("الخدمات")
        Chips(services.map { it.getString("id") to it.str("name") }, { it in chosen }) { id ->
            chosen = if (id in chosen) chosen - id else chosen + id
            val picked = services.filter { it.getString("id") in chosen }
            price = picked.sumOf { it.num("price") }.toString()
            mins = picked.sumOf { it.optInt("duration_min") }.let { if (it == 0) 30 else it }.toString()
        }
        if (staff.size > 1) { Muted("الحلاق"); Chips(staff.map { it.getString("id") to it.str("name") }, { it == who }) { who = it } }
        DateButton("اليوم", date) { date = it }
        TimeButton("الوقت", time) { time = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Input("المدة بالدقائق", mins, { mins = it }, Modifier.weight(1f), number = true, max = 3)
            Input("السعر", price, { price = it }, Modifier.weight(1f), number = true, max = 9)
        }
        Input("ملاحظة", note, { note = it }, max = 300)
        BigButton("حفظ") { save(false) }
    }
    clash?.let { msg ->
        AlertDialog({ clash = null }, confirmButton = { TextButton({ clash = null; save(true) }) { Text("احفظ رغم ذلك") } },
            dismissButton = { TextButton({ clash = null }) { Text("رجوع") } }, text = { Text(msg) })
    }
}

@Composable
fun BookingActions(x: Ctx, b: JSONObject, guard: (() -> Unit) -> Unit, close: () -> Unit, edit: () -> Unit) {
    val c = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val id = b.getString("id")
    val status = b.str("status")
    val t = ms(b.str("start_at"))
    val phone = b.str("customer_phone")
    val set: (String) -> Unit = { s -> guard { x.store.patch("bookings", id, obj("status" to s)); close() } }
    val whenText = "${dayLabel(dayOf(t))} الساعة ${clock(t)}"
    Sheet(b.str("customer_name"), close) {
        Muted(STATUS[status] + if (b.str("source") == "web") " · من الموقع" else "")
        Text(whenText)
        Text(listOf(b.str("service_names"), money(b.num("price")), x.store.row("staff", b.str("staff_id"))?.str("name") ?: "").filter { it.isNotEmpty() }.joinToString(" · "))
        if (b.str("note").isNotEmpty()) Muted(b.str("note"))
        if (status == "pending") BigButton("قبول الحجز") { set("confirmed") }
        if (status == "confirmed") BigButton("تم الحلاقة") { set("done") }
        if (phone.isNotEmpty()) {
            GhostButton("واتساب") {
                c.whatsapp(phone, if (status == "cancelled") "مرحباً ${b.str("customer_name")}، نعتذر عن موعد $whenText في ${x.shop.str("name")}. يمكنك الحجز من جديد: ${x.link}"
                else "مرحباً ${b.str("customer_name")}، موعدك في ${x.shop.str("name")} $whenText${if (status == "confirmed") " مؤكد" else ""}.")
            }
            GhostButton("اتصال") { c.open("tel:" + showPhone(phone)) }
        }
        GhostButton("تعديل") { guard(edit) }
        if (status == "confirmed") GhostButton("لم يحضر") { set("no_show") }
        if (status == "pending" || status == "confirmed") GhostButton(if (status == "pending") "رفض الحجز" else "إلغاء الحجز", true) { set("cancelled") }
        if (status == "cancelled" || status == "no_show") GhostButton("إرجاعه مؤكداً") { set("confirmed") }
        GhostButton(if (confirm) "اضغط مرة أخرى للحذف" else "حذف إلى المحذوفات", true) {
            if (confirm) guard { x.store.remove("bookings", id); close() } else confirm = true
        }
    }
}

@Composable
fun ReportsScreen(x: Ctx, v: Int) {
    val c = LocalContext.current
    var q by remember { mutableStateOf("") }
    val all = remember(v) { x.store.list("bookings") }
    val month = today().toString().take(7)
    val inMonth = all.filter { dayOf(ms(it.str("start_at"))).toString().startsWith(month) }
    val clients = remember(v) {
        all.filter { it.str("status") != "cancelled" }.groupBy { it.str("customer_phone").ifEmpty { it.str("customer_name") } }.values.map { g ->
            val last = g.maxBy { ms(it.str("start_at")) }
            Triple(last, g.count { it.str("status") == "done" }, last.str("customer_name") + showPhone(last.str("customer_phone")))
        }.sortedByDescending { it.second }
    }
    @Composable
    fun stat(title: String, l: List<JSONObject>) = Tile {
        val done = l.filter { it.str("status") == "done" }
        Muted(title)
        Text(money(done.sumOf { it.num("price") }), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Muted("${done.size} منجز · ${l.count { it.str("status") == "no_show" }} لم يحضر")
    }
    LazyColumn {
        item { Title("التقارير") }
        item { stat("اليوم", all.filter { dayOf(ms(it.str("start_at"))) == today() }) }
        item { stat("هذا الشهر", inMonth) }
        item { Title("حسب الحلاق (هذا الشهر)") }
        items(x.sorted("staff")) { f -> stat(f.str("name"), inMonth.filter { it.str("staff_id") == f.str("id") }) }
        item { Title("الزبائن"); Input("بحث بالاسم أو الرقم", q, { q = it }) }
        items(clients.filter { q in it.third }.take(100)) { (last, n, _) ->
            Tile {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(last.str("customer_name"), fontWeight = FontWeight.Bold)
                        Muted("$n زيارة · آخر موعد ${dayLabel(dayOf(ms(last.str("start_at"))))}")
                    }
                    if (last.str("customer_phone").isNotEmpty()) TextButton({ c.whatsapp(last.str("customer_phone")) }) { Text("واتساب") }
                }
            }
        }
    }
}

fun qr(text: String): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 480, 480)
    return Bitmap.createBitmap(480, 480, Bitmap.Config.RGB_565).apply {
        for (i in 0 until 480) for (j in 0 until 480) setPixel(i, j, if (m[i, j]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
}
