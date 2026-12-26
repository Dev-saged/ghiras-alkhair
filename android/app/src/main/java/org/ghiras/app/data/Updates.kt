package org.ghiras.app.data

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.IntentCompat
import androidx.work.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.ghiras.app.App
import org.ghiras.app.BuildConfig
import org.ghiras.app.Config
import org.ghiras.app.R
import org.ghiras.app.core.Crypto
import org.ghiras.app.core.Text
import org.ghiras.app.push.Messaging
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class Release(val version: String, val url: String, val sha256: String, val size: Long, val notes: List<String>, val date: String)
enum class UpPhase { None, Found, Waiting, Loading, Paused, Failed, Ready, Installing }
data class UpState(val phase: UpPhase = UpPhase.None, val rel: Release? = null, val got: Long = 0, val total: Long = 0, val msg: String = "", val checking: Boolean = false, val checkedAt: Long = 0) {
    val pct get() = if (total > 0) (got * 100 / total).toInt().coerceIn(0, 100) else 0
}

// التحديث الذاتي: فحص ← تنزيل قابل للإيقاف والاستئناف ← مطابقة البصمة والتوقيع ← تثبيت من داخل التطبيق ← حذف الملف
class Updater(private val ctx: Context) {
    val state = MutableStateFlow(UpState())
    private val prefs = ctx.getSharedPreferences("ghiras.update", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // always: أي شبكة · wifi: واي فاي فقط · manual: يدوي
    var mode: String get() = prefs.getString("mode", "always")!!; set(v) { prefs.edit().putString("mode", v).apply() }
    var paused: Boolean get() = prefs.getBoolean("paused", false); private set(v) { prefs.edit().putBoolean("paused", v).apply() }
    private val dir get() = Folder.dir(ctx, Folder.Kind.Updates)
    private fun apk(v: String) = File(dir, "ghiras-alkhair-$v.apk")
    private fun part(v: String) = File(dir, "ghiras-alkhair-$v.apk.part")

    private val boot by lazy { load() }
    fun init() { boot }
    private fun load() {
        cleanup(); state.value = state.value.copy(checkedAt = prefs.getLong("at", 0))
        prefs.getString("rel", null)?.let { runCatching { parse(JSONObject(it)) }.getOrNull() }?.takeIf { newer(it.version) }?.let { r ->
            val f = apk(r.version); val p = part(r.version)
            state.value = state.value.copy(rel = r, total = r.size, got = if (f.exists()) f.length() else p.length(), phase = when { f.exists() -> UpPhase.Ready; paused && p.exists() -> UpPhase.Paused; else -> UpPhase.Found })
        }
    }
    private fun newer(v: String) = Text.verCmp(v, BuildConfig.VERSION_NAME.substringBefore('-')) > 0
    private fun parse(j: JSONObject) = Release(j.getString("version"), j.getString("url"), j.optString("sha256"), j.optLong("size"), j.optJSONArray("notes")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(), j.optString("date"))

    // بعد التثبيت: يُحذف كل ملف تحديث لا يفوق الإصدار الحالي
    fun cleanup(): Int = runCatching { dir.listFiles()?.count { f -> val v = Regex("(\\d+\\.\\d+\\.\\d+)").find(f.name)?.value; (v == null || !newer(v)) && f.delete() } ?: 0 }.getOrDefault(0)

    suspend fun check(manual: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        boot; if (state.value.phase == UpPhase.Installing && System.currentTimeMillis() - installAt > 90_000) state.value = state.value.copy(phase = UpPhase.Ready)
        if (!manual && System.currentTimeMillis() - prefs.getLong("at", 0) < 3 * 3600_000L && state.value.rel == null) return@withContext false
        state.value = state.value.copy(checking = true, msg = "")
        try {
            val r = Http.call(Config.UPDATE_FEED, "GET", timeout = 20000); if (r.status !in 200..299) throw CloudError("HTTP_${r.status}", r.status)
            val j = r.json(); val rel = parse(j); val now = System.currentTimeMillis(); prefs.edit().putLong("at", now).apply()
            if (!newer(rel.version)) { state.value = UpState(checkedAt = now); prefs.edit().remove("rel").apply(); cleanup(); return@withContext false }
            require(rel.url.startsWith("https://")) { "رابط غير آمن" }
            val fresh = state.value.rel?.version != rel.version
            prefs.edit().putString("rel", j.toString()).apply()
            if (fresh) { paused = false; dir.listFiles()?.forEach { if (rel.version !in it.name) it.delete() }
                state.value = UpState(UpPhase.Found, rel, 0, rel.size, checkedAt = now) } else state.value = state.value.copy(checkedAt = now, rel = rel)
            if (state.value.phase in setOf(UpPhase.Found, UpPhase.Failed) && !paused) {
                if (mode != "manual") download() else if (fresh || prefs.getString("told", "") != rel.version) notifyFound(rel, false)
            }
            true
        } catch (e: Exception) { state.value = state.value.copy(msg = if (manual) (e as? CloudError)?.takeIf { it.status == 0 }?.message ?: "تعذّر فحص التحديثات الآن" else ""); false } finally { state.value = state.value.copy(checking = false) }
    }

    fun download(byUser: Boolean = false) {
        val r = state.value.rel ?: return; paused = false; val wifi = mode == "wifi" && !byUser
        state.value = state.value.copy(phase = UpPhase.Waiting, msg = if (wifi) "يبدأ التنزيل عند الاتصال بالواي فاي" else "", got = part(r.version).length())
        WorkManager.getInstance(ctx).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<UpdateWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(if (wifi) NetworkType.UNMETERED else NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build())
        if (prefs.getString("told", "") != r.version) notifyFound(r, true)
    }
    fun pause() { paused = true; WorkManager.getInstance(ctx).cancelUniqueWork(WORK); state.value = state.value.copy(phase = UpPhase.Paused, msg = ""); nm().cancel(NOTE) }

    // ينزّل من حيث توقف (Range). يرمي IOException عند انقطاع الشبكة ليُعاد تلقائياً
    internal fun fetch(stop: () -> Boolean, tick: (Long, Long) -> Unit) {
        boot; val r = state.value.rel ?: return; val p = part(r.version); val f = apk(r.version); if (f.exists() && matches(f, r)) { ready(); return }
        var got = p.length(); if (r.size in 1 until got) { p.delete(); got = 0 }
        if (r.size <= 0 || got < r.size) {
            if (dir.usableSpace in 1 until (r.size - got) * 2 + 20_000_000) throw IllegalStateException("المساحة على الهاتف لا تكفي؛ أفرغ بعضها ثم أعد المحاولة")
            val rq = Request.Builder().url(r.url).apply { if (got > 0) header("Range", "bytes=$got-") }.build()
            Http.client.newCall(rq).execute().use { res ->
                if (res.code == 416) { p.delete(); throw IOException("range") }
                if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
                val resume = res.code == 206; if (!resume) got = 0
                val total = r.size.takeIf { it > 0 } ?: (got + (res.body?.contentLength() ?: 0)); var last = 0L
                FileOutputStream(p, resume).use { o -> res.body!!.byteStream().use { i -> val buf = ByteArray(64 * 1024)
                    while (true) { if (stop()) return; val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); got += n
                        val now = System.currentTimeMillis(); if (now - last > 250) { last = now; state.value = state.value.copy(phase = UpPhase.Loading, got = got, total = total, msg = ""); tick(got, total) } } } }
                if (total > 0 && got < total) throw IOException("short")
            }
        }
        if (!matches(p, r)) { p.delete(); throw IllegalStateException("وصل الملف تالفاً فحُذف؛ أعد التنزيل") }
        f.delete(); check(p.renameTo(f)) { "تعذّر حفظ ملف التحديث" }
        verify(f); ready()
    }
    private fun ready() { val r = state.value.rel ?: return; state.value = state.value.copy(phase = UpPhase.Ready, got = r.size, total = r.size, msg = ""); notifyReady(r) }
    internal fun failed(m: String) { state.value = state.value.copy(phase = UpPhase.Failed, msg = m) }
    private fun matches(f: File, r: Release): Boolean { if (r.size > 0 && f.length() != r.size) return false; if (r.sha256.isEmpty()) return true
        val md = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(65536); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }; return Crypto.hex(md.digest()).equals(r.sha256, true) }

    // الملف يجب أن يكون التطبيق نفسه، بإصدار أعلى، وبمفتاح التوقيع نفسه
    @Suppress("DEPRECATION") private fun verify(f: File) {
        val pm = ctx.packageManager; val fl = PackageManager.GET_SIGNATURES or if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val a = pm.getPackageArchiveInfo(f.path, fl); val me = pm.getPackageInfo(ctx.packageName, fl)
        // أندرويد 9 و10 يُرجعان signingInfo فارغاً لملف APK؛ فيُقرأ التوقيع من signatures
        fun certs(x: android.content.pm.PackageInfo) = ((if (Build.VERSION.SDK_INT >= 28) x.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory } else null) ?: x.signatures)?.map { it.toCharsString() }?.toSet().orEmpty()
        val bad = a == null || a.packageName != ctx.packageName || certs(a).intersect(certs(me)).isEmpty()
        if (bad) { f.delete(); throw SecurityException("ملف التحديث غير موقّع من الجمعية؛ حُذف") }
    }

    fun canInstall() = ctx.packageManager.canRequestPackageInstalls()
    private var installAt = 0L
    fun install() { boot; val r = state.value.rel ?: return; val f = apk(r.version); if (state.value.phase == UpPhase.Installing) return
        installAt = System.currentTimeMillis(); state.value = state.value.copy(phase = UpPhase.Installing, msg = "")
        scope.launch { runCatching {
            if (!f.exists() || !matches(f, r)) { f.delete(); state.value = state.value.copy(phase = UpPhase.Found); download(true); return@launch }
            verify(f); val pi = ctx.packageManager.packageInstaller
            pi.mySessions.forEach { s -> runCatching { pi.abandonSession(s.sessionId) } }
            val sp = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply { setAppPackageName(ctx.packageName); setSize(f.length()); setInstallReason(PackageManager.INSTALL_REASON_USER)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED) }
            val id = pi.createSession(sp)
            pi.openSession(id).use { s -> s.openWrite("app", 0, f.length()).use { o -> f.inputStream().use { it.copyTo(o, 65536) }; s.fsync(o) }
                val back = PendingIntent.getBroadcast(ctx, id, Intent(ctx, UpdateReceiver::class.java).setAction(UpdateReceiver.STATUS), PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                s.commit(back.intentSender) }
        }.onFailure { state.value = state.value.copy(phase = if (f.exists()) UpPhase.Ready else UpPhase.Failed, msg = it.message ?: "تعذّر التثبيت") } }
    }
    internal fun installResult(code: Int, raw: String) {
        val m = when (code) { PackageInstaller.STATUS_FAILURE_ABORTED -> "أُلغي التثبيت؛ الملف محفوظ ويمكنك التثبيت متى شئت"; PackageInstaller.STATUS_FAILURE_STORAGE -> "المساحة لا تكفي للتثبيت"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "منع الهاتف التثبيت؛ اسمح به من الإعدادات"; PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "الملف لا يوافق النسخة المثبّتة"; else -> "تعذّر التثبيت${if (raw.isEmpty()) "" else " ($raw)"}" }
        state.value = state.value.copy(phase = UpPhase.Ready, msg = m)
    }

    // «ما الجديد» مرة واحدة بعد التحديث
    fun justUpdated(): List<String>? { val v = BuildConfig.VERSION_NAME; val old = prefs.getString("ran", null); if (old == v) return null; prefs.edit().putString("ran", v).apply()
        return if (old == null) null else runCatching { JSONObject(prefs.getString("news", "{}")!!).takeIf { it.optString("version") == v }?.let(::parse)?.notes }.getOrNull() ?: emptyList() }
    internal fun installed() { prefs.getString("rel", null)?.let { prefs.edit().putString("news", it).remove("rel").putBoolean("paused", false).apply() }; val n = cleanup(); nm().cancel(NOTE)
        post(NotificationCompat.Builder(ctx, Messaging.CHANNEL).setContentTitle("تم التحديث إلى ${BuildConfig.VERSION_NAME}").setContentText(if (n > 0) "حُذف ملف التثبيت من الهاتف. اضغط لفتح التطبيق." else "اضغط لفتح التطبيق.").setContentIntent(SyncWorker.open(ctx)).setAutoCancel(true)) }

    // ── الإشعارات ──
    private fun nm() = ctx.getSystemService(NotificationManager::class.java)
    private fun post(b: NotificationCompat.Builder) { runCatching { nm().notify(NOTE, b.setSmallIcon(R.drawable.ic_stat).setColor(0xFF206C24.toInt()).build()) } }
    private fun notifyFound(r: Release, loading: Boolean) { prefs.edit().putString("told", r.version).apply()
        post(NotificationCompat.Builder(ctx, Messaging.UPDATES).setContentTitle("يتوفر تحديث ${r.version}").setContentText(if (loading) "يُنزَّل في الخلفية، ونخبرك حين يجهز." else "اضغط لتنزيله من داخل التطبيق.").setContentIntent(SyncWorker.open(ctx, "update")).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH)) }
    private fun notifyReady(r: Release) = post(NotificationCompat.Builder(ctx, Messaging.UPDATES).setContentTitle("التحديث ${r.version} جاهز").setContentText("نُزّل كاملاً. اضغط لتثبيته.").setContentIntent(SyncWorker.open(ctx, "update")).setAutoCancel(true).setPriority(NotificationCompat.PRIORITY_HIGH))
    internal fun progress(got: Long, total: Long) = NotificationCompat.Builder(ctx, Messaging.QUIET).setSmallIcon(R.drawable.ic_stat).setColor(0xFF206C24.toInt()).setContentTitle("تنزيل التحديث ${state.value.rel?.version ?: ""}")
        .setContentText("${Folder.size(got)} من ${Folder.size(total)}").setProgress(100, if (total > 0) (got * 100 / total).toInt() else 0, total <= 0).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(SyncWorker.open(ctx, "update"))
        .addAction(0, "إيقاف مؤقت", PendingIntent.getBroadcast(ctx, 7, Intent(ctx, UpdateReceiver::class.java).setAction(UpdateReceiver.PAUSE), PendingIntent.FLAG_IMMUTABLE)).build()
    companion object { const val NOTE = 42; const val LOAD_NOTE = 43; const val WORK = "app-update" }
}

class UpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    private val up get() = (applicationContext as App).updater
    override suspend fun getForegroundInfo() = SyncWorker.foreground(Updater.LOAD_NOTE, up.progress(up.state.value.got, up.state.value.total))
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching { setForeground(getForegroundInfo()) }
        val nm = applicationContext.getSystemService(NotificationManager::class.java); var last = 0L
        try { up.fetch({ isStopped }) { g, t -> val now = System.currentTimeMillis(); if (now - last > 900) { last = now; runCatching { nm.notify(Updater.LOAD_NOTE, up.progress(g, t)) } } }; Result.success() }
        catch (e: IOException) { if (isStopped) Result.success() else if (runAttemptCount < 20) { up.state.value = up.state.value.copy(phase = UpPhase.Waiting, msg = "انقطع الاتصال؛ يُستكمل من حيث توقف"); Result.retry() } else { up.failed("تعذّر إكمال التنزيل؛ أعد المحاولة"); Result.failure() } }
        catch (e: Exception) { up.failed(e.message ?: "تعذّر التنزيل"); Result.failure() }
        finally { nm.cancel(Updater.LOAD_NOTE) }
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val up = (ctx.applicationContext as App).updater
        when (i.action) {
            PAUSE -> up.pause()
            Intent.ACTION_MY_PACKAGE_REPLACED -> up.installed()
            STATUS -> when (val c = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_INTENT, Intent::class.java)?.let { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
                PackageInstaller.STATUS_SUCCESS -> up.cleanup()
                else -> up.installResult(c, i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty().take(80))
            }
        }
    }
    companion object { const val STATUS = "org.ghiras.app.INSTALL_STATUS"; const val PAUSE = "org.ghiras.app.UPDATE_PAUSE" }
}
