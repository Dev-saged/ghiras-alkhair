# code-index (يُولَّد تلقائياً — لا تقرأه كاملاً)

> الاستعمال: `Grep "اسم_الرمز" docs/code-index.md` ثم Read بنطاق أسطر من الملف الناتج.

<!-- repomap:auto:start (tools/repomap.py — لا تعدّل يدوياً) -->
## Code index (auto)
> 121 ملفاً · 20746 سطراً. للتفاصيل: Grep باسم الرمز ثم Read بنطاق أسطر، لا تقرأ الملفات الكبيرة كاملة.
> الأكبر: package-lock.json 9015 · vectors.json 927 · Cloud.kt 457 · Components.kt 433 · Orphans.kt 422 · Dashboard.kt 382 · Team.kt 379 · ghiras-worker.js 377

### ./
- CLAUDE.md (73)
- README.md (173)
- sw.js (12)
- version.json (1)
### .github/workflows/
- android.yml (62)
- contract.yml (37)
- deploy-backend.yml (41)
- device.yml (49)
- repomap.yml (41)
- unpack-zip.yml (79)
### android/
- README.md (15)
- build.gradle.kts (6)
- settings.gradle.kts (10)
### android/app/
- build.gradle.kts (99)
### android/app/src/androidTest/java/org/ghiras/app/
- DeviceTest.kt (55): DeviceTest
### android/app/src/debug/res/xml/
- network.xml (3)
### android/app/src/main/
- AndroidManifest.xml (31)
### android/app/src/main/java/org/ghiras/app/
- App.kt (60): App
- Config.kt (36): Config
- Files.kt (78): Incoming, Files
- Lock.kt (14): LockPolicy
- MainActivity.kt (47): MainActivity
### android/app/src/main/java/org/ghiras/app/core/
- Crypto.kt (73): Crypto
- Docs.kt (150): Col, Sec, Doc, Docs
- Hlc.kt (16): Hlc
- Table.kt (80): Sheet0, Table
- Text.kt (77): Text
### android/app/src/main/java/org/ghiras/app/data/
- Accounts.kt (76): Accounts
- Admin.kt (123): Admin
- Analytics.kt (211): Analytics, QueryParser
- Cloud.kt (457): User, Endpoints, SyncState, Cloud
- Finance.kt (93): Finance
- Folder.kt (34): Folder
- Http.kt (57): CloudError, Msg, Http
- Importer.kt (176): Importer
- Ledger.kt (52): Ledger
- Letterheads.kt (48): Letterheads
- Media.kt (59): Media
- Orphans.kt (137): OrphanSchema, OrphansLogic
- Portal.kt (80): Portal
- RegPortal.kt (82): RegPortal
- Repo.kt (108): Repo
- SecureStore.kt (37): Secrets, SecureStore
- Store.kt (62): Store
- SyncWorker.kt (76): AutoSync, SyncWorker
- Team.kt (72): Team
- Updates.kt (204): Release, UpPhase, UpState, Updater, UpdateWorker, UpdateReceiver
- Vault.kt (88): Vault
### android/app/src/main/java/org/ghiras/app/push/
- Messaging.kt (37): Messaging
### android/app/src/main/java/org/ghiras/app/ui/
- Admin.kt (270): AccountsScreen, RequestsScreen, RegistrationScreen, BackupScreen, SettingsScreen, PasswordSheet, ForcePassword +1
- Components.kt (433): T, fixed, webVector, Ic, Sh, Modifier.webShadow, shadow1 +29
- Dashboard.kt (382): Board, Fin, loadBoard, ltr, money, Dashboard, Act +4
- Finance.kt (298): spLabel, methodLabel, SponsorshipsScreen, MonthSwitch, batchReceive, plain, Modifier.verticalScrollable
- Gate.kt (94): Modifier.gateBg, Gate
- Ledger.kt (305): ListRow, DonorsScreen, ExpensesScreen, AidScreen
- MediaUi.kt (92): thumbBitmap, decodeUri, MediaSection
- Model.kt (120): Route, Caps, monthKey, monthName, greeting, longDate, nf +6
- Orphans.kt (422): OrphansScreen, PortraitRing, SearchBox, ChipBtn, SecCardO, KvCard, Toggle +2
- Portal.kt (96): OrphanPortal
- RegFlow.kt (91): RegFlow
- Reports.kt (203): ExportBar, ReportsScreen
- Sheets.kt (84): SheetItem, SheetHost, Sheet, SheetLayer
- Shell.kt (248): AppState, GhirasRoot
- SyncUi.kt (142): syncTitle, syncLineText, syncColor, SyncPill, SyncSheet, PullSync, FolderSheet +1
- SystemBars.kt (48): statusBand, navBand, SystemBarsFrame
- Team.kt (379): openUrl, SubHead, FuRow, FollowupsScreen, OrphanPicker, FollowupSheet, StaffScreen +2
- Theme.kt (74): Palette, Raw, Fs, webShape, S, GhirasTheme
- Tools.kt (230): ImportSheet, orphanCard, OrphanTools, AidMoney, AidMoneyFields, InvoiceSlot, BensSlot +1
- UpdateUi.kt (175): Sprout, rememberInstall, UpdateBar, UpdateSheet, NotesList, WhatsNew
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
- extraction.xml (6)
- file_paths.xml (3)
- locales.xml (3)
- network.xml (3)
### android/app/src/sharedTest/java/org/ghiras/app/
- AdminTest.kt (94): AdminTest
- AnalyticsTest.kt (58): AnalyticsTest
- ContractTest.kt (52): ContractTest
- FakeCloud.kt (58): MemSecrets, FakeCloud
- FinanceTest.kt (64): FinanceTest
- ImportTest.kt (70): ImportTest
- LedgerTest.kt (49): LedgerTest
- OrphansTest.kt (50): OrphansTest
- RepoTest.kt (61): RepoTest
- SyncTest.kt (72): SyncTest
- TeamTest.kt (53): TeamTest
- TestEnv.kt (9): TestEnv
### android/app/src/test/java/org/ghiras/app/
- InteropTest.kt (52): InteropTest
- NewScreensTest.kt (130): NewScreensTest
- ScreenshotTest.kt (109): ScreenshotTest, ScreenshotTallTest
- ShellTest.kt (58): LockPolicyTest, IncomingTest, MainActivityTest
### android/ci/
- device.sh (42)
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
- sync.e2e.mjs (49): device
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
- native-parity.md (75)
- repo-map.md (97)
### tools/
- repomap.py (151): files, symbols, build, main
<!-- repomap:auto:end -->
