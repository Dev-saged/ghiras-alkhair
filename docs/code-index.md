# code-index (يُولَّد تلقائياً — لا تقرأه كاملاً)

> الاستعمال: `Grep "اسم_الرمز" docs/code-index.md` ثم Read بنطاق أسطر من الملف الناتج.

<!-- repomap:auto:start (tools/repomap.py — لا تعدّل يدوياً) -->
## Code index (auto)
> 55 ملفاً · 3672 سطراً. للتفاصيل: Grep باسم الرمز ثم Read بنطاق أسطر، لا تقرأ الملفات الكبيرة كاملة.
> الأكبر: vectors.json 927 · ghiras-worker.js 377 · schema.json 309 · MainActivity.kt 199 · repomap.py 146 · README.md 127 · firestore.rules 119 · Files.kt 86

### ./
- CLAUDE.md (53)
- README.md (127)
- sw.js (12)
- version.json (2)
### .github/workflows/
- android.yml (47)
- contract.yml (37)
- deploy-backend.yml (41)
- repomap.yml (41)
- unpack-zip.yml (79)
### android/
- README.md (15)
- build.gradle.kts (5)
- settings.gradle.kts (10)
### android/app/
- build.gradle.kts (74)
### android/app/src/main/
- AndroidManifest.xml (22)
### android/app/src/main/java/org/ghiras/app/
- App.kt (28): App
- Config.kt (20): Config
- Files.kt (86): Incoming, Files
- Lock.kt (14): LockPolicy
- MainActivity.kt (199): MainActivity
- Shell.kt (28): Shell
### android/app/src/main/java/org/ghiras/app/core/
- Crypto.kt (73): Crypto
- Hlc.kt (16): Hlc
- Text.kt (76): Text
### android/app/src/main/java/org/ghiras/app/push/
- Messaging.kt (31): Messaging
### android/app/src/main/res/drawable/
- ic_stat.xml (4)
### android/app/src/main/res/mipmap-anydpi-v26/
- ic_launcher.xml (3)
### android/app/src/main/res/values/
- colors.xml (2)
- strings.xml (2)
- themes.xml (14)
### android/app/src/main/res/values-night/
- colors.xml (2)
### android/app/src/main/res/xml/
- file_paths.xml (3)
- locales.xml (3)
### android/app/src/test/java/org/ghiras/app/
- ContractTest.kt (53): ContractTest
- ShellTest.kt (76): LockPolicyTest, ShellDocTest, IncomingTest, MainActivityTest
### backend/
- firebase.json (1)
- firestore.rules (119)
- ghiras-worker.js (377): ctEq, HttpError, sa, jwtRS, gToken, fs, P +30
- package.json (15)
### backend/tests/
- media.e2e.mjs (42): device, img, put, get
- push.e2e.mjs (60): cat, hkdf, fakeDevice, open, W, wait
- rules.test.mjs (41): as, t, auditRow
- stack.mjs (53): startStack
- sync.e2e.mjs (34): device
### backend/tools/
- fcm-config.mjs (19): tok, api
### contract/
- README.md (15)
- _page.mjs (18): withPage
- gen.mjs (63)
- package.json (2)
- schema.json (309)
- vectors.json (927)
- verify-web.mjs (36)
### docs/
- deploy.md (25)
- firestore-audit-rules.md (9)
- repo-map.md (63)
### tools/
- repomap.py (146): files, symbols, build, main
<!-- repomap:auto:end -->
