package org.ghiras.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.Config
import org.ghiras.app.data.Admin
import org.ghiras.app.data.Media
import org.ghiras.app.data.OrphanSchema
import org.ghiras.app.data.RegPortal

// تسجيل يتيم جديد من التطبيق: الرمز ← البيانات والصور ← الإرسال المشفّر ← رقم المرجع
@Composable
fun RegFlow(close: () -> Unit) {
    val p = P; val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope()
    val portal = remember { RegPortal() }; var step by remember { mutableStateOf("code") }; var code by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var err by remember { mutableStateOf("") }; var ref by remember { mutableStateOf("") }
    val v = remember { mutableStateMapOf<String, String>() }; var waSame by remember { mutableStateOf(true) }
    val photos = remember { mutableStateMapOf<String, RegPortal.Photo>() }; var thumb by remember { mutableStateOf<String?>(null) }; var kind by remember { mutableStateOf("") }
    BackHandler { if (step == "form") step = "code" else close() }
    fun take(bm: Bitmap?) { val k = kind; if (bm == null || k.isEmpty()) return
        scope.launch { runCatching { withContext(Dispatchers.Default) { val (b, w, h) = RegPortal.compress(bm, k); if (k == "portrait") thumb = Media.thumb(bm); RegPortal.Photo(b, w, h) } }.onSuccess { photos[k] = it }.onFailure { toast.show(it.message ?: "تعذّرت قراءة الصورة", "error") } } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) take(runCatching { decodeUri(ctx, uri) }.getOrNull()) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { take(it) }
    var pick by remember { mutableStateOf<String?>(null) }
    val labels = remember { OrphanSchema.FIELDS.associate { it.k to it.l } + mapOf("guardianNid" to "رقم هوية الوصي", "accountNumber" to "رقم الحساب") }
    Box(Modifier.fillMaxSize().gateBg().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 24.dp), Alignment.TopCenter) {
        val shape = webShape(30.dp, 10.dp)
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().rise(0).clip(shape).background(p.card).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Mark(44.dp); Column(Modifier.weight(1f)) { T(Config.NAME, weight = FontWeight.SemiBold); T("تسجيل يتيم جديد", size = F.f200, color = p.ink2) }; SquareBtn("x", close, "إغلاق") }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("code", "form", "done").forEachIndexed { i, s -> Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (listOf("code", "form", "done").indexOf(step) >= i) p.primary else p.line)) } }
            when (step) {
                "code" -> {
                    T("أدخل رمز التسجيل الذي أرسلته لك الجمعية.", color = p.ink2)
                    Field("رمز التسجيل (8 خانات)", code, { code = RegPortal.normCode(it).let(Admin::fmtCode) }, ltr = true)
                    if (err.isNotEmpty()) T(err, color = p.danger, size = F.f200)
                    Btn("متابعة", { busy = true; err = ""; scope.launch { runCatching { withContext(Dispatchers.IO) { portal.verify(code) } }.onSuccess { step = "form" }.onFailure { err = it.message ?: "تعذّر التحقق" }; busy = false } }, Modifier.fillMaxWidth(), icon = "key", busy = busy, enabled = RegPortal.normCode(code).length == 8)
                }
                "form" -> {
                    T("الحقول كلها مطلوبة. تُشفَّر البيانات والصور على جهازك قبل الإرسال.", size = F.f200, color = p.ink2)
                    listOf("بيانات الطفل" to listOf("nameAr", "nid", "dob"), "الشهيد" to listOf("martyrName", "martyrDate"), "الوصي والتواصل" to listOf("guardianName", "guardianRelation", "guardianNid", "contactPhone", "whatsapp"), "حساب استلام الكفالة" to listOf("walletType", "accountNumber")).forEach { (t, fs) ->
                        T(t, size = F.f300, weight = FontWeight.SemiBold)
                        fs.forEach { f -> when {
                            f in OrphanSchema.OPTS -> SelectField(labels[f] ?: f, v[f].orEmpty(), OrphanSchema.OPTS.getValue(f)) { v[f] = it }
                            f == "whatsapp" -> { Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).pressable({ waSame = !waSame }), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) { T("واتساب على رقم التواصل نفسه"); Toggle(waSame) }
                                if (!waSame) Field(labels[f] ?: f, v[f].orEmpty(), { v[f] = it.take(16) }, ltr = true, keyboard = KeyboardType.Phone) }
                            f == "dob" || f == "martyrDate" -> SelectLike(labels[f] ?: f, v[f].orEmpty(), "calendar") { val d = runCatching { java.time.LocalDate.parse(v[f]) }.getOrDefault(java.time.LocalDate.now().minusYears(if (f == "dob") 8 else 1)); android.app.DatePickerDialog(ctx, { _, y, m, dd -> v[f] = java.time.LocalDate.of(y, m + 1, dd).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).apply { datePicker.maxDate = System.currentTimeMillis() }.show() }
                            else -> Field(labels[f] ?: f, v[f].orEmpty(), { v[f] = it.take(if (f == "accountNumber") 40 else 80) }, ltr = f in setOf("nid", "guardianNid", "contactPhone", "accountNumber"), keyboard = if (f in setOf("nid", "guardianNid")) KeyboardType.Number else if (f == "contactPhone") KeyboardType.Phone else KeyboardType.Text) } }
                    }
                    T("الصور", size = F.f300, weight = FontWeight.SemiBold)
                    (RegPortal.REQ + RegPortal.OPT).chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { k -> val ok = k in photos; val sh = RoundedCornerShape(16.dp)
                        Row(Modifier.weight(1f).heightIn(min = 56.dp).clip(sh).background(if (ok) p.ok.copy(.08f) else p.card2).border(1.dp, if (ok) p.ok.copy(.3f) else p.line, sh).pressable({ pick = k }, .97f, shape = sh).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Ic(if (ok) "check" else Media.SPEC[k]?.icon ?: "doc", 18.dp, if (ok) p.ok else p.ink2); T((Media.SPEC[k]?.label ?: k) + if (k in RegPortal.REQ) " *" else "", Modifier.weight(1f), size = F.f200, maxLines = 2) } }; if (row.size < 2) Spacer(Modifier.weight(1f)) } }
                    if (err.isNotEmpty()) T(err, color = p.danger, size = F.f200)
                    Btn("إرسال الطلب", { val vals = v.toMap() + if (waSame) mapOf("whatsapp" to v["contactPhone"].orEmpty()) else emptyMap()
                        portal.validate(vals, photos.toMap())?.let { err = it; return@Btn }; busy = true; err = ""
                        scope.launch { runCatching { withContext(Dispatchers.IO) { portal.submit(vals, waSame, photos.toMap(), thumb) } }.onSuccess { ref = it; step = "done" }.onFailure { err = it.message ?: "تعذّر الإرسال"; if (it.message in listOf("استُخدم هذا الرمز من قبل", "انتهت مهلة الحجز؛ أدخل الرمز من جديد")) step = "code" }; busy = false } }, Modifier.fillMaxWidth(), icon = "check", busy = busy)
                }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TypeIc("check", p.ok, p.ok, 64.dp); T("وصل طلبك إلى الجمعية", size = F.f500, weight = FontWeight.SemiBold)
                    T("رقم المرجع: $ref", weight = FontWeight.SemiBold, num = true); T("ستتواصل معك الجمعية بعد المراجعة. احتفظ برقم المرجع.", color = p.ink2, align = TextAlign.Center)
                    Btn("إغلاق", close, Modifier.fillMaxWidth())
                }
            }
        }
    }
    pick?.let { k -> Sheet(true, { pick = null }, Media.SPEC[k]?.label ?: k) { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn("التقاط بالكاميرا", { kind = k; pick = null; camera.launch(null) }, Modifier.fillMaxWidth(), icon = "camera")
        Btn("اختيار من المعرض", { kind = k; pick = null; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), kind = BtnKind.Line, icon = "image")
        if (k in photos) Btn("إزالة", { photos.remove(k); pick = null }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost, icon = "trash") } } }
}
