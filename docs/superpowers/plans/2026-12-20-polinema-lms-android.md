# PolinemaLMS Android Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Membangun aplikasi native Android `PolinemaLMS` (*Polytechnic Jobsheet Ledger*) dengan 1x login SiAkad, cache offline Room DB, notifikasi tugas baru & pengingat deadline via WorkManager tanpa server, pengumpulan tugas native Moodle, serta redesign mobile Material 3 lengkap.

**Architecture:** Aplikasi Android modular berbasis Kotlin + Jetpack Compose (Material 3) mengikuti Clean Architecture per fitur (`core/{model,security,network,scraper,database,domain,notification,ui}` dan `feature/{auth,dashboard,tasks,courses,assignment,grades,chat,settings}`). Seluruh komunikasi ke SiAkad, SPADA, dan Moodle berjalan langsung dari perangkat via `OkHttp` + `Jsoup` dengan sesi 1x login terenkripsi, sedangkan Room DB menjadi *single source of truth* untuk UI offline-first dan diffing notifikasi latar belakang.

**Tech Stack:** Kotlin, Jetpack Compose, Material 3, Room DB (KSP), WorkManager, OkHttp (`MockWebServer` untuk test), Jsoup, `androidx.security:security-crypto` (`EncryptedSharedPreferences`), Kotlinx Serialization, Coroutines, JUnit4 + Robolectric/Truth. Target SDK: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`.

**Spec:** [docs/superpowers/specs/2026-12-20-polinema-lms-android-design.md](../specs/2026-12-20-polinema-lms-android-design.md)

## Global Constraints

- **Zero Password Storage:** Password SiAkad hanya dipakai sekali pada `SiakadScraper.authenticate()`, tidak pernah disimpan di Room DB, `EncryptedSharedPreferences`, atau log.
- **Allowlist & Strict TLS:** `PolinemaHttpClient` hanya mengirim cookie sesi ke `siakad.polinema.ac.id`, `slc.polinema.ac.id`, `lmsslc.polinema.ac.id`; verifikasi TLS selalu aktif.
- **Zero-Server Notifications:** Deteksi tugas baru memakai `WorkManager` `PeriodicWorkRequest` (15 menit, `NetworkType.CONNECTED`); pengingat deadline memakai `WorkManager` `OneTimeWorkRequest` (tanpa izin khusus `SCHEDULE_EXACT_ALARM` pada Baseline).
- **UI & Aksesibilitas:** Skema visual `Polytechnic Jobsheet Ledger` (`Light` `#F6F7F9`/`#FFFFFF`/`#1D4ED8` & `Dark` `#0B0E14`/`#141923`/`#60A5FA`), target sentuh minimal `48dp`, `sp` font scaling, `tnum` tabular numerals, jam cutoff eksplisit (`23:59 WIB`), presisi menit `< 1 jam`, serta pemisahan warna tegas **Draft (amber)** vs **Submitted (hijau)**.
- **Modularitas & Dokumentasi:** Maksimal ~250–300 baris per file (SRP); jaga `AGENTS.md` dan `ClaudeToDoList.md` tetap sinkron.
- **Git Safety:** Dilarang menjalankan `git add`, `git commit`, atau `git push` otomatis; biarkan perubahan di working tree untuk review pengguna.

## Review Focus

1. **First-login notification flood:** Login pertama tidak boleh memicu ratusan notifikasi tugas lama sebagai "Tugas Baru" → diuji pada `TaskSyncEngineTest` (`initial_tasks_seeded == false` suppresses notifications).
2. **Parallel-class & restriction noise:** Tugas kelas lain (`isWrongClass` atau Moodle `"You belong to..."`) tidak boleh memicu notifikasi atau tampil di daftar prioritas default → diuji pada `SpadaScraperTest` dan `MoodleAssignStatusScraperTest`.
3. **DRAFT disguised as SUBMITTED:** Status `DRAFT` di SPADA/Moodle harus tetap berstatus `DRAFT` (amber) dan **tidak** membatalkan pengingat deadline → diuji pada `MoodleAssignStatusScraperTest` dan `TaskSyncEngineTest`.
4. **Sub-hour deadline honesty:** Sisa waktu di bawah 1 jam (`23:55` menuju `23:59 WIB`) wajib tampil dalam menit (`4 mnt lagi`), tidak pernah dibulatkan menjadi `"1 jam lagi"` → diuji pada `DateUtilsTest`.
5. **Destructive validation order & draft preservation:** `MoodleSubmitScraper` wajib memvalidasi `maxBytes`/`maxFiles` sebelum menghapus file draft di Moodle, dan `ChatViewModel` wajib mempertahankan teks draft jika pengiriman gagal → diuji pada `MoodleSubmitScraperTest` dan `ChatViewModelTest`.

