package org.ghiras.app.data

import org.ghiras.app.BuildConfig
import org.ghiras.app.Config
import org.ghiras.app.core.Text
import org.json.JSONObject

// version.json المشترك: حقل android للتطبيق الأصلي
object Updates {
    fun check(): Pair<String, String>? = runCatching {
        val j = JSONObject(Http.call(Config.UPDATE_URL, "GET", timeout = 10000).text)
        val a = j.optJSONObject("android") ?: return null
        val v = a.optString("version"); if (Text.verCmp(v, BuildConfig.VERSION_NAME) > 0) v to a.optString("url", j.optString("url")) else null
    }.getOrNull()
}
