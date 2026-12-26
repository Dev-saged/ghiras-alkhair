package org.ghiras.app

// كتلة الإعداد الوحيدة: بيع التطبيق لجمعية أخرى = تعديل هذا الملف فقط (الألوان في ui/Theme.kt مولّدة من رموز الموقع)
object Config {
    const val NAME = "غراس الخير"
    const val NAME_EN = "Ghiras Alkhair"
    const val TAGLINE = "نزرع الخير في كل مكان"
    const val PROMISE = "بدعمكم.. نقدم المزيد"
    const val CTA = "ساهم معنا"
    val PHONES = listOf("059-710-5591", "059-207-0400")
    // [النص، المعرّف، الأيقونة، الرابط]
    val SOCIALS = listOf(
        listOf("إنستغرام", "@ghiras.alkhayr22", "s-photo", "https://www.instagram.com/ghiras.alkhayr22/"),
        listOf("تيك توك", "@ghiras.alkhayr22", "s-reel", "https://www.tiktok.com/@ghiras.alkhayr22"),
        listOf("إكس", "@ghrassalkheir", "s-post", "https://x.com/ghrassalkheir"),
        listOf("فيسبوك", "غراس الخير", "s-people", "https://www.facebook.com/search/top?q=%D8%BA%D8%B1%D8%A7%D8%B3%20%D8%A7%D9%84%D8%AE%D9%8A%D8%B1"),
    )

    // السحابة: نفس قيم CLOUD_PRESET في الويب
    const val PROJECT = "ghiras-alkhair"
    const val API_KEY = "AIzaSyCmVmQHkelH4t6-STrbBr9CXOb14xuEg8c"
    const val WORKER = "https://ghiras-worker.dev-mr07.workers.dev"
    const val ORG = "ghras"
    const val FS_BASE = "https://firestore.googleapis.com/v1"
    const val ID_BASE = "https://identitytoolkit.googleapis.com"
    const val ST_BASE = "https://securetoken.googleapis.com"
    const val SITE = "https://dev-saged.github.io/ghiras-alkhair/"

    val FCM_APP_ID: String = BuildConfig.FCM_APP_ID
    val FCM_SENDER_ID: String = BuildConfig.FCM_SENDER_ID
    // ملف واحد يُنشر مع الـAPK نفسه في الإصدار: النسخة والرابط والبصمة والحجم وما الجديد
    const val UPDATE_FEED = "https://github.com/Dev-saged/ghiras-alkhair/releases/latest/download/update.json"

    const val LOCK_GRACE_MS = 5 * 60_000L
}