---

### Task 1: Project Scaffolding, Gradle Wrapper, `AGENTS.md` & `ClaudeToDoList.md`

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/file_paths.xml`, `app/src/main/res/values/strings.xml`
- Create: `AGENTS.md`, `ClaudeToDoList.md`
- Modify: `.gitignore`

**Interfaces:**
- Produces: Modul `:app` Android dengan package `id.polinema.lms`, `FileProvider` authority `${applicationId}.fileprovider`, izin `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`, dan task test unit `./gradlew testDebugUnitTest`.

- [ ] **Step 1: Siapkan `.gitignore`, `gradle/libs.versions.toml`, dan Gradle wrapper**
  Tambahkan aturan standar Android + `.superpowers/` + `.impeccable/` ke `.gitignore`. Buat version catalog `gradle/libs.versions.toml` (AGP 8.7.x/8.9.x kompatibel `compileSdk = 36`, Kotlin 2.1.x, Compose BOM, Room + KSP, WorkManager, OkHttp + MockWebServer, Jsoup, Security Crypto, Kotlinx Serialization, Coroutines, JUnit4, Robolectric) dan siapkan Gradle wrapper (`8.11.1` atau versi yang kompatibel dengan JBR Android Studio).

- [ ] **Step 2: Buat `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, dan `app/build.gradle.kts`**
  Konfigurasikan `applicationId = "id.polinema.lms"`, `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, Compose enabled, KSP Room schema directory (`$projectDir/schemas`), `testOptions.unitTests.isIncludeAndroidResources = true`.

- [ ] **Step 3: Buat `AndroidManifest.xml`, `file_paths.xml`, dan `strings.xml`**
  Daftarkan `PolinemaLmsApp` (`Application`), `MainActivity` (`windowSoftInputMode="adjustResize"`, deep link `polinema://assign/{cmid}`), izin `INTERNET`, `ACCESS_NETWORK_STATE`, `POST_NOTIFICATIONS`, serta `<provider>` `androidx.core.content.FileProvider` pointing ke `@xml/file_paths` (`cache-path` untuk materi yang diunduh).

- [ ] **Step 4: Buat `AGENTS.md` dan `ClaudeToDoList.md` awal**
  `AGENTS.md` merangkum stack Android, arsitektur direktori, perintah Gradle (dengan `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"`), dan gotchas; `ClaudeToDoList.md` mencatat daftar awal bagian kompleks (Parallel Task Verification Engine, Edge Cases Pengumpulan Moodle Lanjutan, Ketahanan TLS/CA Kampus, Exact Alarm & OEM Doze, In-App File/HTML Viewer).

- [ ] **Step 5: Verifikasi build kosong**
  Jalankan: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew tasks --all`
  Expected: `BUILD SUCCESSFUL` tanpa error konfigurasi Gradle/SDK.

---

### Task 2: Domain Models, Indonesian WIB Date/Countdown Engine & Class Filter

**Files:**
- Create: `app/src/main/java/id/polinema/lms/core/model/LmsModels.kt`
- Create: `app/src/main/java/id/polinema/lms/core/domain/DateUtils.kt`
- Create: `app/src/main/java/id/polinema/lms/core/domain/CourseFilter.kt`
- Test: `app/src/test/java/id/polinema/lms/core/domain/DateUtilsTest.kt`
- Test: `app/src/test/java/id/polinema/lms/core/domain/CourseFilterTest.kt`

**Interfaces:**
- Produces:
  - `UserProfile(nim, email, name, prodi, classCode)`
  - `TaskStatus { PENDING, DRAFT, SUBMITTED }`
  - `TaskItem`, `CourseSummary`, `CourseDetail`, `CourseMeeting`, `CourseActivity`, `ActivityType`, `AssignmentDetail`, `AssignmentFile`, `AssignmentEditConfig`, `AssignmentComment`, `CourseGradeReport`, `OverviewGradeRow`, `GradeItem`, `ChatConversation`, `ChatMessage`, `ChatMember`
  - `DateUtils.parseIndonesianDateEpochMs(raw: String): Long?`
  - `DateUtils.formatCountdownLabel(deadlineEpochMs: Long, nowMs: Long): CountdownDisplay` (berisi label seperti `"4 mnt lagi"`, `"3 jam 15 mnt"`, `"Terlewat 12 mnt"`, cutoff `"23:59 WIB"`, dan tingkat urgensi `CRITICAL | WARNING | NORMAL | OVERDUE`)
  - `DateUtils.inferCurrentWeek(meetingTitles: List<String>): Int` (clamp `1..16`, fallback `1`)
  - `CourseFilter.cleanCourseName(raw: String): String`, `detectStudentClass(...)`, `extractCoreClass(...)`, `isClassAllowed(restrictionText: String, userClass: String?, isBlocked: Boolean): Boolean`, `isTaskWrongClass(title: String, meeting: String, userClass: String?): Boolean`

- [ ] **Step 1: Tulis failing unit tests di `DateUtilsTest.kt` dan `CourseFilterTest.kt`**
  ```kotlin
  @Test fun subHourCountdownUsesMinutePrecision() {
      val deadline = DateUtils.parseIndonesianDateEpochMs("20 Desember 2026 23:59")!!
      val now = deadline - (4 * 60_000L)
      val display = DateUtils.formatCountdownLabel(deadline, now)
      assertEquals("4 mnt lagi", display.relativeLabel)
      assertEquals("23:59 WIB", display.clockLabel)
      assertEquals(UrgencyLevel.CRITICAL, display.urgency)
  }
  @Test fun detectsWrongClassAndIgnores3dToken() {
      assertTrue(CourseFilter.isTaskWrongClass("Jobsheet 5 - TI 2A", "Pertemuan 5", "TI 2G"))
      assertFalse(CourseFilter.isTaskWrongClass("Animasi 3D Dasar", "Pertemuan 5", "TI 2G"))
  }
  ```

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.domain.*"`
  Expected: FAIL (class/symbol not found).

