package org.ghiras.app.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class CloudError(val code: String, val status: Int) : Exception(Msg.of(code))

object Msg {
    private val M = mapOf(
        "BAD_CREDENTIALS" to "اسم المستخدم أو كلمة المرور غير صحيحة", "LOCKED" to "أُوقفت المحاولات مؤقتاً؛ أعد المحاولة لاحقاً",
        "RATE" to "محاولات كثيرة؛ انتظر دقيقة", "ENDED" to "أُنهيت الجلسة من الإدارة", "EXPIRED" to "انتهت صلاحية الجلسة",
        "SUSPENDED" to "الحساب موقوف", "DELETED" to "الحساب محذوف", "FORBIDDEN" to "لا تملك صلاحية هذا الإجراء",
        "NETWORK" to "تعذّر الاتصال؛ تحقّق من الإنترنت", "TIMEOUT" to "انتهت مهلة الاتصال", "MISMATCH" to "بيانات هذا الحساب لا تطابق مفتاح الجمعية",
        "BAD_CODE" to "الرمز غير صحيح", "CODE_USED" to "استُخدم هذا الرمز من قبل", "CODE_EXPIRED" to "انتهت صلاحية الرمز؛ اطلب رمزاً جديداً", "CODE_BUSY" to "الرمز قيد الاستخدام على جهاز آخر؛ أعد المحاولة بعد قليل",
        "RESERVATION" to "انتهت مهلة الحجز؛ أدخل الرمز من جديد", "TOO_LARGE" to "الصور كبيرة جداً؛ جرّب صوراً أصغر", "BAD_PHOTO" to "إحدى الصور غير صالحة", "NOKEY" to "التسجيل غير مفعّل بعد؛ تواصل مع الجمعية", "ORG" to "التسجيل غير مفعّل لدى الجمعية بعد"
    )
    fun of(code: String) = M[code] ?: code
}

object Http {
    class Res(val status: Int, val body: ByteArray) { val text get() = String(body); fun json() = JSONObject(text.ifEmpty { "{}" }) }

    fun call(url: String, method: String = "POST", body: ByteArray? = null, type: String = "application/json", headers: Map<String, String> = emptyMap(), timeout: Int = 25000): Res {
        val c = try { URL(url).openConnection() as HttpURLConnection } catch (e: Exception) { throw CloudError("NETWORK", 0) }
        try {
            c.requestMethod = method; c.connectTimeout = timeout; c.readTimeout = timeout; c.useCaches = false
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", type); c.outputStream.use { it.write(body) } }
            val st = c.responseCode
            val b = (if (st < 400) c.inputStream else c.errorStream)?.use { it.readBytes() } ?: ByteArray(0)
            return Res(st, b)
        } catch (e: java.net.SocketTimeoutException) { throw CloudError("TIMEOUT", 0) } catch (e: java.io.IOException) { throw CloudError("NETWORK", 0) } finally { c.disconnect() }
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
