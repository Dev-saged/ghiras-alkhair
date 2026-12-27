# repo-map

Keep under 5KB. No code. Update by 2 lines after every change.

## Files
- `index.html` — كل التطبيق (~7350 سطر، CSS+JS مضمّن): PWA كفالة أيتام، RTL، IndexedDB، مزامنة Firestore REST.
- `android/` صَدَفة أندرويد (Kotlin، WebView) تعرض الموقع الحي نفسه، ونسخة مدمجة `assets/web` (تُنسخ وقت البناء) عند انقطاع الشبكة: `MainActivity` (جسر `GhirasNative` مقصور على أصل الموقع: حفظ/مشاركة/طباعة/صور/FCM/قفل/لون الشريط)، `Lock.kt` سياسة القفل على مستوى التطبيق، `Files.kt`، `Shell.kt`، `push/`، `core/`+`ContractTest`. اختبارات `ShellTest` (قفل، تجميع ملفات، Robolectric). CI `android.yml`.
- `contract/` عقد البيانات: `schema.json` + `vectors.json` (174 متجهاً) يولّدهما `gen.mjs` ويتحقق منهما `verify-web.mjs`؛ الأندرويد يقرأ نفس المتجهات.
- `backend/tests/` اختبارات القواعد (`rules.test.mjs`) ومزامنة جهازين حقيقية (`sync.e2e.mjs` عبر `stack.mjs`: الـWorker الحقيقي + محاكيا Firestore وAuth) · CI في `.github/workflows/contract.yml`.
- `backend/` نسخة مرجعية من قواعد Firestore وWorker المنشورَين (تُنشر يدوياً) · `sw.js` service worker · `version.json` إشعار التحديث · `.claude/skills/*` مراجع · `.claude/session-handoff.md` حالة آخر جلسة.

## Sections (SECTION markers)
فواصل `/* ══ N العنوان ══ */` بالعربية؛ المعتمَد نص العنوان لا الرقم (ترقيم فيه فجوات/تكرار قديم غير مُصلَح؛ أسطر JS تقريبية).

CSS(29-953): رموز·أساس·خلفية حيّة·شعار وافتتاحية·هيكل·مكوّنات·لوحة إعلان·سحب وتحديث·حركة·إعدادات وفحص·بوابة ونماذج·حسابات ونسخ·أيتام·مالية ومستندات·لوحة وتقارير·سحابة وبوابة·تسجيل وفحص مدير

JS(~1124-7350): ثوابت1126·أدوات1152·إشارات1188·حالة1209·مسارات1237·هيكل وتنقل1264·واجهات1349·تفاعلات1469·تحديثات1606·PWA1639·عمال1669·تشفير وتطبيع1697·ساعة منطقية1776·مخطط وترحيل1790·أدوار وصلاحيات1863·مستودع1927·بوابة وجلسة2800(DONOR_SCHEMA)·حسابات ونسخ2955·نموذج يتيم3251·Excel/CSV3366(`Xlsx.read/write`,`readTable`,`importTemplate`)·ضغط وصور3488·منطق أيتام3563·مكوّنات يتيم3734·شاشات أيتام3781(`orphanImportView`)·متابعات4162·مالية4188·منطق مالية ومساعدات4247·PDF ورسم4375·واجهات مستندات وكفالة4637·مساعدات ومتبرعون4940·تحليلات5206·استعلام ذكي5319·رسوم وتصدير5384·تقارير5510·رئيسية5691·سحابة Firestore5745·سحابة واجهات6159·تسجيل6363·تسجيل رموز6545·٤٥ محرك schema~6716·٤٦ استيراد بالكود~6830·٤٧ محرك قوائم~6925·٤٨ محرك تفصيل~6985·موظفون/مشاريع/مصروفات~7000·(تكرار١٣)إقلاع~7280·(تكرار٤١)test~7300