- [ ] **Step 3: Implementasikan `LmsModels.kt`, `DateUtils.kt`, dan `CourseFilter.kt`**
  Porting akurat aturan bulan Indonesia/Inggris, zona `Asia/Jakarta` (`UTC+07:00`), validasi tanggal kalender agar `31 Februari` ditolak (`null`), regex kelas `[1-4][A-I]` dengan ignore-set `2D/3D/4D/4G/5G/1X..4X`, dan ekstraksi minggu 1–16.

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.domain.*"`
  Expected: PASS.

---

### Task 3: Secure 1x-Login Storage & Allowlisted HTTP Client

**Files:**
- Create: `app/src/main/java/id/polinema/lms/core/security/SecureSessionStore.kt`
- Create: `app/src/main/java/id/polinema/lms/core/network/PersistentCookieJar.kt`
- Create: `app/src/main/java/id/polinema/lms/core/network/PolinemaHttpClient.kt`
- Test: `app/src/test/java/id/polinema/lms/core/network/PolinemaHttpClientTest.kt`
- Test: `app/src/test/java/id/polinema/lms/core/security/SecureSessionStoreTest.kt`

**Interfaces:**
- Consumes: `UserProfile` (`LmsModels.kt`)
- Produces:
  - `SessionCredentials(user: UserProfile, spadaCookie: String, moodleSession: String, lastAuthEpochMs: Long)`
  - `SecureSessionStore`: `save(creds: SessionCredentials)`, `load(): SessionCredentials?`, `clear()`, `getReminderThresholds(): Set<Int>`, `setReminderThresholds(hours: Set<Int>)`, `getThemeMode(): ThemeMode`, `setThemeMode(mode: ThemeMode)` (dibungkus interface `SessionStore` agar mudah di-fake di test)
  - `PolinemaHttpClient`: `get(url, headers)`, `postForm(url, formBody, headers)`, `postMultipart(url, parts, headers)`, `downloadToFile(url, targetFile)`, `exportCookiesForHost(host)`, `seedCookies(spadaCookie, moodleSession)`

- [ ] **Step 1: Tulis failing unit tests di `PolinemaHttpClientTest.kt` dan `SecureSessionStoreTest.kt`**
  ```kotlin
  @Test fun neverLeaksCookiesOutsideAllowlistedPolinemaHosts() {
      // Seed MoodleSession on lmsslc.polinema.ac.id, request MockWebServer on evil.example.com
      // Assert Cookie header is absent on non-allowlisted host
  }
  @Test fun sessionStorePersistsProfileWithoutPasswordField() {
      // Verify SessionCredentials JSON serialization omits any password property
  }
  ```

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.network.*" --tests "id.polinema.lms.core.security.*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan `SecureSessionStore.kt`, `PersistentCookieJar.kt`, dan `PolinemaHttpClient.kt`**
  `SecureSessionStore` memakai `EncryptedSharedPreferences` (AES256-GCM via `MasterKey`). `PersistentCookieJar` mem-scope cookie per host allowlist (`siakad.polinema.ac.id`, `slc.polinema.ac.id`, `lmsslc.polinema.ac.id`) dan mendukung redirect manual saat diperlukan probe SSO. `PolinemaHttpClient` memakai `OkHttpClient` standar dengan TLS strict ON dan timeout terkonfigurasi (`15s` read/connect, `30s` upload).

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.network.*" --tests "id.polinema.lms.core.security.*"`
  Expected: PASS.

