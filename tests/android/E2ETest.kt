package iq.halaqi

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

// يحتاج الخادم المحلي tests/gw.js
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h820dp-xhdpi", application = App::class)
class E2ETest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String) {
        rule.waitForIdle()
        val view = (rule.onAllNodes(isRoot()).onLast().fetchSemanticsNode().root as androidx.compose.ui.platform.ViewRootForTest).view.rootView
        val bmp = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        FileOutputStream(File("/tmp/e2e/a_$name.png")).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun full() {
        val app = ApplicationProvider.getApplicationContext<App>()
        app.api.signIn("07701234567", "newpass999")
        app.store.wipe(); app.store.setMeta("owner", app.api.userId)
        app.store.sync()
        assertNotNull(app.store.shop)
        assertTrue(app.store.list("bookings").size >= 2)

        val staff = app.store.list("staff").first().getString("id")
        val start = at(today().plusDays(1), java.time.LocalTime.of(17, 0))
        val b = app.store.insert("bookings", obj("staff_id" to staff, "customer_name" to "علي من الهاتف", "customer_phone" to "9647712345678",
            "start_at" to iso(start), "end_at" to iso(start + 1800_000), "service_ids" to org.json.JSONArray(), "service_names" to "حلاقة شعر",
            "price" to 10000, "note" to "", "status" to "confirmed", "source" to "manual"))
        app.store.sync(only = emptyList()); assertEquals(0, app.store.pending); assertEquals(0, app.store.failed)
        app.store.patch("bookings", b.getString("id"), obj("status" to "done"))
        app.store.sync(); assertEquals(0, app.store.failed)
        app.store.remove("bookings", b.getString("id")); app.store.restore("bookings", b.getString("id"))
        app.store.sync(); assertEquals(0, app.store.pending + app.store.failed)
        assertEquals("done", app.store.row("bookings", b.getString("id"))!!.str("status"))

        rule.mainClock.autoAdvance = true
        rule.setContent { HalaqiApp(app) }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("+ حجز").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("غداً").performClick(); shot("day")
        rule.onNodeWithText("+ حجز").performClick(); shot("form")
        rule.onNodeWithText("اسم الزبون").performTextInput("حيدر")
        rule.onNodeWithText("حفظ").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(app.store.list("bookings").any { it.str("customer_name") == "حيدر" })
        rule.onNodeWithText("التقارير").performClick(); shot("reports")
        rule.onNodeWithText("الإعدادات").performClick(); shot("settings")
        rule.onNodeWithText("موقع الحجز الخاص بك").performClick(); shot("link")
    }
}