## Key functions and IDs
- `APP`(=CONFIG) `ROUTES`(=وحدات/nav) `SCHEMA`(IndexedDB v1-v3) `DB_VERSION` `ROLE_CAPS`
- `repo`(`openIDB`)، صلاحيات `capSet/can/need/isSelf`
- `entityForm`+`FieldKinds`(قسم ٤٥) — نماذج staff/projects/expenses/donors
- `entityList`(قسم ٤٧): قائمة من schema (virtual/دفعات، embed داخل تبويب، `destroy()`) + `listOrEmpty` — الأيتام/المصروفات/كفالات(شهر+دفعي)/المساعدات/المتابعات/حسابات
- `entityDetail`(قسم ٤٨): صفحة سجل (hero+أقسام+حذف؛ hooks: load/actions/kpis/mid/sections/after/on) — `donorView/staffView/projectView/orphanProfileView`
- `codeImportDlg`(قسم ٤٦) — محرك استيراد Excel عام بالكود؛ يستخدمه `openAidImport`/`openSponsorImport` (يعيد استخدام `Finance.addAid`/`Finance.record` نفسها، فلا تحقّق مكرر)
- `#/test` — اختبار ذاتي مخفي للمدير
- IDs أساسية: `#gate #splash #shell #rail-nav #topbar #page-title #theme-btn #sync-chip #net-chip #me-btn #update-banner #main #outlet #dock #more-sheet #me-sheet #dyn-sheet #scrim #toasts`
- أدوار: admin/officer/accountant/viewer/orphan

## Decisions
- ملف واحد بلا بناء، CSP صارم. IndexedDB: `SCHEMA[]` تراكمي. Firestore REST عبر Worker. صلاحيات: route guard+`capSet`+قواعد Firestore.
- نماذج staff/projects/expenses/donors أصبحت schema-driven (قسم ٤٥)؛ القوائم/التفصيل/التقارير وaid/followups بقيت كما هي (غير CRUD بسيط).
- استيراد Excel دفعي بالكود (قسم ٤٦): قالب، معاينة، استمرار على الصحيح، تقرير أخطاء؛ الحفظ عبر `Finance.addAid`/`Finance.record`.

- v1.4.0 مرفقات: `zipBlob` (ZIP بلا ضغط، CRC32، أسماء UTF-8) و`viewMedia`/`downloadAllMedia`/`mediaFileName` بعد `IMG_NA`؛ زر `data-dlmedia` في قسم مرفقات ملف اليتيم؛ `cardData` يعيد `atts` (صور مفكوكة) و`drawCard` يرسمها شبكة بعناوين. الأشهر: `MONTHS_AR` و`monthName` (لا Intl للأشهر؛ التاريخ الهجري أُزيل).

- v1.5.0 فواتير: قسم «فواتير وتصدير جماعي» قبل ٤٥: `invItems`/`invReport`/`invJobs`/`invRender` (تقرير R يمر عبر `drawReport` و`exportXlsx(R,name,out)`)، `runBatch` (تتابع، ZIP ≤`BATCH_MAX`=40، إيقاف)، `openInvoiceDlg`/`openCardsDlg` وزر `data-bulk` عام. كشف اليتيم: حالة `part` وأشهر `recs` الموجودة فقط.

- v1.6.0 مزامنة (§٣٩): `push(stage)` مرحلتان (بيانات ثم صور عبر `repo.syncPeek(n,pred)`)، الصور بعد السحب وتتوقف إن وصل تغيير (`again`)؛ `POLL_STEPS` من 1.5ث، `arm` يحدّ بـ10ث للنشط (`lastAct`) و30ث للساكن؛ `later()` 0.6ث؛ focus/pageshow يوقظان المزامنة. لا تغيير في Worker/Rules.

- v1.7.0 أساس المنصتين: `verCmp/isOutdated` و`meta/app.min` (يضبطه المدير بزر «إلزام النسخة»؛ `Cloud.setMinClient`)، `appGate` يقرأ pulse قبل الرفع فالجهاز الأقدم يسحب ولا يكتب (حالة `outdated`)؛ صفوف `audit` تحمل `u`=uid التوكن (`tokUid` من استجابة الدخول) والقاعدة تفرض تطابقه.

- v1.8.0 الصور في R2: الـWorker `/v1/media/put|get|del` (ربط `MEDIA`، المفتاح `<org>/<mediaId>`، oid في بيانات الكائن، اليتيم لملفه فقط، الجلسة تحمل oid)؛ العميل `r2Put/r2Get/r2Del` و`mediaWrites` يرفع لـR2 ويكتب mediaIdx بـ`r2:1,n:-1` ويحذف الأجزاء، ويعود للأجزاء إن ردّ الـWorker NO_R2/404؛ `migrateMedia` + زر «نقل الصور إلى R2».