---

### Task 4: SiAkad, SPADA & Session Auto-Refresh Scrapers

**Files:**
- Create: `app/src/main/java/id/polinema/lms/core/scraper/ScraperParseException.kt`
- Create: `app/src/main/java/id/polinema/lms/core/scraper/SiakadScraper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/scraper/SpadaScraper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/network/SessionCoordinator.kt`
- Test: `app/src/test/java/id/polinema/lms/core/scraper/SiakadScraperTest.kt`
- Test: `app/src/test/java/id/polinema/lms/core/scraper/SpadaScraperTest.kt`
- Test: `app/src/test/java/id/polinema/lms/core/network/SessionCoordinatorTest.kt`

**Interfaces:**
- Consumes: `PolinemaHttpClient`, `SessionStore`, `DateUtils`, `CourseFilter`
- Produces:
  - `SiakadScraper.authenticate(nim: String, password: String): SiakadAuthResult` (`Success(profile)` / `InvalidCredentials(msg)` / `NetworkError(msg)`) dan `parseBeranda(html: String, nim: String): UserProfile`
  - `SpadaScraper.establishSpadaAndMoodleSession(profile: UserProfile): EstablishedCookies`, `fetchCourses(): List<CourseSummary>`, `fetchTaskTree(userClassHint: String?): TaskTreeResult`, `resolveSsoUrl(moodleTargetUrl: String): String`
  - `SessionCoordinator.login(nim: String, password: String): Result<UserProfile>`, `withValidMoodleSession(block: suspend () -> T): T` (auto-refresh diam-diam 1x jika respon menandakan sesi login expired), `logout()`

- [ ] **Step 1: Tulis failing tests di `SiakadScraperTest.kt`, `SpadaScraperTest.kt`, dan `SessionCoordinatorTest.kt`**
  Uji parsing `/beranda` (strip trailing `(NIM)` dari nama), parsing `?get_tree_ugas=1` (termasuk decode `jawaban` JSON status `DRAFT`/`SUBMITTED` & class filter), dan uji `SessionCoordinator` me-refresh SPADA+Moodle 1x otomatis memakai `UserProfile` tersimpan ketika Moodle me-redirect ke halaman login.

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.scraper.Siakad*" --tests "id.polinema.lms.core.scraper.Spada*" --tests "id.polinema.lms.core.network.SessionCoordinator*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan `ScraperParseException.kt`, `SiakadScraper.kt`, `SpadaScraper.kt`, dan `SessionCoordinator.kt`**
  Pastikan parser gagal secara eksplisit (`ScraperParseException`) jika struktur JSON/HTML tidak dikenali, dan gunakan `Mutex` pada `SessionCoordinator` agar dua coroutine paralel tidak memicu refresh SPADA ganda bersamaan.

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.scraper.Siakad*" --tests "id.polinema.lms.core.scraper.Spada*" --tests "id.polinema.lms.core.network.SessionCoordinator*"`
  Expected: PASS.

---

### Task 5: Room Database Schema, Entities & DAOs

**Files:**
- Create: `app/src/main/java/id/polinema/lms/core/database/Entities.kt`
- Create: `app/src/main/java/id/polinema/lms/core/database/Daos.kt`
- Create: `app/src/main/java/id/polinema/lms/core/database/AppDatabase.kt`
- Test: `app/src/test/java/id/polinema/lms/core/database/AppDatabaseTest.kt`

**Interfaces:**
- Consumes: `LmsModels.kt`
- Produces:
  - `CourseEntity`, `TaskEntity`, `MeetingEntity`, `NotificationLogEntity`, `SyncMetaEntity`
  - `CourseDao`: `observeCourses()`, `upsertCourses(...)`, `setPinned(courseId, pinned)`
  - `TaskDao`: `observeTasks()`, `getAllOnce()`, `upsertTasks(...)`, `updateVerification(cmid, status, submissionInfo, isWrongClass, verified)`, `clearAll()`
  - `MeetingDao`: `observeMeetingsForCourse(courseId)`, `replaceCourseMeetings(courseId, meetings)`
  - `NotificationLogDao`: `hasSent(key): Boolean`, `markSent(log)`, `deleteByPrefix(prefix)`
  - `SyncMetaDao`: `getValue(key): String?`, `observeValue(key): Flow<String?>`, `putValue(key, value)`

