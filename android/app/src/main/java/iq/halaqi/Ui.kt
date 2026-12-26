package iq.halaqi

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun HalaqiTheme(mode: String, content: @Composable () -> Unit) {
    val dark = mode == "dark" || (mode != "light" && isSystemInDarkTheme())
    val colors = if (dark) darkColorScheme(
        primary = Color(0xFFD9A441), onPrimary = Color(0xFF1A1408), primaryContainer = Color(0xFFD9A441), onPrimaryContainer = Color(0xFF1A1408), secondaryContainer = Color(0xFF3A2F17), onSecondaryContainer = Color(0xFFF1EDE4),
        background = Color(0xFF111010), surface = Color(0xFF111010), onBackground = Color(0xFFF1EDE4), onSurface = Color(0xFFF1EDE4),
        surfaceVariant = Color(0xFF1B1A18), onSurfaceVariant = Color(0xFFA39B8D), surfaceContainer = Color(0xFF1B1A18), surfaceContainerLow = Color(0xFF191816),
        surfaceContainerHigh = Color(0xFF22201D), surfaceContainerHighest = Color(0xFF2A2418), outline = Color(0xFF4A453D), error = Color(0xFFEF8673),
    ) else lightColorScheme(
        primary = Color(0xFF8A5A14), onPrimary = Color.White, primaryContainer = Color(0xFF8A5A14), onPrimaryContainer = Color.White, secondaryContainer = Color(0xFFF1E7D4), onSecondaryContainer = Color(0xFF1C1A17),
        background = Color(0xFFF3EFE8), surface = Color(0xFFF3EFE8), onBackground = Color(0xFF1C1A17), onSurface = Color(0xFF1C1A17),
        surfaceVariant = Color(0xFFFFFDF9), onSurfaceVariant = Color(0xFF6F675C), surfaceContainer = Color(0xFFFFFDF9), surfaceContainerLow = Color(0xFFFAF6EF),
        surfaceContainerHigh = Color(0xFFF1E7D4), surfaceContainerHighest = Color(0xFFEBE0CA), outline = Color(0xFFC9BFAC), error = Color(0xFFA8321F),
    )
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
    }
}

fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
fun Context.open(url: String) = runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { toast("لا يوجد تطبيق لفتح الرابط") }
fun Context.whatsapp(phone: String, text: String = "") = open("https://wa.me/${intlPhone(phone)}" + if (text.isEmpty()) "" else "?text=" + Uri.encode(text))
fun Context.copy(s: String) { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", s)); toast("نُسخ الرابط") }

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().padding(vertical = 4.dp).heightIn(min = 52.dp), enabled = enabled) { Text(text) }

@Composable
fun GhostButton(text: String, danger: Boolean = false, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) =
    OutlinedButton(onClick, modifier.padding(vertical = 4.dp).heightIn(min = 52.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)) { Text(text) }

@Composable
fun Input(label: String, value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), number: Boolean = false, phone: Boolean = false, password: Boolean = false, max: Int = 200) =
    OutlinedTextField(value, { onValue(it.take(max)) }, modifier.padding(vertical = 4.dp), label = { Text(label) }, singleLine = max <= 200,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = when { password -> KeyboardType.Password; number -> KeyboardType.Number; phone -> KeyboardType.Phone; else -> KeyboardType.Text }))

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(checked, onChange)
    }

@Composable
fun Tile(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    val c = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    val body: @Composable ColumnScope.() -> Unit = { Column(Modifier.padding(14.dp), content = content) }
    if (onClick != null) Card(onClick, m, shape = RoundedCornerShape(16.dp), colors = c, content = body)
    else Card(m, shape = RoundedCornerShape(16.dp), colors = c, content = body)
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) = Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
@Composable
fun Title(text: String) = Text(text, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp).imePadding()) {
                Title(title); content()
            }
        }
    }
}

@Composable
fun <T> Chips(options: List<Pair<T, String>>, selected: (T) -> Boolean, onPick: (T) -> Unit) =
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (v, l) -> FilterChip(selected(v), { onPick(v) }, { Text(l) }) }
    }

@Composable
fun DateButton(label: String, value: LocalDate, modifier: Modifier = Modifier.fillMaxWidth(), onPick: (LocalDate) -> Unit) {
    val c = LocalContext.current
    GhostButton("$label: ${value.dayOfMonth}/${value.monthValue}/${value.year}", modifier = modifier) {
        DatePickerDialog(c, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, value.year, value.monthValue - 1, value.dayOfMonth).show()
    }
}
@Composable
fun TimeButton(label: String, value: LocalTime?, modifier: Modifier = Modifier.fillMaxWidth(), onPick: (LocalTime) -> Unit) {
    val c = LocalContext.current
    GhostButton("$label: ${value?.let(::time12) ?: "—"}", modifier = modifier) {
        TimePickerDialog(c, { _, h, m -> onPick(LocalTime.of(h, m)) }, value?.hour ?: 12, value?.minute ?: 0, false).show()
    }
}
