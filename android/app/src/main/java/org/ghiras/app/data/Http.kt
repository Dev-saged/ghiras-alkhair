package org.ghiras.app.data

import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class CloudError(val code: String, val status: Int) : Exception(Msg.of(code))

object Msg {
    private val M = mapOf(
        "BAD_CREDENTIALS" to "اسم المستخدم أو كلمة المرور غير صحيحة", "LOCKED" to "أُوقفت المحاولات مؤقتاً؛ أعد المحاولة لاحقاً",
        "RATE" to "محاولات كثيرة؛ انتظر دقيقة", "ENDED" to "أُنهيت الجلسة من الإدارة", "EXPIRED" to "انتهت صلاحية الجلسة",
        "SUSPENDED" to "الحساب موقوف", "DELETED" to "الحساب محذوف", "FORBIDDEN" to "لا تملك صلاحية هذا الإجراء",
        "NETWORK" to "تعذّر الاتصال؛ تحقّق من الإنترنت", "TIMEOUT" to "انتهت مهلة الاتصال", "MISMATCH" to "بيانات هذا الحساب لا تطابق مفتاح الجمعية",
        "BAD_CODE" to "الرمز غير صحيح", "CODE_USED" to "استُخدم هذا الرمز من قبل", "CODE_EXPIRED" to "انتهت صلاحية الرمز؛ اطلب رمزاً جديداً", "CODE_BUSY" to "الرمز قيد الاستخدام على جهاز آخر؛ أعد المحاولة بعد قليل",
        "RESERVATION" to "انتهت مهلة الحجز؛ أدخل الرمز من جديد", "TOO_LARGE" to "الصور كبيرة جداً؛ جرّب صوراً أصغر", "BAD_PHOTO" to "إحدى الصور غير صالحة", "UNAVAILABLE" to "الخادم مشغول؛ نعيد المحاولة تلقائياً", "RESOURCE_EXHAUSTED" to "تجاوزت الجمعية حصة اليوم من الخادم؛ تُستأنف المزامنة تلقائياً", "PERMISSION_DENIED" to "صلاحية حسابك لا تسمح بحفظ هذا السجل", "INVALID_ARGUMENT" to "السجل غير مقبول لدى الخادم", "NO_SESSION" to "انتهت صلاحية الجلسة",
        "NOKEY" to "التسجيل غير مفعّل بعد؛ تواصل مع الجمعية", "ORG" to "التسجيل غير مفعّل لدى الجمعية بعد"
    )
    fun of(code: String) = M[code] ?: code
}

object Http {
    class Res(val status: Int, val body: ByteArray) { val text get() = String(body); fun json() = JSONObject(text.ifEmpty { "{}" }) }

    // عميل واحد لكل التطبيق: اتصالات مشتركة وHTTP/2، وإعادة المحاولة عند انقطاع الاتصال قبل وصول الطلب
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).writeTimeout(60, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES)).retryOnConnectionFailure(true).build()
    }
    private val slow: OkHttpClient by lazy { client.newBuilder().readTimeout(90, TimeUnit.SECONDS).writeTimeout(90, TimeUnit.SECONDS).build() }

    fun call(url: String, method: String = "POST", body: ByteArray? = null, type: String = "application/json", headers: Map<String, String> = emptyMap(), timeout: Int = 30000): Res {
        val rq = try { Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }
            .method(method, if (method == "GET") null else (body ?: ByteArray(0)).toRequestBody(type.toMediaType())).build() } catch (e: IllegalArgumentException) { throw CloudError("NETWORK", 0) }
        try { (if (timeout > 30000) slow else client).newCall(rq).execute().use { return Res(it.code, it.body?.bytes() ?: ByteArray(0)) } }
        catch (e: java.io.InterruptedIOException) { throw CloudError("TIMEOUT", 0) } catch (e: java.io.IOException) { throw CloudError("NETWORK", 0) }
    }

    // نداء JSON يرمي CloudError برمز الخطأ القادم من الخادم
    fun json(url: String, payload: JSONObject?, bearer: String? = null, method: String = "POST"): JSONObject {
        val r = call(url, method, payload?.toString()?.toByteArray(), headers = bearer?.let { mapOf("Authorization" to "Bearer $it") } ?: emptyMap())
        if (r.status !in 200..299) {
            val e = runCatching { r.json().opt("error") }.getOrNull()
            val code = when (e) { is String -> e; is JSONObject -> e.optString("status").ifEmpty { e.optString("message") }; else -> "HTTP_${r.status}" }
            throw CloudError(code, r.status)
        }
        return r.json()
    }

    fun form(m: Map<String, String>) = m.entries.joinToString("&") { "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}" }.toByteArray()
}