- [ ] **Step 1: Tulis failing tests di `AppDatabaseTest.kt`**
  Pakai Robolectric + `Room.inMemoryDatabaseBuilder` untuk menguji insert/upsert `TaskEntity` menjaga `firstSeenAt` tetap utuh saat sinkronisasi ulang, toggle `isPinned` pada `CourseEntity`, serta `NotificationLogDao.hasSent(...)`.

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.database.*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan `Entities.kt`, `Daos.kt`, dan `AppDatabase.kt`**
  Gunakan transaksi atomik di `TaskDao` agar update status verifikasi tidak menghilangkan `firstSeenAt` dan bersihkan seluruh tabel pada saat Logout.

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.database.*"`
  Expected: PASS.

---

### Task 6: Moodle Scrapers (Courses, Assign Status, Assign Detail, Native Submit, Grades, Chat)

**Files:**
- Create: `app/src/main/java/id/polinema/lms/core/scraper/MoodleCourseScraper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/scraper/MoodleAssignStatusScraper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/scraper/MoodleAssignScraper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/scraper/MoodleSubmitScraper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/scraper/MoodleGradesScraper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/scraper/MoodleChatScraper.kt`
- Test: `app/src/test/java/id/polinema/lms/core/scraper/MoodleAssignStatusScraperTest.kt`
- Test: `app/src/test/java/id/polinema/lms/core/scraper/MoodleSubmitScraperTest.kt`
- Test: `app/src/test/java/id/polinema/lms/core/scraper/MoodleCourseAndGradesTest.kt`

**Interfaces:**
- Consumes: `SessionCoordinator`, `PolinemaHttpClient`, `CourseFilter`, `LmsModels.kt`
- Produces:
  - `MoodleCourseScraper`: `fetchCourseDetail(courseId)`, `fetchFolderModule(cmid)`, `fetchPageModule(cmid)`
  - `MoodleAssignStatusScraper`: `verifyTaskStatus(cmid, userClass)` -> `VerifiedTaskStatus(status, submissionInfo, isWrongClass)`
  - `MoodleAssignScraper`: `fetchAssignmentDetail(cmid): AssignmentDetail`, `parseEditSubmissionForm(html): ParsedEditForm`
  - `MoodleSubmitScraper`: `saveSubmission(cmid, onlineTextPlain, filesToUpload, removeFileNames): AssignmentDetail`, `submitFinal(cmid, acceptStatement: Boolean): SubmitFinalResult` (`Success(detail)` / `StatementRequired(statementText)`)
  - `MoodleGradesScraper`: `fetchOverviewGrades(): List<OverviewGradeRow>`, `fetchCourseGrades(courseId): CourseGradeReport`
  - `MoodleChatScraper`: `fetchConversations(): List<ChatConversation>`, `fetchMessages(convId): List<ChatMessage>`, `sendMessage(convId, text)`, `markAsRead(convId)`

- [ ] **Step 1: Tulis failing tests untuk Moodle scrapers**
  - `MoodleAssignStatusScraperTest`: membedakan `submissionstatusdraft` (`DRAFT`) vs `submissionstatussubmitted` (`SUBMITTED`) dan mengekstrak `"You belong to TI-2A"` -> `isWrongClass = true` untuk user `TI-2G`.
  - `MoodleSubmitScraperTest` (`MockWebServer`): memastikan jika file melebihi `maxBytes` atau `maxFiles`, `MoodleSubmitScraper` langsung melempar exception **tanpa** mengirim request hapus file draft ke Moodle (`deleteDraftFile`), serta mendeteksi `StatementRequired` saat form konfirmasi final meminta checkbox `submissionstatement`.
  - `MoodleCourseAndGradesTest`: parsing tabel nilai Moodle (`table.user-grade`) termasuk koma desimal Indonesia & daftar pertemuan/aktivitas.

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.scraper.Moodle*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan ke-6 Moodle scraper**
  Porting akurat dari `PolinemaLMS/src/lib/scrapers/moodle-*.ts`. Untuk `MoodleSubmitScraper` di Baseline, konversi teks polos editor menjadi paragraf HTML bersih (`<p>...</p>`) saat mengirim `onlinetext_editor[text]`, `format=1`. Catat peningkatan lanjutan (rich-text HTML bidirectional, group submission edge-case, concurrent upload retry) ke `ClaudeToDoList.md`.

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.scraper.Moodle*"`
  Expected: PASS.

---

### Task 7: Task Sync Engine, WorkManager New-Task Detector & Deadline Reminder Scheduler

