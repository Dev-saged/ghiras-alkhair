# غراس الخير — تطبيق أندرويد أصلي

Kotlin + Jetpack Compose، يتكلم مع نفس الـWorker وFirestore وصيغة البيانات التي يستعملها الويب (`contract/`).

- `core/` التشفير والتطبيع والساعة المنطقية (مطابقة للويب بمتجهات `contract/vectors.json` في `ContractTest`).
- `data/` المزامنة (`Cloud`)، التخزين المحلي SQLite (`Store`)، أسرار الجلسة في Android Keystore (`SecureStore`)، مزامنة دورية (`SyncWorker`).
- `ui/` الشاشات: الدخول، لوحة التحكم حسب الدور، الأيتام، ملف اليتيم، تسجيل مساعدة، الإعدادات، وبوابة اليتيم.
- `push/` إشعارات FCM (تُفعَّل بملء `FCM_APP_ID` و`FCM_SENDER_ID` في `Config.kt`).
- `Config.kt` كتلة الإعداد الوحيدة (الاسم، السحابة، الألوان).

## البناء
`./gradlew assembleRelease` — النسخة من `version.json`. GitHub Actions (`android.yml`) يبني ويختبر ويرفع APK إلى Releases عند الدفع إلى `main`.

## الاختبارات
- `ContractTest`: توافق التشفير والصيغ مع الويب.
- `InteropTest`: دخول ومزامنة حقيقية مع الويب عبر الـWorker ومحاكيات Firebase (`backend/tests/android.e2e.mjs`).
- `ScreenshotTest`: لقطات الشاشات (`SHOTS_DIR=...`).
