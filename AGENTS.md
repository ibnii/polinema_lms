# AGENTS.md

## Project Overview
**PolinemaLMS Android** adalah klien LMS mobile native (Material 3 — *Aplikasi Hangat*, lihat `DESIGN.md`) untuk mahasiswa Politeknik Negeri Malang. Aplikasi berjalan **100% langsung di perangkat Android tanpa server perantara**, melakukan autentikasi awal via **SiAkad** (`siakad.polinema.ac.id`), *auto-refresh* sesi ke **SPADA** (`slc.polinema.ac.id/spada/`) dan **Moodle 3.x** (`lmsslc.polinema.ac.id`), menyimpan cache offline di **Room DB**, serta mengirim notifikasi lokal untuk tugas baru dan pengingat deadline via **WorkManager**.

Referensi kontrak & logika scraping web: `/Users/ibennn/Developer/Project/PolinemaLMS`.

## Tech Stack & Dependencies
- **Language & UI:** Kotlin, Jetpack Compose, Material 3 (Light & Dark themes), Navigation Compose
- **Persistence & Security:** Room DB (KSP), `EncryptedSharedPreferences` (`security-crypto`, zero password storage)
- **Networking & Scraping:** OkHttp (`PersistentCookieJar` terisolasi allowlist `*.polinema.ac.id`), Jsoup, Kotlinx Serialization
- **Background & Notifications:** Android WorkManager (`PeriodicWorkRequest` 15 menit + `OneTimeWorkRequest` deadline reminders)
- **Testing:** JUnit4, Robolectric, Room Testing, WorkManager Testing, OkHttp MockWebServer, Coroutines Test

## Key Files & Directory Architecture
```text
polinema_lms/
├── AGENTS.md                        # Peta arsitektur proyek (wajib sinkron)
├── ClaudeToDoList.md                # Daftar logika kompleks untuk pemolesan Claude deepthink
├── PRODUCT.md                       # Konteks produk (Impeccable)
├── docs/superpowers/                # Spec desain & rencana implementasi
└── app/src/main/java/id/polinema/lms/
    ├── core/
    │   ├── model/                   # Kontrak domain Kotlin (UserProfile, TaskItem, Course*, Assignment*, Grade*, Chat*)
    │   ├── domain/                  # DateUtils, CourseFilter, TaskSyncEngine (paralel-batch), AdaptiveConcurrencyLimiter, TaskReconciler
    │   ├── security/                # SecureSessionStore (EncryptedSharedPreferences)
    │   ├── network/                 # PolinemaHttpClient, PersistentCookieJar, SessionCoordinator, IntermediateAwareTrustManager, TransientRetryInterceptor, SoftRedirect
    │   ├── scraper/                 # SiakadScraper, SpadaScraper, Moodle*Scraper, DraftFilePlanner, MoodleRichText
    │   ├── database/                # AppDatabase, Entities, DAOs
    │   ├── notification/            # NotificationHelper, NewTaskWorker, DeadlineReminderScheduler, ExactAlarmScheduler, receivers, SyncBackoffPolicy, OemBatteryGuide
    │   ├── update/                  # AppUpdater (GitHub Releases + verifikasi SHA-256), UpdateCheckWorker (cek ±6 jam)
    │   ├── viewer/                  # HtmlBlockParser, XlsxReader, PdfDocumentHolder, AuthenticatedImageLoader
    │   └── ui/                      # Tema Aplikasi Hangat (Color, Type/Nunito, Theme/motion) & komponen bersama (WarmCard, TaskCard/NextUpCard, RichHtmlView, DataGrid, SharedTransitions)
    └── feature/
        ├── auth/                    # LoginScreen & LoginViewModel
        ├── dashboard/               # DashboardScreen (Minggu N/16, KPI, prioritas)
        ├── tasks/                   # TasksScreen (filter, search, verifikasi Moodle)
        ├── courses/                 # CoursesScreen & CourseDetailScreen (16 minggu, materi FileProvider)
        ├── assignment/              # AssignmentDetailScreen (deadline top, Online Text & Upload File, Draft vs Final)
        ├── grades/                  # GradesScreen (Overview & per MK)
        ├── chat/                    # ChatListScreen & ChatThreadScreen
        ├── viewer/                  # FileViewerScreen (PDF, .xlsx, gambar in-app)
        ├── more/                    # MoreMenuScreen
        ├── settings/                # SettingsScreen (pengingat kustom ≤10, minggu aktif, baterai, tema, pembaruan, Logout)
        └── update/                  # UpdateScreen (cek, unduh, pasang APK rilis terbaru)
```

## Commands
Gunakan JDK 17+ dari Android Studio JBR (karena system default bisa JDK 27):
- **Run all unit tests:** `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest`
- **Compile Kotlin:** `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew compileDebugKotlin`
- **Build Debug APK:** `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew assembleDebug`

## Gotchas & Hard Constraints
1. **Zero Password Storage:** Password SiAkad hanya dipakai sekali saat login awal (`SiakadScraper.authenticate`), tidak pernah disimpan di Room DB, `EncryptedSharedPreferences`, atau log.
2. **Strict Host Allowlist & TLS On:** Cookie sesi hanya dikirim ke `siakad.polinema.ac.id`, `slc.polinema.ac.id`, `lmsslc.polinema.ac.id`. Satu-satunya jaringan lain adalah pembaruan aplikasi (`core/update`): permintaan publik tanpa cookie ke host GitHub (`api.github.com`, `github.com`, CDN aset rilis) lewat klien OkHttp terpisah, dan APK wajib cocok dengan `SHA256SUMS.txt` rilis sebelum dipasang. Verifikasi TLS selalu aktif; `res/raw/polinema_intermediates.pem` hanya membantu melengkapi rantai (bukan trust anchor) dan perlu diperbarui sebelum Nov 2027. Handshake SPADA selalu dimulai dari cookie SPADA/Moodle yang bersih (termasuk cookie domain-wide `.polinema.ac.id`).
3. **`ClaudeToDoList.md`:** Kelima area logika kompleks sudah dipoles; sisa batasan per area (yang perlu diverifikasi di perangkat/akun nyata) dicatat di sana.
4. **Draft vs Final Visual Contract:** Status `DRAFT` wajib tampil amber/peringatan dan **tidak** membatalkan pengingat deadline (WorkManager maupun alarm presisi); `SUBMITTED` tampil hijau.
5. **Exact alarm opsional:** Pakai `SCHEDULE_EXACT_ALARM` (diberikan pengguna), jangan `USE_EXACT_ALARM`. WorkManager tetap jadi cadangan; dedupe lewat `notification_logs`.
6. **Online Text lossless:** Bila teks tidak diubah, kirim `ParsedEditForm.rawOnlineTextHtml` apa adanya, jangan HTML hasil sanitasi.
7. **Git Safety:** Dilarang keras menjalankan `git add`, `git commit`, atau `git push` otomatis tanpa perintah eksplisit pengguna.
8. **Dunia visual "Aplikasi Hangat" (`DESIGN.md`):** dasar krem `#FBF7F2`/`#16120E`, kartu 24dp tanpa garis tepi dengan `warmShadow`, biru `#3D5AFE` hanya untuk elemen yang bisa ditekan, warna MK hanya di titik/monogram, font Nunito (`res/font/nunito.ttf`, OFL). Hormati `LocalReducedMotion` untuk setiap animasi baru, pakai `rememberHaptics()` untuk umpan balik, dan jangan tambah label kicker di atas judul.