- v1.9.0 مركز القيادة (قسم ٣٨ب، يغلّف VIEWS.dashboard بعد ٣٨): `ROLE_TITLE`، `ACTS` (أول 4 إجراءات يملكها الدور)، `queue()` (كفالات الشهر، متابعات متأخرة/خلال أسبوع، طلبات التعديل والتسجيل، تنبيهات مختارة) و`syncText` لحالة الحفظ؛ تبويبات `ov/an/ac` تنقل عقد ٣٨ (hero/kpis/dx/activity) دون إعادة رسمها، والتبويب محفوظ في localStorage. CSS «مركز القيادة» قبل @media print.

- v2.0.0 الإشعارات: الـWorker `EV` (aid/sp لليتيم، cr/reg للمدير ومسؤول الحالات)، `webPush` (RFC 8291 + VAPID مولّد في `server/vapid`)، `fcmPush`، `pushSubs` (قواعد مغلقة)، تنظيف 404/410؛ العميل `evq/evAdd/notify` في `push()` بعد نجاح الرفع (لا في uploadAll)، `pushEnable/pushDisable`، `pushCard()` في الإعدادات وبوابة اليتيم، `sw.js` يعرض الإشعار ويفتح الرابط.

- v2.1.0 تطبيق = الموقع: الويب `Native` (قبل `download`) يحوّل التنزيل/PDF/المشاركة/الإشعارات (FCM `kind:fcm`) للتطبيق، `lockCard()` في الإعدادات، `checkUpdate` يقارن `android.version` بنسخة الصدفة. أُزيلت شاشات Compose ومحرك المزامنة الأصلي.

- v2.2.0 الرئيسية حسب الدور (٣٨ب `LAYOUT`/`Q_KEYS`/`Q_TITLE`): بلا تبويبات؛ التحليلات (dx) أُزيلت من ٣٨ والنشاط صار تقرير `activity` في ٣٧. بوابة اليتيم بتبويبات `data-pt` (ملفي/كفالتي/مساعداتي) ومجموعات `details.grp` مطوية.
- v2.2.0 قفل الخمول: `LOCK_OPTS=[0,5,10,30]`، الافتراضي 0 (معطّل)، `lv:2` يلغي قيمة 10 القديمة المحفوظة.

- v3 (فرع feature/v3-native): تطبيق أصلي Compose يطابق الموقع: `ui/Theme.kt` رموز الموقع محوّلة sRGB + سلم الخط المرن + `webShape`، `ui/WebIconData.kt` مولّد من رموز i-* (لا يُعدَّل يدوياً)، `ui/Components.kt`، `ui/Shell.kt`، `ui/Gate.kt`، `ui/Dashboard.kt`، `ui/Model.kt`. جرد المطابقة `docs/native-parity.md`. نسخة معاينة `assemblePreview` بمعرّف `.preview`.
- v3 البيانات والأقسام: `data/Repo.kt` (حفظ/حذف بتشفير الحقول الحساسة والفهرس الأعمى وHLC والسجل)، `data/Orphans.kt` (مخطط اليتيم)، `data/Finance.kt` (العملة الأساس، أسعار الصرف المؤرّخة، المراجعات الشهرية)، `data/Ledger.kt` (المتبرعون، المصروفات، المساعدات)؛ الشاشات `ui/Orphans.kt` `ui/Finance.kt` `ui/Ledger.kt`.
- v3 (3.0.0) أقسام إضافية: `data/Team.kt` `ui/Team.kt` (متابعات/موظفون/مشاريع)، `data/Analytics.kt` (محرك التحليلات + QueryParser العربي) `ui/Reports.kt`، `core/Docs.kt` (PDF/Excel أصلي)، `data/Accounts.kt` `data/Admin.kt` `ui/Admin.kt` (حسابات/طلبات/تسجيل ECDH/سلة/إعدادات/قفل)، `data/Media.kt` `ui/MediaUi.kt` (R2)، `data/Portal.kt` `ui/Portal.kt` (selfSubs)، `data/RegPortal.kt` `ui/RegFlow.kt` (التسجيل العام).
- v3 اختبارات: `RepoTest` `OrphansTest` `FinanceTest` `LedgerTest` + لقطات `ScreenshotTest` (65 اختباراً)؛ تكامل الويب↔الأصلي `backend/tests/android.e2e.mjs`.

