package org.ghiras.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.FragmentActivity
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.ServiceWorkerClientCompat
import androidx.webkit.ServiceWorkerControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.firebase.messaging.FirebaseMessaging
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

// صَدَفة أصلية تعرض الموقع نفسه وتضيف ما لا يستطيعه المتصفح: التنزيل والطباعة والمشاركة والصور والإشعارات والقفل
class MainActivity : FragmentActivity() {
    private val app get() = application as App
    lateinit var web: WebView; private set
    private lateinit var lockView: View
    private var loaded = false
    private var prompting = false
    private val io = Executors.newSingleThreadExecutor()
    private val incoming by lazy { Incoming(File(cacheDir, "in").apply { mkdirs() }) }
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var camFile: File? = null
    private var pushReply: ((JSONObject) -> Unit)? = null

    private val chooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cam = camFile?.takeIf { it.exists() && it.length() > 0 }?.let { Files.uriFor(this, it) }
        fileCb?.onReceiveValue(if (r.resultCode != RESULT_OK) null else WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data) ?: cam?.let { arrayOf(it) })
        fileCb = null
    }
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) fcmToken() else pushReply?.invoke(JSONObject().put("error", "لم يُسمح بالإشعارات من إعدادات الجهاز")).also { pushReply = null } }

    override fun onCreate(s: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(s)
        splash.setKeepOnScreenCondition { !loaded }
        window.decorView.postDelayed({ loaded = true }, 4000)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = FrameLayout(this).apply { setBackgroundColor(bg()) }
        web = WebView(this).also { setup(it) }
        lockView = buildLock()
        root.addView(web, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); root.addView(lockView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins -> val b = ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()); v.setPadding(b.left, b.top, b.right, b.bottom); WindowInsetsCompat.CONSUMED }
        setContentView(root); statusBars(isDark())
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else moveTaskToBack(true) }
        })
        if (webOutdated()) { root.addView(buildOutdated(), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); loaded = true; return }
        if (s != null) web.restoreState(s) else web.loadUrl(Config.SITE + hashOf(intent))
        render()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setup(w: WebView) {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; databaseEnabled = true
            allowFileAccess = false; allowContentAccess = false; setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; mediaPlaybackRequiresUserGesture = true
            userAgentString = "$userAgentString GhirasApp/${BuildConfig.VERSION_NAME}"
            textZoom = 100
        }
        w.setBackgroundColor(bg())
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = if (r.isForMainFrame && Shell.isDocument(r)) Shell.document(this@MainActivity) else null
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url; if (u.toString().startsWith(Config.SITE)) return false
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }; return true
            }
            override fun onPageFinished(v: WebView, url: String) { loaded = true }
        }
        runCatching { if (WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_BASIC_USAGE) && WebViewFeature.isFeatureSupported(WebViewFeature.SERVICE_WORKER_SHOULD_INTERCEPT_REQUEST))
            ServiceWorkerControllerCompat.getInstance().setServiceWorkerClient(object : ServiceWorkerClientCompat() {
                override fun shouldInterceptRequest(r: WebResourceRequest): WebResourceResponse? = if (r.isForMainFrame && Shell.isDocument(r)) Shell.document(this@MainActivity) else null
            }) }
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null); fileCb = cb
                val pick = p.createIntent().apply { if (p.mode == FileChooserParams.MODE_OPEN_MULTIPLE) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true) }
                val extra = mutableListOf<Intent>()
                if (p.acceptTypes.any { it.isBlank() || it.startsWith("image") }) runCatching {
                    camFile = File(cacheDir, "in").apply { mkdirs() }.let { File(it, "cam-${System.currentTimeMillis()}.jpg") }
                    extra += Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, Files.uriFor(this@MainActivity, camFile!!)).addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                }
                return runCatching { chooser.launch(Intent.createChooser(pick, "اختر صورة").putExtra(Intent.EXTRA_INITIAL_INTENTS, extra.toTypedArray())); true }.getOrElse { fileCb = null; false }
            }
        }
        runCatching { if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER))
            WebViewCompat.addWebMessageListener(w, "GhirasNative", setOf(Config.ORIGIN)) { _, msg, origin, main, reply -> if (main && origin.toString() == Config.ORIGIN) onBridge(msg.data ?: "", reply) } }
    }

    // ── الجسر: رسائل JSON من الموقع فقط (أصل محدد) ──
    private fun onBridge(raw: String, proxy: JavaScriptReplyProxy) {
        val m = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val id = m.optInt("id")
        val reply: (JSONObject) -> Unit = { o -> runOnUiThread { runCatching { proxy.postMessage(o.put("id", id).toString()) } } }
        val fail: (Throwable) -> Unit = { e -> reply(JSONObject().put("error", e.message ?: "تعذّر التنفيذ")) }
        when (m.optString("t")) {
            "hello" -> reply(JSONObject().put("v", BuildConfig.VERSION_NAME).put("push", app.pushReady).put("lock", canLock()).put("lockOn", app.lock.enabled))
            "chunk" -> io.execute { runCatching { incoming.chunk(m.getString("fid"), m.getInt("i"), m.getInt("of"), m.getString("b64")); reply(JSONObject().put("ok", true)) }.onFailure(fail) }
            "save", "share", "print" -> io.execute { runCatching {
                val f = incoming.take(m.getString("fid"), m.optString("name", "ملف")); val mime = m.optString("mime", "application/octet-stream")
                runOnUiThread { runCatching { when (m.optString("t")) { "save" -> Files.save(this, f, mime); "share" -> Files.share(this, f, mime); else -> Files.print(this, f) }; reply(JSONObject().put("ok", true)) }.onFailure(fail) }
            }.onFailure(fail) }
            "shareText" -> runCatching { Files.shareText(this, m.optString("text").take(4000), m.optString("title")); reply(JSONObject().put("ok", true)) }.onFailure(fail)
            "open" -> runCatching { val u = Uri.parse(m.getString("url")); require(u.scheme == "https"); startActivity(Intent(Intent.ACTION_VIEW, u)); reply(JSONObject().put("ok", true)) }.onFailure(fail)
            "theme" -> { statusBars(m.optBoolean("dark")); reply(JSONObject().put("ok", true)) }
            "lock" -> { val on = m.optBoolean("on"); if (on && !canLock()) fail(IllegalStateException("لا يوجد قفل أو بصمة على هذا الجهاز")) else { app.setLock(on); reply(JSONObject().put("ok", true).put("lockOn", on)) } }
            "push" -> { if (!app.pushReady) fail(IllegalStateException("الإشعارات غير مهيأة في هذه النسخة")) else { pushReply = reply
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else fcmToken() } }
            else -> fail(IllegalArgumentException("طلب غير معروف"))
        }
    }
    private fun fcmToken() { runCatching { FirebaseMessaging.getInstance().token.addOnSuccessListener { t -> pushReply?.invoke(JSONObject().put("token", t)); pushReply = null }.addOnFailureListener { e -> pushReply?.invoke(JSONObject().put("error", e.message ?: "تعذّر تفعيل الإشعارات")); pushReply = null } }
        .onFailure { pushReply?.invoke(JSONObject().put("error", it.message ?: "تعذّر تفعيل الإشعارات")); pushReply = null } }

    // ── القفل: حالته في التطبيق لا في الشاشة؛ الإلغاء يُبقي شاشة القفل ولا يُغلق التطبيق ──
    fun canLock() = runCatching { BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS }.getOrDefault(false)
    override fun onResume() { super.onResume(); render(); if (app.lock.locked && app.lock.enabled && canLock()) prompt() }
    private fun render() { val show = app.lock.locked && app.lock.enabled && canLock(); lockView.visibility = if (show) View.VISIBLE else View.GONE; if (!app.lock.enabled && app.lock.locked) app.lock.unlocked() }
    private fun prompt() {
        if (prompting) return; prompting = true
        runCatching {
            BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult) { prompting = false; app.lock.unlocked(); render() }
                override fun onAuthenticationError(code: Int, msg: CharSequence) { prompting = false }
            }).authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(Config.NAME).setSubtitle("افتح بالبصمة أو قفل الجهاز").setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build())
        }.onFailure { prompting = false }
    }
    private fun buildLock(): View {
        val font = runCatching { ResourcesCompat.getFont(this, R.font.readex_medium) }.getOrNull() ?: Typeface.DEFAULT
        val ink = if (isDark()) 0xFFF0F5EB.toInt() else 0xFF1C2B22.toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(bg()); isClickable = true; setPadding(64, 64, 64, 64); visibility = View.GONE
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_fg); setBackgroundResource(R.drawable.ic_launcher_bg); clipToOutline = true }, LinearLayout.LayoutParams(220, 220))
            addView(TextView(context).apply { text = Config.NAME; textSize = 24f; typeface = font; setTextColor(ink); gravity = Gravity.CENTER; setPadding(0, 40, 0, 8) })
            addView(TextView(context).apply { text = "البيانات محمية على هذا الجهاز"; textSize = 15f; typeface = font; setTextColor(ink and 0xB3FFFFFF.toInt()); gravity = Gravity.CENTER; setPadding(0, 0, 0, 48) })
            addView(Button(context).apply { text = "فتح"; textSize = 17f; typeface = font; setOnClickListener { prompt() } }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    // ── محرك العرض القديم: الموقع يحتاج WebView حديثاً؛ نوجّه المستخدم لتحديثه بدل صفحة بيضاء ──
    private fun webOutdated() = runCatching { (WebViewCompat.getCurrentWebViewPackage(this)?.versionName ?: "999").substringBefore('.').toInt() < Config.MIN_WEBVIEW }.getOrDefault(false)
    private fun buildOutdated(): View {
        val font = runCatching { ResourcesCompat.getFont(this, R.font.readex_medium) }.getOrNull() ?: Typeface.DEFAULT
        val ink = if (isDark()) 0xFFF0F5EB.toInt() else 0xFF1C2B22.toInt()
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(bg()); isClickable = true; setPadding(64, 64, 64, 64)
            addView(ImageView(context).apply { setImageResource(R.drawable.ic_launcher_fg); setBackgroundResource(R.drawable.ic_launcher_bg); clipToOutline = true }, LinearLayout.LayoutParams(220, 220))
            addView(TextView(context).apply { text = "يلزم تحديث محرك العرض"; textSize = 22f; typeface = font; setTextColor(ink); gravity = Gravity.CENTER; setPadding(0, 40, 0, 12) })
            addView(TextView(context).apply { text = "حدّث «Android System WebView» من متجر Play ثم افتح التطبيق من جديد"; textSize = 15f; typeface = font; setTextColor(ink and 0xB3FFFFFF.toInt()); gravity = Gravity.CENTER; setPadding(0, 0, 0, 48) })
            addView(Button(context).apply { text = "تحديث الآن"; textSize = 17f; typeface = font; setOnClickListener {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.webview"))) }.onFailure { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.google.android.webview"))) } }
            } }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    // ── الشكل والتنقل ──
    private fun isDark() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private fun bg() = if (isDark()) Config.BG_DARK else Config.BG_LIGHT
    private fun statusBars(dark: Boolean) { WindowCompat.getInsetsController(window, window.decorView).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }; window.decorView.setBackgroundColor(if (dark) Config.BG_DARK else Config.BG_LIGHT); (web.parent as? View)?.setBackgroundColor(if (dark) Config.BG_DARK else Config.BG_LIGHT) }
    private fun hashOf(i: Intent?) = i?.getStringExtra("url")?.takeIf { Regex("^#/[\\w/:.-]{0,80}$").matches(it) } ?: ""
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); val h = hashOf(i); if (h.isNotEmpty()) web.evaluateJavascript("location.hash=${JSONObject.quote(h)}", null) }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); web.saveState(o) }
    override fun onDestroy() { io.shutdown(); super.onDestroy() }
}