**Files:**
- Create: `app/src/main/java/id/polinema/lms/core/domain/TaskSyncEngine.kt`
- Create: `app/src/main/java/id/polinema/lms/core/notification/NotificationHelper.kt`
- Create: `app/src/main/java/id/polinema/lms/core/notification/NewTaskWorker.kt`
- Create: `app/src/main/java/id/polinema/lms/core/notification/DeadlineAlarmWorker.kt`
- Create: `app/src/main/java/id/polinema/lms/core/notification/DeadlineReminderScheduler.kt`
- Test: `app/src/test/java/id/polinema/lms/core/domain/TaskSyncEngineTest.kt`
- Test: `app/src/test/java/id/polinema/lms/core/notification/DeadlineReminderSchedulerTest.kt`

**Interfaces:**
- Consumes: `SpadaScraper`, `MoodleAssignStatusScraper`, `TaskDao`, `NotificationLogDao`, `SyncMetaDao`, `SessionStore`
- Produces:
  - `TaskSyncEngine.syncTasks(verifyTopSequential: Int = 10): SyncSummary` (`totalTasks`, `newTasks: List<TaskEntity>`, `verifiedCount`, `syncedAtMs`)
  - `NotificationHelper`: `ensureChannels()`, `notifyNewTasks(tasks)`, `notifyDeadline(task, hoursLeft)` dengan `PendingIntent` deep link `polinema://assign/{cmid}`
  - `DeadlineReminderScheduler`: `rescheduleAll(tasks, thresholdsHours, nowMs)` & `cancelForTask(cmid)`
  - `NewTaskWorker` (periodic 15 menit) & `DeadlineAlarmWorker` (dicek ulang status di Room DB sebelum tampil!)

- [ ] **Step 1: Tulis failing tests di `TaskSyncEngineTest.kt` dan `DeadlineReminderSchedulerTest.kt`**
  - Saat `initial_tasks_seeded` belum `true`, `syncTasks()` menyimpan tugas ke Room DB tapi `newTasks` kosong (tidak memicu notifikasi banjir).
  - Pada sync berikutnya, tugas baru `PENDING` yang lolos verifikasi sekuensial masuk `newTasks` dan hanya ternotifikasi sekali (`NotificationLogDao`).
  - Tugas `DRAFT` tetap dipertahankan jadwal deadline-nya; tugas yang berubah menjadi `SUBMITTED` membatalkan jadwal pengingatnya.

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.domain.TaskSyncEngineTest" --tests "id.polinema.lms.core.notification.*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan `TaskSyncEngine`, `NotificationHelper`, `NewTaskWorker`, `DeadlineAlarmWorker`, dan `DeadlineReminderScheduler`**
  Implementasikan verifikasi **sekuensial** untuk hingga `N` (default 10) tugas `PENDING`/`DRAFT` terdekat di Baseline, catat optimasi paralel-batch di `ClaudeToDoList.md`. Pastikan `DeadlineAlarmWorker` mengecek Room DB + `NotificationLogDao` tepat sebelum menembakkan notifikasi.

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.core.domain.TaskSyncEngineTest" --tests "id.polinema.lms.core.notification.*"`
  Expected: PASS.

---

### Task 8: Material 3 Theme (`Polytechnic Jobsheet Ledger`), Komponen Bersama & Navigation Shell

**Files:**
- Create: `app/src/main/java/id/polinema/lms/core/ui/theme/Color.kt`
- Create: `app/src/main/java/id/polinema/lms/core/ui/theme/Type.kt`
- Create: `app/src/main/java/id/polinema/lms/core/ui/theme/Theme.kt`
- Create: `app/src/main/java/id/polinema/lms/core/ui/components/SemesterRibbon.kt`
- Create: `app/src/main/java/id/polinema/lms/core/ui/components/StatusPill.kt`
- Create: `app/src/main/java/id/polinema/lms/core/ui/components/TaskLedgerCard.kt`
- Create: `app/src/main/java/id/polinema/lms/PolinemaLmsApp.kt`
- Create: `app/src/main/java/id/polinema/lms/AppContainer.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/navigation/PolinemaNavHost.kt`
- Create: `app/src/main/java/id/polinema/lms/MainActivity.kt`

**Interfaces:**
- Consumes: `LmsModels.kt`, `DateUtils`, `SecureSessionStore`, `AppDatabase`, `TaskSyncEngine`
- Produces: `PolinemaLmsTheme(themeMode)`, `PolinemaColorTokens` (`draftAmber`, `submittedGreen`, `urgentRed`, `surfaceSubtle`, `hairline`), `SemesterRibbon(currentWeek, totalWeeks = 16)`, `StatusPill(status, urgency)`, `TaskLedgerCard(task, onClick)`, `PolinemaNavHost` (4 tab bottom `NavigationBar`: `Beranda`, `Tugas`, `Matkul`, `Lainnya`, plus deep-link ke `AssignmentDetail`).

