package org.ghiras.app

// كتلة الإعداد الوحيدة: جمعية أخرى = تعديل هذا الملف
object Config {
    const val NAME = "غراس الخير"
    // الموقع نفسه هو واجهة التطبيق؛ أي تحديث له يظهر هنا فوراً
    const val SITE = "https://dev-saged.github.io/ghiras-alkhair/"
    const val ORIGIN = "https://dev-saged.github.io"
    const val PROJECT = "ghiras-alkhair"
    const val API_KEY = "AIzaSyCmVmQHkelH4t6-STrbBr9CXOb14xuEg8c"
    val FCM_APP_ID: String = BuildConfig.FCM_APP_ID
    val FCM_SENDER_ID: String = BuildConfig.FCM_SENDER_ID
    // القفل بعد العودة من الخلفية
    const val MIN_WEBVIEW = 100; const val LOCK_GRACE_MS = 5 * 60_000L
    const val BG_LIGHT = 0xFFF4F9EE.toInt()
    const val BG_DARK = 0xFF07190F.toInt()
    const val PINE = 0xFF1F3A2C.toInt()
    const val LEAF = 0xFFA4D65E.toInt()
}
