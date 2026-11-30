# النشر

كل شيء يُنشر تلقائياً من GitHub عند الدمج في `main`:
- الموقع: GitHub Pages.
- القواعد والـWorker وربط R2: `.github/workflows/deploy-backend.yml` (`backend/wrangler.toml`).
- تطبيق الأندرويد: `.github/workflows/android.yml` يبني APK موقّعاً ويضعه في Releases، ويهيّئ الإشعارات من Firebase تلقائياً (`backend/tools/fcm-config.mjs`).

## الأسرار (مرة واحدة): GitHub ← المستودع ← Settings ← Secrets and variables ← Actions ← New repository secret
| الاسم | من أين |
|---|---|
| `CLOUDFLARE_API_TOKEN` | Cloudflare ← My Profile ← API Tokens ← Create Token ← قالب «Edit Cloudflare Workers» |
| `CLOUDFLARE_ACCOUNT_ID` | Cloudflare ← Workers & Pages ← العمود الجانبي «Account ID» |
| `FIREBASE_SA` | نفس JSON حساب الخدمة الموجود في سر الـWorker `FIREBASE_SA` (Firebase ← Project settings ← Service accounts ← Generate new private key) |
| `SIGNING_KEYSTORE_B64` · `SIGNING_STORE_PASSWORD` · `SIGNING_KEY_ALIAS` · `SIGNING_KEY_PASSWORD` | مفتاح التوقيع الدائم للتطبيق (سُلّم لساجد؛ احتفظ بنسخة آمنة: فقدانه يمنع تحديث التطبيق المثبّت) |

بعد إضافتها: Actions ← deploy-backend ← Run workflow (أو أي دمج في main).

## بعد أول نشر
1. حاوية R2 `ghiras-media` أُنشئت. من حساب المدير: الإعدادات ← المزامنة ← «نقل الصور إلى R2».
2. بعد تحديث كل الأجهزة: «إلزام النسخة».
3. الإشعارات: كل مستخدم يفعّلها من الإعدادات (اليتيم من صفحته).

## الترتيب الآمن
القواعد ← الـWorker ← التطبيق (يضمنه ترتيب المهام في deploy-backend). الموقع 2.0 يعمل مع الخلفية القديمة حتى تُنشر (رجوع تلقائي للصور، وتأجيل سجل التدقيق والإشعارات).
