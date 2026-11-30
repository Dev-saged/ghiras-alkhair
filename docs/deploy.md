# النشر (ساجد)

## 1. قواعد Firestore (كل إصدار يغيّر `backend/firestore.rules`)
Firebase Console ← مشروع `ghiras-alkhair` ← Firestore Database ← Rules ← الصق محتوى `backend/firestore.rules` كاملاً ← Publish.

## 2. الـWorker
Cloudflare ← Workers & Pages ← `ghiras-worker` ← Edit code ← الصق `backend/ghiras-worker.js` كاملاً ← Deploy.

## 3. حاوية الصور R2 (مرة واحدة، من 1.8.0)
1. Cloudflare ← R2 ← Create bucket ← الاسم `ghiras-media` (الموقع تلقائي).
2. `ghiras-worker` ← Settings ← Bindings ← Add ← R2 bucket ← Variable name: `MEDIA` ← Bucket: `ghiras-media` ← Save، ثم Deploy.
3. في التطبيق (حساب المدير): الإعدادات ← المزامنة السحابية ← «نقل الصور إلى R2». يمكن إيقافه وإكماله لاحقاً.
4. بعد تحديث كل الأجهزة: «إلزام النسخة» حتى لا يبقى جهاز قديم لا يرى صور R2.

قبل ربط الحاوية يستمر التطبيق بالطريقة القديمة تلقائياً، فلا يتعطل شيء.

## 4. الإشعارات (من 2.0.0)
- لا أسرار جديدة: مفاتيح VAPID تُولَّد تلقائياً أول مرة وتُحفظ في Firestore (مجموعة `server`، لا تصلها القواعد).
- لتطبيق الأندرويد (FCM): Google Cloud Console ← مشروع `ghiras-alkhair` ← APIs ← فعّل «Firebase Cloud Messaging API». حساب الخدمة الافتراضي `firebase-adminsdk` يملك الصلاحية.
- كل مستخدم يفعّلها من: الإعدادات ← الإشعارات (اليتيم من صفحته الرئيسية). تعمل في Chrome والتطبيق المثبّت على الشاشة الرئيسية.

## الترتيب الآمن لكل إصدار
القواعد ← الـWorker ← تحديث التطبيق على الأجهزة ← «إلزام النسخة» من المدير.
