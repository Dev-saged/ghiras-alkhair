package org.ghiras.app

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

// وثيقة الموقع: الحية من الإنترنت، وإلا النسخة المدمجة؛ بنفس العنوان فيبقى التخزين وقاعدة البيانات واحداً
object Shell {
    fun isDocument(r: WebResourceRequest): Boolean {
        val u = r.url.toString().substringBefore('#').substringBefore('?')
        return r.method == "GET" && (u == Config.SITE || u == Config.SITE + "index.html")
    }
    // الحية تُقبل فقط إن كانت تعرف الجسر؛ وإلا (نسخة أقدم منشورة) تُفتح المدمجة فلا تضيع ميزات التطبيق
    fun usable(b: ByteArray?) = b != null && b.size > 10_000 && String(b, Charsets.UTF_8).contains("GhirasNative")
    fun document(ctx: Context): WebResourceResponse {
        val live = runCatching {
            val c = URL(Config.SITE + "index.html").openConnection() as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 12000; c.useCaches = false; c.setRequestProperty("Cache-Control", "no-cache")
            try { if (c.responseCode == 200) c.inputStream.use { it.readBytes() } else null } finally { c.disconnect() }
        }.getOrNull()?.takeIf(::usable)
        val body = live ?: ctx.assets.open("web/index.html").use { it.readBytes() }
        return WebResourceResponse("text/html", "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store", "X-Ghiras-Source" to if (live != null) "live" else "bundled"), ByteArrayInputStream(body))
    }
}
