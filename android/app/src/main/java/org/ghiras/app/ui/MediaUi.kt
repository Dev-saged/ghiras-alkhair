package org.ghiras.app.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.Files
import org.ghiras.app.data.Media
import org.json.JSONObject
import java.io.File

fun thumbBitmap(d: String?): ImageBitmap? = d?.takeIf { it.startsWith("data:image/") }?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() }
    ?.let { runCatching { val b = java.util.Base64.getDecoder().decode(it); BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }

private const val MAX_SIDE = 2400
fun decodeUri(ctx: android.content.Context, uri: android.net.Uri): Bitmap = if (Build.VERSION.SDK_INT >= 28)
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, i, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val m = maxOf(i.size.width, i.size.height); if (m > MAX_SIDE) { val r = MAX_SIDE.toFloat() / m; d.setTargetSize((i.size.width * r).toInt().coerceAtLeast(1), (i.size.height * r).toInt().coerceAtLeast(1)) } }
else {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
    var n = 1; while (maxOf(o.outWidth, o.outHeight) / (n * 2) >= MAX_SIDE) n *= 2
    val b = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = n }) } ?: error("تعذّرت قراءة الصورة")
    val deg = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { when (android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f } } }.getOrDefault(0f)
    if (deg == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(deg) }, true)
}

// المرفقات: صورة شخصية ووثائق، تُضغط وتُشفّر على الجهاز ثم تُرفع
@Composable
fun MediaSection(app: AppState, caps: Caps, o: JSONObject, editable: Boolean = caps.can("orphans.write")) {
    val p = P; val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val sync by app.cloud.state.collectAsState()
    val oid = o.optString("id"); val have = remember(sync.rev, oid) { app.cloud.media.of(oid) }
    var kind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }; var view by remember { mutableStateOf<String?>(null) }; var pick by remember { mutableStateOf<String?>(null) }
    fun ingest(bm: Bitmap?, k: String) { if (bm == null) return
        scope.launch {
            runCatching { withContext(Dispatchers.Default) { val (b, w, h) = Media.compress(bm, k); app.cloud.media.put(oid, k, b, w, h)
                if (k == "portrait") app.cloud.repo.save("orphans", mapOf("thumb" to Media.thumb(bm)), oid, reason = "صورة شخصية") } }
                .onSuccess { toast.show("حُفظ «${Media.SPEC.getValue(k).label}»"); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر حفظ الصورة", "error") }
        } }
    fun load(uri: android.net.Uri, k: String, after: () -> Unit = {}) { scope.launch { val bm = withContext(Dispatchers.IO) { runCatching { decodeUri(ctx, uri) }.getOrNull() }; after(); if (bm == null) toast.show("تعذّرت قراءة الصورة", "error") else ingest(bm, k) } }
    var shot by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> val k = kind; if (uri != null && k != null) load(uri, k) }
    // صورة بدقة الكاميرا الكاملة عبر ملف مؤقت يُحذف فور تشفيرها
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val f = File(shot); val k = kind; if (ok && k != null && f.length() > 0) load(android.net.Uri.fromFile(f), k) { f.delete() } else f.delete() }
    SecCardO("camera", "المرفقات", "${have.size} من ${Media.SPEC.size}") {
        Media.SPEC.entries.chunked(2).forEach { row -> Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { (k, sp) -> val m = have[k]; val shape = RoundedCornerShape(16.dp)
                Row(Modifier.weight(1f).heightIn(min = 56.dp).clip(shape).background(if (m != null) p.ok.copy(.08f) else p.card2).border(1.dp, if (m != null) p.ok.copy(.3f) else p.line, shape)
                    .pressable({ if (m != null) view = m.optString("id") else if (editable) pick = k }, .97f, shape = shape).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Ic(if (m != null) "check" else sp.icon, 18.dp, if (m != null) p.ok else p.ink2); T(sp.label, Modifier.weight(1f), size = F.f200, weight = FontWeight.Medium, maxLines = 2)
                } }
            if (row.size < 2) Spacer(Modifier.weight(1f)) } }
    }
    pick?.let { k -> Sheet(true, { pick = null }, Media.SPEC.getValue(k).label) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Btn("التقاط بالكاميرا", { kind = k; pick = null; val f = File(File(ctx.cacheDir, "in").apply { mkdirs() }, "shot-${System.currentTimeMillis()}.jpg"); shot = f.path; runCatching { camera.launch(Files.uriFor(ctx, f)) }.onFailure { toast.show("لا توجد كاميرا متاحة", "error") } }, Modifier.fillMaxWidth(), icon = "camera")
            Btn("اختيار من المعرض", { kind = k; pick = null; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), kind = BtnKind.Line, icon = "image")
            T("تُضغط الصورة وتُشفَّر على جهازك قبل رفعها.", size = F.f100, color = p.ink2)
        } } }
    view?.let { id -> val k = id.substringAfter(':'); var gone by remember(id) { mutableStateOf("") }; val bm by produceState<ImageBitmap?>(null, id) { value = withContext(Dispatchers.IO) { runCatching { app.cloud.fetchMedia(id) }.onFailure { gone = "الصورة لم تُنزَّل بعد؛ تظهر عند توفر الاتصال" }; app.cloud.media.bitmap(id)?.asImageBitmap() }; if (value == null && gone.isEmpty()) gone = "الصورة غير متوفرة" }
        Sheet(true, { view = null }, Media.SPEC[k]?.label ?: "مرفق") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp).clip(RoundedCornerShape(18.dp)).background(p.card2), Alignment.Center) {
                    if (bm != null) Image(bm!!, null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) else if (gone.isNotEmpty()) T(gone, Modifier.padding(20.dp), color = p.ink2) else Spinner(p.brandInk, 28.dp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("مشاركة", { scope.launch { val f = withContext(Dispatchers.IO) { app.cloud.media.read(id)?.let { b -> File(File(ctx.cacheDir, "out").apply { mkdirs() }, "${o.optString("code")}-$k.jpg").apply { writeBytes(b) } } }
                        if (f != null) Files.share(ctx, f, "image/jpeg") else toast.show("الصورة غير متاحة على الجهاز", "warn") } }, Modifier.weight(1f), kind = BtnKind.Line, icon = "share")
                    if (editable) Btn("استبدال", { view = null; pick = k }, Modifier.weight(1f), kind = BtnKind.Line, icon = "camera")
                    if (caps.can("orphans.delete")) SquareBtn("trash", { app.cloud.media.remove(id); view = null; toast.show("حُذف المرفق") }, "حذف")
                }
            } } }
}