- [ ] **Step 1: Implementasikan `Color.kt`, `Type.kt`, `Theme.kt`**
  Terapkan palet persis dari `.impeccable/surfaces/dashboard.md` untuk Light (`#F6F7F9`, `#FFFFFF`, `#1D4ED8`) & Dark (`#0B0E14`, `#141923`, `#60A5FA` dengan `onPrimary = #0B1120` untuk kontras ≥ 4.5:1), lengkap dengan `enableEdgeToEdge()`, `sp` scale, dan `fontFeatureSettings = "tnum"`.

- [ ] **Step 2: Implementasikan `SemesterRibbon.kt`, `StatusPill.kt`, dan `TaskLedgerCard.kt`**
  Pastikan target sentuh minimum `48.dp`, `StatusPill` membedakan tegas Draft (amber) vs Terkirim (hijau), dan `TaskLedgerCard` selalu menampilkan jam cutoff eksplisit (`23:59 WIB`) dan presisi menit `< 1 jam`.

- [ ] **Step 3: Implementasikan `AppContainer.kt`, `PolinemaLmsApp.kt`, `PolinemaNavHost.kt`, dan `MainActivity.kt`**
  Inisialisasi `NotificationHelper.ensureChannels()` saat aplikasi start, jadwalkan `NewTaskWorker` jika user sudah login, tangani `Intent` deep link dari notifikasi (`polinema://assign/{cmid}`), dan hormati predictive back gesture Android.

- [ ] **Step 4: Verifikasi kompilasi Debug APK & unit test UI**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew compileDebugKotlin`
  Expected: `BUILD SUCCESSFUL`.

---

### Task 9: Layar Login, Beranda (Dashboard) & Daftar Tugas

**Files:**
- Create: `app/src/main/java/id/polinema/lms/feature/auth/LoginViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/auth/LoginScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/dashboard/DashboardViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/dashboard/DashboardScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/tasks/TasksViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/tasks/TasksScreen.kt`
- Test: `app/src/test/java/id/polinema/lms/feature/dashboard/DashboardViewModelTest.kt`
- Test: `app/src/test/java/id/polinema/lms/feature/tasks/TasksViewModelTest.kt`

**Interfaces:**
- Consumes: `SessionCoordinator`, `TaskSyncEngine`, `TaskDao`, `CourseDao`, `SyncMetaDao`, `DeadlineReminderScheduler`
- Produces: `LoginScreen` (NIM + Password SiAkad, pesan privasi 1x login, trigger `POST_NOTIFICATIONS` permission setelah login sukses), `DashboardScreen` (`Minggu N/16`, KPI `Deadline Hari Ini` termasuk overdue & `Tugas Baru`, daftar tugas prioritas, timestamp *Sinkron X mnt lalu*), `TasksScreen` (chip filter `Semua`, `Belum`, `Draft`, `Hari Ini`, `Selesai`, search bar, toggle kelas lain dengan penjelasan, pull-to-refresh).

- [ ] **Step 1: Tulis failing ViewModel tests di `DashboardViewModelTest.kt` dan `TasksViewModelTest.kt`**
  Verifikasi KPI `Deadline Hari Ini` menghitung tugas overdue yang belum `SUBMITTED`, dan filter chip `Draft` hanya menampilkan tugas berstatus `DRAFT` (bukan `SUBMITTED`).

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.feature.dashboard.*" --tests "id.polinema.lms.feature.tasks.*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan `Login*`, `Dashboard*`, dan `Tasks*` screens + ViewModels**
  Sesuaikan tata letak Beranda dengan `pick-jobsheet-ledger.html` + konten di bawah lipatan (tugas terverifikasi / selesai), gunakan skeleton loading saat sync perdana, dan tampilkan banner error recovery jika offline.

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.feature.dashboard.*" --tests "id.polinema.lms.feature.tasks.*"`
  Expected: PASS.

---

### Task 10: Layar Mata Kuliah, Materi Pertemuan & Detail/Submit Tugas

**Files:**
- Create: `app/src/main/java/id/polinema/lms/feature/courses/CoursesViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/courses/CoursesScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/courses/CourseDetailScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/assignment/AssignmentViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/assignment/AssignmentDetailScreen.kt`
- Test: `app/src/test/java/id/polinema/lms/feature/assignment/AssignmentViewModelTest.kt`

