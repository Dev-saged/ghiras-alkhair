package org.ghiras.app

// كتلة الإعداد الوحيدة: بيع التطبيق لجمعية أخرى = تعديل هذا الملف فقط
object Config {
    const val NAME = "غراس الخير"
    const val NAME_EN = "Ghiras Alkhair"
    const val PROMISE = "نزرع الخير في كل مكان"

    // السحابة: نفس قيم CLOUD_PRESET في الويب
    const val PROJECT = "ghiras-alkhair"
    const val API_KEY = "AIzaSyCmVmQHkelH4t6-STrbBr9CXOb14xuEg8c"
    const val WORKER = "https://ghiras-worker.dev-mr07.workers.dev"
    const val ORG = "ghras"
    const val FS_BASE = "https://firestore.googleapis.com/v1"
    const val ID_BASE = "https://identitytoolkit.googleapis.com"
    const val ST_BASE = "https://securetoken.googleapis.com"

    // الإشعارات (FCM): تُحقن وقت البناء من Firebase تلقائياً في CI؛ فارغ = الإشعارات معطّلة
    val FCM_APP_ID: String = BuildConfig.FCM_APP_ID
    val FCM_SENDER_ID: String = BuildConfig.FCM_SENDER_ID

    // التحديثات: version.json في المستودع
    const val UPDATE_URL = "https://raw.githubusercontent.com/Dev-saged/ghiras-alkhair/main/version.json"

    // الألوان (sRGB محوّلة من رموز OKLCH في الويب): [فاتح، داكن]
    val PRIMARY = longArrayOf(0xFF1F3A2CL, 0xFFA4D65EL)
    val ON_PRIMARY = longArrayOf(0xFFF2F7E9L, 0xFF0B1A12L)
    val BRAND = longArrayOf(0xFF4E8A2CL, 0xFFA4D65EL)
    val BG = longArrayOf(0xFFF4F8EEL, 0xFF0F1D16L)
    val CARD = longArrayOf(0xFFFCFDF9L, 0xFF15251CL)
    val CARD2 = longArrayOf(0xFFEAF2E0L, 0xFF1C2F24L)
    val LINE = longArrayOf(0xFFD7E3CBL, 0xFF2E4436L)
    val INK = longArrayOf(0xFF1C2B22L, 0xFFF0F5EBL)
    val INK2 = longArrayOf(0xFF3F5246L, 0xFFC9D6C1L)
    val INK3 = longArrayOf(0xFF7F8E84L, 0xFF7F9184L)
    val ACCENT = longArrayOf(0xFF8A5A14L, 0xFFE3B65AL)
    val OK = longArrayOf(0xFF1F6B3FL, 0xFF8FE0A9L)
    val WARN = longArrayOf(0xFF7E5410L, 0xFFF1CF7CL)
    val DANGER = longArrayOf(0xFFB3261EL, 0xFFF4867EL)
    val INFO = longArrayOf(0xFF2A5F86L, 0xFF8CC7E6L)
}
