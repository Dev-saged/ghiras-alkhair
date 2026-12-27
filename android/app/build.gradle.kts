import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// نسخة التطبيق من version.json في جذر المستودع (مصدر واحد للويب والأندرويد)
// APP_VERSION: لاختبار الترقية على المحاكي فقط
val appVersion: String = System.getenv("APP_VERSION") ?: Regex("\"version\"\\s*:\\s*\"([0-9.]+)\"").find(rootProject.file("../version.json").readText())!!.groupValues[1]
val signing = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

val vectors = layout.buildDirectory.dir("contract-vectors").get().asFile.also { d -> d.mkdirs(); file("../../contract/vectors.json").copyTo(d.resolve("vectors.json"), overwrite = true) }
android {
    namespace = "org.ghiras.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.ghiras.app"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26
        targetSdk = 35
        versionName = appVersion
        versionCode = appVersion.split(".").let { (a, b, c) -> a.toInt() * 10000 + b.toInt() * 100 + c.toInt() }
        // إعداد FCM يُحقن وقت البناء (من fcm-config.mjs في CI) فلا يُكتب في الكود
        resValue("string", "app_name", "غراس الخير")
        buildConfigField("String", "FCM_APP_ID", "\"${System.getenv("FCM_APP_ID") ?: ""}\"")
        buildConfigField("String", "FCM_SENDER_ID", "\"${System.getenv("FCM_SENDER_ID") ?: ""}\"")
    }
    signingConfigs {
        create("release") {
            val f = System.getenv("SIGNING_STORE_FILE") ?: signing.getProperty("storeFile")
            if (f != null) {
                storeFile = file(f)
                storePassword = System.getenv("SIGNING_STORE_PASSWORD") ?: signing.getProperty("storePassword")
                keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: signing.getProperty("keyAlias")
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: signing.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        // نسخة معاينة تُثبَّت بجانب التطبيق الحالي دون أن تستبدله
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"; versionNameSuffix = "-preview"
            resValue("string", "app_name", "غراس الخير · معاينة")
            matchingFallbacks += listOf("release")
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null } ?: signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null } ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // فاحص LiveData في lifecycle 2.9 يتعطل مع lint هذا الإصدار؛ لا نستعمل LiveData
    lint { disable += "NullSafeMutableLiveData" }
    buildFeatures { compose = true; buildConfig = true }
    // اختبارات المنطق والعقد والمزامنة تعمل على الحاسوب وعلى أندرويد نفسه (تختلف محركاتهما: التعابير النمطية، SQLite، التشفير)
    sourceSets { for (t in listOf("test", "androidTest")) getByName(t) { java.srcDir("src/sharedTest/java"); resources.srcDir(vectors); resources.srcDir("src/sharedTest/resources") } }
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.isIncludeAndroidResources = true; unitTests.all { it.environment("SHOTS_DIR", System.getenv("SHOTS_DIR") ?: ""); System.getenv("ROBOLECTRIC_DEPS")?.let { d -> it.systemProperty("robolectric.offline", "true"); it.systemProperty("robolectric.dependency.dir", d) } } }
}

dependencies {
    val compose = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(compose)
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-process:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.firebase:firebase-messaging:24.1.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
}
