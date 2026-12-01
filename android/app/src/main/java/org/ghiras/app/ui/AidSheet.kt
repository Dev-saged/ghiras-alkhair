package org.ghiras.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.core.Text
import org.ghiras.app.data.Cloud
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// تسجيل مساعدة: يُحفظ فوراً على الجهاز ثم يُرسل للفريق ويصل إشعار لليتيم
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AidSheet(cloud: Cloud, preset: String?, close: () -> Unit) {
    val p = LocalPal.current; val scope = rememberCoroutineScope(); val haptic = LocalHapticFeedback.current
    var orphan by remember { mutableStateOf(preset) }; var q by remember { mutableStateOf("") }
    var type by remember { mutableStateOf<String?>(null) }; var qty by remember { mutableStateOf("1") }; var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }; var pick by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val types by produceState(emptyList<JSONObject>()) { value = withContext(Dispatchers.IO) { cloud.store.list("aidTypes").filter { it.optInt("active", 1) != 0 }.sortedBy { it.optString("name") } } }
    val orphans by produceState(emptyList<JSONObject>()) { value = withContext(Dispatchers.IO) { cloud.store.list("orphans") } }
    ModalBottomSheet(onDismissRequest = close, containerColor = p.card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("تسجيل مساعدة", style = MaterialTheme.typography.titleLarge)
            val o = orphans.firstOrNull { it.optString("id") == orphan }
            if (o == null) {
                OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("اختر اليتيم: الاسم أو الرمز") }, leadingIcon = { Icon(Ic.search, null) }, singleLine = true)
                val nq = Text.normalizeAr(q).removePrefix("or")
                LazyColumn(Modifier.heightIn(max = 260.dp)) { items(orphans.filter { nq.isBlank() || Text.normalizeAr(it.optString("nameAr")).contains(nq) || it.optString("code").startsWith(nq.trim()) }.take(40), key = { it.optString("id") }) { x ->
                    Row56({ orphan = x.optString("id") }) { Text(x.optString("nameAr"), Modifier.weight(1f)); Text("OR${x.optString("code")}", color = p.ink3) } } }
            } else {
                Row56(if (preset == null) ({ orphan = null }) else null) { TypeIc(Ic.orphans, p.brand); Column(Modifier.weight(1f)) { Text(o.optString("nameAr"), fontWeight = FontWeight.Medium); Text("OR${o.optString("code")}", color = p.ink3, style = MaterialTheme.typography.labelMedium) } }
                Text("نوع المساعدة", color = p.ink2, style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(types, key = { it.optString("id") }) { t ->
                    FilterChip(type == t.optString("id"), { type = t.optString("id"); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }, label = { Text(t.optString("name")) }, modifier = Modifier.heightIn(min = 44.dp)) } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(qty, { qty = it.filter { c -> c.isDigit() || c == '.' }.take(7) }, Modifier.weight(1f), label = { Text("الكمية") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    OutlinedButton({ pick = true }, Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(12.dp)) { Icon(Ic.calendar, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(date) }
                }
                OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("ملاحظة (اختياري)") }, maxLines = 3)
                if (err.isNotEmpty()) Text(err, color = p.danger)
                Button({
                    val t = type ?: run { err = "اختر نوع المساعدة"; return@Button }; busy = true; err = ""
                    scope.launch { try { withContext(Dispatchers.IO) { cloud.addAid(o.optString("id"), t, date, qty.toDoubleOrNull(), note.trim()) }; haptic.performHapticFeedback(HapticFeedbackType.LongPress); close(); withContext(Dispatchers.IO) { cloud.sync() } } catch (e: Exception) { err = e.message ?: "تعذّر الحفظ" } finally { busy = false } }
                }, Modifier.fillMaxWidth().height(52.dp), enabled = !busy, shape = RoundedCornerShape(16.dp)) { Text("حفظ وإرسال") }
            }
        }
    }
    if (pick) {
        val st = rememberDatePickerState(initialSelectedDateMillis = LocalDate.parse(date).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(), selectableDates = object : SelectableDates { override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis() })
        DatePickerDialog(onDismissRequest = { pick = false }, confirmButton = { TextButton({ st.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }; pick = false }) { Text("تم") } }) { DatePicker(st) }
    }
}
