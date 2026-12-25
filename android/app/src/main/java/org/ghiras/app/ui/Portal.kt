package org.ghiras.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.ghiras.app.data.Finance
import org.ghiras.app.data.OrphanSchema
import org.ghiras.app.data.Portal
import org.ghiras.app.data.User

// بوابة اليتيم/الوصي: ملفي · كفالتي · مساعداتي، كما في portalView بالويب 2.2
@Composable
fun OrphanPortal(app: AppState, u: User, caps: Caps) {
    val p = P; val sync by app.cloud.state.collectAsState(); val pt = app.cloud.portal
    val o = remember(sync.rev) { pt.me() }
    if (o == null) { Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) { EmptyCard("orphans", "لم يُربط حسابك بملف بعد", "تواصل مع الجمعية لربط حسابك بملف اليتيم، ثم اسحب للمزامنة.") }; return }
    val oid = o.optString("id"); val ed = Portal.editable(o)
    val sp = remember(sync.rev) { pt.sponsorMonths(oid) }; val aid = remember(sync.rev) { pt.aid(oid) }; val miss = remember(sync.rev) { pt.missing(o) }
    var tab by remember { mutableStateOf(if (ed) "me" else "sp") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column(Modifier.fillMaxWidth().rise(0).webSurface(webShape(28.dp, 8.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PortraitRing(o, 84.dp); T(o.optString("nameAr"), size = F.f500, weight = FontWeight.SemiBold); T("${OrphanSchema.ageLabel(OrphanSchema.age(o.optString("dob")))} · OR${o.optString("code")}", size = F.f200, color = p.ink2)
            Chip(if (ed) "ملفك مفتوح للتعديل" else "ملفك مقفل · للتعديل أرسل طلباً", tone = if (ed) Tone.Ok else Tone.Neutral, minH = 28.dp)
        }
        Tabs(listOf("me" to "ملفي" + if (miss.isNotEmpty()) " · ${nf(miss.size)}" else "", "sp" to "كفالتي ${nf(sp.size)}", "aid" to "مساعداتي ${nf(aid.size)}"), tab, { tab = it })
        when (tab) {
            "me" -> MePane(app, caps, o, ed, miss)
            "sp" -> if (sp.isEmpty()) EmptyCard("sponsor", "لا كفالات مسجّلة بعد", "يظهر هنا كل شهر استُلمت فيه كفالتك.")
                else ListBox { sp.forEachIndexed { i, s -> val k = Finance.status(s.optString("status"))
                    RowItem(monthName(s.optString("month")), if (k == "received") "check" else "history", listOf(s.optString("receivedDate"), methodLabel(s.optString("method"))).filter { it.isNotEmpty() }.joinToString(" · "), divider = i > 0,
                        trailing = { Column(horizontalAlignment = Alignment.End) { T(money(s.optDouble("amount"), s.optString("currency")), weight = FontWeight.SemiBold, num = true); Chip(spLabel(k), minH = 22.dp) } }) } }
            else -> if (aid.isEmpty()) EmptyCard("aid", "لا مساعدات بعد", "تظهر هنا المساعدات العينية التي استلمتها.")
                else ListBox { aid.forEachIndexed { i, a -> RowItem(a.optString("typeName").ifEmpty { "مساعدة" }, "aid", a.optString("date"), divider = i > 0, trailing = { a.optDouble("qty").takeIf { !it.isNaN() }?.let { T("${plain(it)} ${a.optString("unit")}".trim(), weight = FontWeight.Medium, num = true) } }) } }
        }
    }
}

@Composable
private fun MePane(app: AppState, caps: Caps, o: org.json.JSONObject, ed: Boolean, miss: List<String>) {
    val p = P; val toast = LocalToast.current; val scope = rememberCoroutineScope(); val pt = app.cloud.portal; val oid = o.optString("id")
    val labels = remember { OrphanSchema.FIELDS.associate { it.k to it.l } + mapOf("guardianNid" to "رقم هوية الوصي", "accountNumber" to "رقم الحساب", "provider" to "الجهة", "holderName" to "اسم صاحب الحساب", "story" to "نبذة عن المعاناة", "needs" to "الاحتياجات") }
    val v = remember(o.optString("_hlc")) { mutableStateMapOf<String, String>().apply { Portal.SELF_FIELDS.filter { it != "whatsappSame" }.forEach { put(it, o.optString(it)) } } }
    val sec = remember(o.optString("_hlc")) { mutableStateMapOf<String, String>() }
    val groups = listOf("بيانات الطفل" to listOf("nameAr", "nameEn", "nid", "dob", "gender"), "الشهيد والفقد" to listOf("martyrName", "martyrDate", "lossType", "motherName", "motherNid"),
        "الوصي والتواصل" to listOf("guardianName", "guardianNameEn", "guardianRelation", "guardianNid", "contactPhone", "whatsapp"), "حساب الاستلام" to listOf("walletType", "accountNumber", "holderName"),
        "السكن" to listOf("region", "city", "residence", "housing", "birthPlace"), "قصتك" to listOf("story", "needs"))
    var open by remember { mutableStateOf(groups.firstOrNull { (_, fs) -> fs.any { it in miss } }?.first ?: groups[0].first) }; var busy by remember { mutableStateOf(false) }; var req by remember { mutableStateOf(false) }
    if (ed && miss.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.warn.copy(.1f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Ic("alert", 18.dp, p.warn); T("ينقص ملفك ${nf(miss.size)} ${if (miss.size in 3..10) "حقول" else "حقلاً"}؛ أكملها في المجموعات المعلّمة ثم اضغط «حفظ».", Modifier.weight(1f), size = F.f200, color = p.ink) }
    groups.forEach { (title, fs) -> val n = fs.count { it in miss }; val isOpen = open == title
        Column(Modifier.fillMaxWidth().webSurface(webShape(22.dp, 6.dp))) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).pressable({ open = if (isOpen) "" else title }).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                T(title, Modifier.weight(1f), weight = FontWeight.SemiBold); Chip(if (n > 0) "ناقص $n" else "مكتمل", tone = if (n > 0) Tone.Warn else Tone.Ok, minH = 24.dp) }
            if (isOpen) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fs.forEach { f -> val l = labels[f] ?: f
                    when { f in Portal.SELF_SECRET -> Field(l + if (f in miss) " *" else "", sec[f] ?: "", { sec[f] = it.take(40) }, ltr = true, keyboard = if (f == "accountNumber") KeyboardType.Text else KeyboardType.Number).also { if (!ed) Unit }
                        f == "region" -> SelectField(l, v[f].orEmpty(), OrphanSchema.REGIONS.map { it to it }) { if (ed) v[f] = it }
                        f in OrphanSchema.OPTS -> SelectField(l, v[f].orEmpty(), OrphanSchema.OPTS.getValue(f)) { if (ed) v[f] = it }
                        else -> Field(l + if (f in miss) " *" else "", v[f].orEmpty(), { if (ed) v[f] = it.take(if (f in setOf("story", "needs")) 2000 else 120) }, ltr = f in setOf("nameEn", "guardianNameEn", "contactPhone", "whatsapp", "dob", "martyrDate"), keyboard = if (f in setOf("contactPhone", "whatsapp")) KeyboardType.Phone else KeyboardType.Text) } }
                if (fs.any { it in Portal.SELF_SECRET }) T("الأرقام السرية لا تُعرض بعد حفظها؛ اكتبها فقط لتغييرها.", size = F.f100, color = p.ink3)
            }
        } }
    if (ed) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Btn("حفظ", { busy = true; scope.launch { runCatching { withContext(Dispatchers.IO) { pt.selfSave(v.toMap(), sec.toMap(), false) } }.onSuccess { toast.show("حُفظت بياناتك وتصل للجمعية"); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر الحفظ", "error") }; busy = false } }, Modifier.weight(1f), icon = "check", busy = busy)
        if (miss.isEmpty()) Btn("تأكيد نهائي", { scope.launch { runCatching { withContext(Dispatchers.IO) { pt.selfSave(v.toMap(), sec.toMap(), true) } }.onSuccess { toast.show("أُرسل ملفك للجمعية وقُفل"); launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر الإرسال", "error") } } }, Modifier.weight(1f), kind = BtnKind.Line, icon = "lock")
    }
    MediaSection(app, caps, o, editable = ed)
    val rs = remember(o.optString("_hlc"), app.cloud.state.collectAsState().value.rev) { pt.myRequests(oid) }
    SecCardO("doc", "طلباتي", nf(rs.size), "طلب جديد" to { req = true }) {
        if (rs.isEmpty()) T("اطلب فتح ملفك للتعديل أو تحديث بيان، وتردّ عليك الجمعية هنا.", size = F.f200, color = p.ink2)
        rs.forEach { r -> val s = r.optString("status", "pending")
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) { T(Portal.CR_FIELDS.firstOrNull { it.first == r.optString("field") }?.second ?: "طلب", weight = FontWeight.Medium); T(listOf(r.optString("value"), r.optString("reviewNote")).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { relTime(r.optLong("_at")) }, size = F.f100, color = p.ink2, maxLines = 2) }
                Chip(org.ghiras.app.data.Admin.CR_ST[s] ?: s, tone = when (s) { "applied" -> Tone.Ok; "rejected" -> Tone.Bad; else -> Tone.Warn }, minH = 24.dp) } }
    }
    if (req) { var f by remember { mutableStateOf(if (ed) "contactPhone" else "unlock") }; var value by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }
        Sheet(true, { req = false }, "طلب جديد") { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SelectField("نوع الطلب", f, Portal.CR_FIELDS) { f = it }
            if (f !in setOf("unlock", "other")) Field("القيمة الجديدة", value, { value = it.take(120) }, ltr = f in setOf("contactPhone", "whatsapp", "accountNumber"))
            Field(if (f == "other") "اكتب طلبك" else "ملاحظة (اختياري)", note, { note = it.take(300) })
            Btn("إرسال", { scope.launch { runCatching { withContext(Dispatchers.IO) { pt.request(f, value, note) } }.onSuccess { toast.show("أُرسل الطلب"); req = false; launch(Dispatchers.IO) { runCatching { app.cloud.sync() } } }.onFailure { toast.show(it.message ?: "تعذّر الإرسال", "error") } } }, Modifier.fillMaxWidth(), icon = "check")
        } } }
}