## Solved bugs (never reintroduce)
- v1.3.1 صور: `compressImage` يقرأ الملف فوراً ويكشف الصيغة من البايتات (`sniffImage`) ولا يثق بـfile.type؛ HEIC (v1.3.4) بلا ملفات إضافية: `Lib.ensure('heic')` (jsdelivr+SHA، كاش libs) ثم `patchHeic` يزيل new Function فيعمل في iframe srcdoc تحت CSP الصارمة (لا تُخفَّف). `imgSource` مشترك لـcompressImage/regCompress/صورة الموظف/الختم؛ `keepRawImage` يحفظ الأصل بدل الرفض (≤6MB، التسجيل ≤820KB) وIMG_NA معاينة بديلة. SW: طلبات iframe لا تُخزَّن كصفحة التطبيق.
- v1.3.1 تدقيق: كان `audit` محلياً بلا مزامنة. الآن `Cloud.pushAudit`/`cloudApplyAudit` (مجموعة `audit`؛ القاعدة في backend/firestore.rules؛ صف معيب لا يحجب). صفوف sync/seed/backup محلية (تجنّب حلقة).

- v1.7.0 بوابة الحد الأدنى: الرفع يسبق السحب، لذا يُقرأ pulse (والحد الأدنى) قبل الرفع وإلا يكتب الجهاز القديم دورة كاملة قبل أن يعلم.

- v1.8.0 وثائق R2 تُكتب بـ`n:-1` لأن النسخ القديمة كانت ستقبل n=0 وتحفظ صورة فارغة. وفي الاستدعاء الاختياري `f?.(x)` لا تُقيَّم الوسائط إن كانت f فارغة؛ لا تضع `++` داخلها.

- v2.1.0 قفل أندرويد كان مربوطاً بإنشاء الشاشة فيقفل بعد الدخول وعند التدوير والإلغاء يُخرج من التطبيق: القفل الآن في `App` (معطّل افتراضياً، بعد غياب ≥5د فقط، `configChanges`، الطلب في onResume، الإلغاء يبقي شاشة القفل).

- v2.2.0 حالتان متناقضتان في البطاقة («متصل» و«دون اتصال» معاً): حالة واحدة `cc-sync` تجمع الاتصال والمزامنة؛ شريحة `online-chip` تُزال في الرئيسية.

## Open issues
- تعميم schema (مراحل): ✅١ أيتام+مصروفات ✅٢ نسخ احتياطي+كفالات(شهر) ✅٣ تفصيل المتبرعين+سجل المساعدات ✅٤ تفصيل الموظفين/المشاريع+المتابعات ✅٥ حسابات(مستخدمون)+كفالات(دفعي؛ FX وسجل التدقيق يدويان). ✅٦ أيتام(تفصيل) ✅٧ التقارير(emptyC؛ R_ مخطط أصلاً)

- v3.1.0 أندرويد، المزامنة: `Cloud.sync` آمنة من أي خيط وتندمج طلباتها؛ `push` وحدات ≤80 مع تنصيف عند الرفض و`block` للعزل (kv `blocked`)؛ `pull` متوازٍ وحالة `partial`؛ الصور بعد البيانات (`pushPhotos`/`pullPhotos`/`fetchMedia`). `AutoSync` (بعد الحفظ 1.2ث، عودة الشبكة، كل 20ث ظاهراً) و`SyncWorker` (دوري 15د + `sync-now` مستعجل يُعاد). الواجهة `ui/SyncUi.kt`.
- v3.1.0 `data/Folder.kt` (Documents/غراس الخير على 11+، وAndroid/media في الأقدم) · `data/Vault.kt` (ملفات `.ghiras` مشفّرة: بانتظار المزامنة، نسخة يومية تبقى 3، استعادة بالدمج) · `data/Updates.kt` (`Updater`/`UpdateWorker`/`UpdateReceiver`، يقرأ `update.json` المنشور مع الإصدار) · `ui/UpdateUi.kt` · `ui/Sheets.kt` (الأوراق في الجذر).
- v3.1.0 اختبارات `src/sharedTest` تعمل على الحاسوب وعلى المحاكي؛ `ci/device.sh` و`.github/workflows/device.yml` (API 26/29/30/33/35: اختبارات، تحديث ذاتي، ترقية من المنشور).
- v3.1.0 ويب: سجل مرفوض 400/413 يُعزل (`stuck`/`hold`)، أول اتصال فاشل يُعاد (`restart`)، شارة الشبكة تصف السحابة.

