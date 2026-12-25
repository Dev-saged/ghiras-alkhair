# code-index (يُولَّد تلقائياً — لا تقرأه كاملاً)

> الاستعمال: `Grep "اسم_الرمز" docs/code-index.md` ثم Read بنطاق أسطر من الملف الناتج.

<!-- repomap:auto:start (tools/repomap.py — لا تعدّل يدوياً) -->
## Code index (auto)
> 100 ملفاً · 18561 سطراً. للتفاصيل: Grep باسم الرمز ثم Read بنطاق أسطر، لا تقرأ الملفات الكبيرة كاملة.
> الأكبر: package-lock.json 9015 · vectors.json 927 · Components.kt 438 · Orphans.kt 427 · Dashboard.kt 382 · ghiras-worker.js 377 · Team.kt 374 · Cloud.kt 317

### ./
- CLAUDE.md (63)
- README.md (127)
- sw.js (12)
- version.json (1)
### .github/workflows/
- android.yml (47)
- contract.yml (37)
- deploy-backend.yml (41)
- repomap.yml (41)
- unpack-zip.yml (79)
### android/
- README.md (15)
- build.gradle.kts (6)
- settings.gradle.kts (10)
### android/app/
- build.gradle.kts (87)
### android/app/src/main/
- AndroidManifest.xml (22)
### android/app/src/main/java/org/ghiras/app/
- App.kt (40): App
- Config.kt (35): Config
- Files.kt (86): Incoming, Files
- Lock.kt (14): LockPolicy
- MainActivity.kt (36): MainActivity
### android/app/src/main/java/org/ghiras/app/core/
- Crypto.kt (73): Crypto
- Docs.kt (132): Col, Sec, Doc, Docs
- Hlc.kt (16): Hlc
- Text.kt (76): Text
### android/app/src/main/java/org/ghiras/app/data/
- Accounts.kt (76): Accounts
- Admin.kt (123): Admin
- Analytics.kt (211): Analytics, QueryParser
- Cloud.kt (317): User, Endpoints, SyncState, Cloud
- Finance.kt (93): Finance
- Http.kt (50): CloudError, Msg, Http
- Ledger.kt (52): Ledger
- Media.kt (51): Media
- Orphans.kt (137): OrphanSchema, OrphansLogic
- Portal.kt (80): Portal
- RegPortal.kt (82): RegPortal
- Repo.kt (108): Repo
- SecureStore.kt (37): Secrets, SecureStore
- Store.kt (57): Store
- SyncWorker.kt (16): SyncWorker
- Team.kt (72): Team
- Updates.kt (16): Updates
### android/app/src/main/java/org/ghiras/app/push/
- Messaging.kt (35): Messaging
### android/app/src/main/java/org/ghiras/app/ui/
- Admin.kt (266): AccountsScreen, RequestsScreen, RegistrationScreen, BackupScreen, SettingsScreen, PasswordSheet, ForcePassword +1
- Components.kt (438): T, webVector, Ic, Sh, Modifier.webShadow, shadow1, shadow2 +29
- Dashboard.kt (382): Board, Fin, loadBoard, ltr, money, Dashboard, Act +4
- Finance.kt (297): spLabel, methodLabel, SponsorshipsScreen, MonthSwitch, batchReceive, plain, Modifier.verticalScrollable
- Gate.kt (94): Modifier.gateBg, Gate
- Ledger.kt (301): ListRow, DonorsScreen, ExpensesScreen, AidScreen
- MediaUi.kt (82): thumbBitmap, decodeUri, MediaSection
- Model.kt (120): Route, Caps, monthKey, monthName, greeting, longDate, nf +6
- Orphans.kt (427): OrphansScreen, PortraitRing, SearchBox, ChipBtn, SecCardO, KvCard, Toggle +2
- Portal.kt (96): OrphanPortal
- RegFlow.kt (91): RegFlow
- Reports.kt (203): ExportBar, ReportsScreen
- Shell.kt (253): AppState, GhirasRoot
- Team.kt (374): openUrl, SubHead, FuRow, FollowupsScreen, OrphanPicker, FollowupSheet, StaffScreen +2
- Theme.kt (74): Palette, Raw, Fs, webShape, S, GhirasTheme
- WebIconData.kt (92): WebIconData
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
- AdminTest.kt (95): AdminTest
- AnalyticsTest.kt (60): AnalyticsTest
- ContractTest.kt (53): ContractTest
- FinanceTest.kt (65): FinanceTest
- InteropTest.kt (52): InteropTest
- LedgerTest.kt (50): LedgerTest
- OrphansTest.kt (51): OrphansTest
- RepoTest.kt (62): RepoTest
- ScreenshotTest.kt (109): ScreenshotTest, ScreenshotTallTest
- ShellTest.kt (58): LockPolicyTest, IncomingTest, MainActivityTest
- TeamTest.kt (54): TeamTest
### backend/
- firebase.json (1)
- firestore.rules (119)
- ghiras-worker.js (377): ctEq, HttpError, sa, jwtRS, gToken, fs, P +30
- package-lock.json (9015)
- package.json (15)
### backend/tests/
- android.e2e.mjs (40): gradle, out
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
- native-parity.md (76)
- repo-map.md (73)
### tools/
- repomap.py (151): files, symbols, build, main
<!-- repomap:auto:end -->
