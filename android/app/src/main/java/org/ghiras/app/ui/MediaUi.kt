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

fun decodeUri(ctx: android.content.Context, uri: android.net.Uri): Bitmap = if (Build.VERSION.SDK_INT >= 28)
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, _, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; d.setTargetSampleSize(1) }
else ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) } ?: error("تعذّرت قراءة الصورة")

// المرفقات: صورة شخصية ووثائق، تُضغط وتُشفّر على الجهاز ثم تُرفع
@Composable
fun MediaSection(app: AppState, caps: Caps, o: JSONObject, editable: Boolean = caps.can("orphans.write")) {
    val p = P; val ctx = LocalContext.current; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val sync by app.cloud.state.collectAsState()
    val oid = o.optString("id"); val have = remember(sync.rev, oid) { app.cloud.media.of(oid) }
    var kind by remember { mutableStateOf<String?>(null) }; var view by remember { mutableStateOf<String?>(null) }; var pick by remember { mutableStateOf<String?>(null) }
    fun ingest(bm: Bitmap?, k: String) { if (bm == null) return
        scope.launch {
            runCatching { withContext(Dispatchers.Default) { val (b, w, h) = Media.compress(bm, k); app.cloud.media.put(oid, k, b, w, h)
                if (k == "portrait") app.cloud.repo.save("orphans", mapOf("thumb" to Media.thumb(bm)), oid, reason = "صورة شخصية") } }
                .onSuccess { toast.show("حُفظ «${Media.SPEC.getValue(k).label}»"); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر حفظ الصورة", "error") }
        } }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> val k = kind; if (uri != null && k != null) ingest(runCatching { decodeUri(ctx, uri) }.getOrNull(), k) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bm -> kind?.let { ingest(bm, it) } }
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
            Btn("التقاط بالكاميرا", { kind = k; pick = null; camera.launch(null) }, Modifier.fillMaxWidth(), icon = "camera")
            Btn("اختيار من المعرض", { kind = k; pick = null; gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), kind = BtnKind.Line, icon = "image")
            T("تُضغط الصورة وتُشفَّر على جهازك قبل رفعها.", size = F.f100, color = p.ink2)
        } } }
    view?.let { id -> val k = id.substringAfter(':'); val bm by produceState<ImageBitmap?>(null, id) { value = withContext(Dispatchers.IO) { app.cloud.media.bitmap(id)?.asImageBitmap() } }
        Sheet(true, { view = null }, Media.SPEC[k]?.label ?: "مرفق") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 420.dp).clip(RoundedCornerShape(18.dp)).background(p.card2), Alignment.Center) {
                    if (bm != null) Image(bm!!, null, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) else T("جارٍ فك التشفير…", color = p.ink2) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("مشاركة", { scope.launch { val f = withContext(Dispatchers.IO) { app.cloud.media.read(id)?.let { b -> File(File(ctx.cacheDir, "out").apply { mkdirs() }, "${o.optString("code")}-$k.jpg").apply { writeBytes(b) } } }
                        if (f != null) Files.share(ctx, f, "image/jpeg") else toast.show("الصورة غير متاحة على الجهاز", "warn") } }, Modifier.weight(1f), kind = BtnKind.Line, icon = "share")
                    if (editable) Btn("استبدال", { view = null; pick = k }, Modifier.weight(1f), kind = BtnKind.Line, icon = "camera")
                    if (caps.can("orphans.delete")) SquareBtn("trash", { app.cloud.media.remove(id); view = null; toast.show("حُذف المرفق") }, "حذف")
                }
            } } }
}