**Interfaces:**
- Consumes: `SpadaScraper`, `MoodleCourseScraper`, `MoodleAssignScraper`, `MoodleSubmitScraper`, `PolinemaHttpClient`, `CourseDao`, `MeetingDao`, `TaskDao`
- Produces:
  - `CoursesScreen` (daftar mata kuliah + pin action langsung terlihat)
  - `CourseDetailScreen` (16-minggu accordion yang bisa *Collapse/Expand All*, filter *"Tugas saja"*, unduh file materi terautentikasi + `FileProvider` `ACTION_VIEW`, render `mod/page` & `mod/folder`, serta buka Moodle SSO untuk Quiz/UTS/UAS/Forum)
  - `AssignmentDetailScreen` (kartu **Deadline & Status di bagian paling atas**, instruksi + lampiran, Online Text editor tanpa tag HTML mentah, pemilih multi-file native validasi `maxBytes`/`maxFiles` + anti-duplikat, tombol terpisah **Simpan Draft** vs **Kirim Final** + dialog `submissionstatement`).

- [ ] **Step 1: Tulis failing test di `AssignmentViewModelTest.kt`**
  Verifikasi: (a) menolak submit kosong jika tidak ada file baru, tidak ada file lama tersisa, dan teks kosong; (b) menolak file duplikat; (c) memicu state dialog persetujuan `submissionstatement` ketika `submitFinal` mengembalikan `StatementRequired`.

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.feature.assignment.*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan `Courses*` dan `Assignment*` screens + ViewModels**
  Pastikan tidak ada duplikat nilai pada ringkasan nilai tugas, dan segera panggil `DeadlineReminderScheduler.cancelForTask(cmid)` + update `TaskDao` ketika `submitFinal` sukses.

- [ ] **Step 4: Jalankan test untuk verifikasi lulus**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.feature.assignment.*"`
  Expected: PASS.

---

### Task 11: Layar Nilai (Grades), Chat Moodle, Pengaturan, Sinkronisasi Dokumentasi & Verifikasi Akhir

**Files:**
- Create: `app/src/main/java/id/polinema/lms/feature/grades/GradesViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/grades/GradesScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/chat/ChatViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/chat/ChatListScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/chat/ChatThreadScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/settings/SettingsViewModel.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/settings/SettingsScreen.kt`
- Create: `app/src/main/java/id/polinema/lms/feature/more/MoreMenuScreen.kt`
- Modify: `AGENTS.md`, `ClaudeToDoList.md`
- Test: `app/src/test/java/id/polinema/lms/feature/chat/ChatViewModelTest.kt`
- Test: `app/src/test/java/id/polinema/lms/feature/settings/SettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `MoodleGradesScraper`, `MoodleChatScraper`, `SessionCoordinator`, `SecureSessionStore`, `AppDatabase`, `WorkManager`, `DeadlineReminderScheduler`
- Produces: `MoreMenuScreen` (tab `Lainnya`: akses Nilai, Chat Moodle, Pengaturan), `GradesScreen` (Overview semester aktif & detail per MK), `ChatListScreen` & `ChatThreadScreen` (mempertahankan teks draft saat kirim gagal), `SettingsScreen` (profil NIM/prodi/kelas, konfigurasi pengingat H-24j/H-6j/H-1j, override minggu kuliah manual, cek status background sync & panduan baterai, pilihan tema Terang/Gelap/Sistem, dan **Keluar** dengan dialog konfirmasi).

- [ ] **Step 1: Tulis failing tests di `ChatViewModelTest.kt` dan `SettingsViewModelTest.kt`**
  `ChatViewModelTest`: gagal kirim pesan mempertahankan teks di `draftInput` dan menampilkan banner retry. `SettingsViewModelTest`: aksi `confirmLogout()` membersihkan `SecureSessionStore`, membatalkan `WorkManager` tasks, dan mengosongkan Room DB.

- [ ] **Step 2: Jalankan test untuk verifikasi gagal**
  Run: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest --tests "id.polinema.lms.feature.chat.*" --tests "id.polinema.lms.feature.settings.*"`
  Expected: FAIL.

- [ ] **Step 3: Implementasikan `Grades*`, `Chat*`, `MoreMenuScreen`, dan `Settings*`**

- [ ] **Step 4: Perbarui `AGENTS.md` dan lengkapi `ClaudeToDoList.md`**
  Pastikan setiap file yang butuh pemolesan Claude deepthink tercatat dengan nama file eksak, penjelasan bottleneck/edge case saat ini, dan target perbaikan ideal.

- [ ] **Step 5: Verifikasi menyeluruh sebelum selesai**
  1. Run unit tests: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest` (Expected: semua unit test PASS).
  2. Build APK: `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew assembleDebug` (Expected: `BUILD SUCCESSFUL`).
  3. Jika emulator/perangkat terhubung (`adb devices`), install APK debug, capture screenshot Light, Dark (`adb shell cmd uimode night yes`), dan `font_scale 1.3`, lalu jalankan finish review terhadap `pick-jobsheet-ledger.html` dan tulis `DESIGN.md`.