- v3.2.0 أندرويد: `core/Table.kt` (قارئ xlsx/csv بحدود) · `data/Importer.kt` (أيتام/مساعدات/كفالات/مستفيدون: `autoMap`→`plan`→`commit`) · `data/Letterheads.kt` (مخزن `letterheads` المشترك + `org.stamp`/`org.signature`) · `ui/Tools.kt` (ورقة الاستيراد، بطاقات الجميع، الفاتورة، الترويسات) · `Docs.pdf` لعدة مستندات في ملف واحد.
- v3.2.0 README: الصور `hero/gallery/desktop/android.jpg` من بيانات وهمية، والأزرار `btn-*.svg`؛ نص SVG الذي يخلط العربية باللاتينية يُغلَّف بـU+202B/U+202C.

## Solved bugs (3.1.0)
- كل حفظ ورفع يفشل على الهاتف الحقيقي في 3.0.0: `Regex("(?U)…")` غير مدعوم في أندرويد فيسقط `Text` كله؛ الحل محارف صريحة، والحارس تشغيل اختبارات المنطق على المحاكي.
- المزامنة اليدوية على خيط الواجهة (NetworkOnMainThread) · لا مزامنة عند الفتح · جلسة الصور تنتهي بعد 12 ساعة · سجل مرفوض يوقف الطابور · فشل سحب يظهر «ok».
- `getPackageArchiveInfo` يُرجع `signingInfo` فارغاً على API 28-29؛ يُقرأ `signatures`.
- ظل البطاقات بزاوية واحدة: `webShadow` يرسم نصف قطر كل زاوية.

- v3.2.1 حدود النظام: `ui/SystemBars.kt` (`SystemBarsFrame` حول `GhirasRoot`، `statusBand`/`navBand` تُستعمل أيضاً في `MainActivity.bars`)؛ ويب: `html::before/::after` و`--bar-top`، والورقة وخلفيتها داخل `env(safe-area-inset-bottom)`.
- v3.2.1 اختبارات `NewScreensTest.bars*` تحاكي الأشرطة بـ`dispatchApplyWindowInsets`، و`barsGuard` يفحص لون الحزامين بالبكسل.

## Solved bugs (3.2.0)
- مفتاح التشغيل (`Toggle`) كانت دائرته تخرج من الإطار في RTL؛ المساعدة النقدية كانت تُحفظ بلا قيمة؛ ترتيب العربية مع الأرقام في عناوين PDF (استعمل `ltr()`).
- غياب عمود اختياري في Excel لا يفتح شاشة الأعمدة؛ يظهر تنبيه فقط. وحده عمود الاسم إلزامي للأيتام.

## Solved bugs (3.2.1)
- التطبيق كان يُرسم تحت شريط الحالة وأزرار التنقل (الخلفية المتحركة تتجاوز حدودها): الآن غلاف واحد بحزامين صلبين و`clipToBounds`. الموقع: `black-translucent` أُبدل بـ`default`، ولون `theme-color` حزام غامق.
- CI لم يكن ينشر 3.2.1: Robolectric ينزّل ملفاته من Maven أثناء الاختبار فيُرفض. الآن خطوة `robolectric jars` (cache + curl بمهلة وإعادة) و`ROBOLECTRIC_DEPS` بلا شبكة. واختبار «دون اتصال» كان يحرر المنفذ فيرد خادم آخر: `FakeCloud.cut()`.
- اختبار التحديث الذاتي على API 29 نفدت ذاكرته (16MB) لقراءة الملف كاملاً: البصمة تُحسب أثناء القراءة.
