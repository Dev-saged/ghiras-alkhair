import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// نسخة التطبيق من version.json في جذر المستودع (مصدر واحد للويب والأندرويد)
val appVersion: String = Regex("\"version\"\\s*:\\s*\"([0-9.]+)\"").find(rootProject.file("../version.json").readText())!!.groupValues[1]
val signing = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "org.ghiras.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "org.ghiras.app"
        minSdk = 26
        targetSdk = 35
        versionName = appVersion
        versionCode = appVersion.split(".").let { (a, b, c) -> a.toInt() * 10000 + b.toInt() * 100 + c.toInt() }
        // إعداد FCM يُحقن وقت البناء (من fcm-config.mjs في CI) فلا يُكتب في الكود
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
    buildFeatures { buildConfig = true }
    testOptions { unitTests.isReturnDefaultValues = true; unitTests.isIncludeAndroidResources = true; unitTests.all { System.getenv("ROBOLECTRIC_DEPS")?.let { d -> it.systemProperty("robolectric.offline", "true"); it.systemProperty("robolectric.dependency.dir", d) } } }
}

// نسخة الموقع المدمجة: تُفتح عند غياب الإنترنت (تُنسخ من جذر المستودع وقت البناء)
val bundleWeb by tasks.registering(Copy::class) {
    from(rootProject.file("../index.html"), rootProject.file("../sw.js"), rootProject.file("../version.json"))
    into(layout.projectDirectory.dir("src/main/assets/web"))
}
tasks.named("preBuild") { dependsOn(bundleWeb) }

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("com.google.firebase:firebase-messaging:24.1.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
