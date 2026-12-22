# AGENTS.md

## Project Overview
**PolinemaLMS Android** adalah klien LMS mobile native (Material 3 — *Aplikasi Hangat*, lihat `DESIGN.md`) untuk mahasiswa Politeknik Negeri Malang. Aplikasi berjalan **100% langsung di perangkat Android tanpa server perantara**, melakukan autentikasi awal via **SiAkad** (`siakad.polinema.ac.id`), *auto-refresh* sesi ke **SPADA** (`slc.polinema.ac.id/spada/`) dan **Moodle 3.x** (`lmsslc.polinema.ac.id`), menyimpan cache offline di **Room DB**, serta mengirim notifikasi lokal untuk tugas baru dan pengingat deadline via **WorkManager**.

Referensi kontrak & logika scraping web: `/Users/ibennn/Developer/Project/PolinemaLMS`.

## Tech Stack & Dependencies
- **Language & UI:** Kotlin, Jetpack Compose, Material 3 (tema Terang, Gelap & GitHub Dark), Navigation Compose
- **Persistence & Security:** Room DB (KSP), SharedPreferences terenkripsi AES-256-GCM dengan kunci Android Keystore (`KeystoreCipher`, zero password storage); `security-crypto` hanya untuk migrasi sekali dari `EncryptedSharedPreferences` lama
- **Networking & Scraping:** OkHttp (`CampusCookieJar` terisolasi allowlist `*.polinema.ac.id`), Jsoup, Kotlinx Serialization
- **Background & Notifications:** Android WorkManager (`PeriodicWorkRequest` cek tugas baru, default 15 menit, bisa diubah 15 menit–12 jam di Pengaturan lewat `SyncInterval` + `OneTimeWorkRequest` deadline reminders)
- **Testing:** JUnit4, Robolectric, Room Testing, WorkManager Testing, OkHttp MockWebServer, Coroutines Test

## Key Files & Directory Architecture
```text
polinema_lms/
├── AGENTS.md                        # Peta arsitektur proyek (wajib sinkron)
├── ClaudeToDoList.md                # Daftar logika kompleks untuk pemolesan Claude deepthink
├── PRODUCT.md                       # Konteks produk (Impeccable)
├── docs/superpowers/                # Spec desain & rencana implementasi
├── docs/RILIS.md                    # Cara membuat rilis (README khusus untuk pengguna)
└── app/src/main/java/id/polinema/lms/
    ├── core/
    │   ├── model/                   # Kontrak domain Kotlin (UserProfile, TaskItem, Course*, Assignment*, Grade*, Chat*)
    │   ├── domain/                  # DateUtils, AcademicCalendar (minggu 1–16 & kolom "minggu ke" kalender akademik Polinema; tahun ajaran setelah `LAST_OFFICIAL_DAY` dinonaktifkan sampai kalender resminya dimasukkan), TaskWeek (minggu tugas dari judul pertemuan/deadline, untuk pencarian "minggu N"), IcsExport (tenggat ke kalender HP), NationalHolidays (libur nasional 2026/2027), CourseFilter, TaskSyncEngine (paralel-batch), AdaptiveConcurrencyLimiter, TaskReconciler
    │   ├── security/                # SecureSessionStore + KeystoreCipher (AES-GCM Keystore, migrasi dari EncryptedSharedPreferences), SiakadCredentials (Credential Manager), SessionScope (semua pekerjaan akun yang sedang masuk), LocalFileWiper
    │   ├── network/                 # PolinemaHttpClient, CampusCookieJar, SessionCoordinator, IntermediateAwareTrustManager, TransientRetryInterceptor, RequestPriority (verifikasi latar mengalah pada permintaan pengguna), SoftRedirect, DownloadPaths (nama dan jenis berkas dari respons), UploadSource (unggah dialirkan dari `cache/uploads`), UserErrors (satu-satunya pemeta pesan error untuk pengguna)
    │   ├── scraper/                 # SiakadScraper, SiakadPresensiScraper (AJAX load_DataPresensiPerSemester per semester), SpadaScraper, Moodle*Scraper, DraftFilePlanner, MoodleRichText
    │   ├── database/                # AppDatabase (v4, AutoMigration), Entities (termasuk arsip tugas yang hilang dari SPADA), DAOs, PageCache (isi layar per akun: detail tugas, nilai, chat, jawaban yang belum terkirim), CacheJanitor (batas 300 MB / 180 hari)
    │   ├── notification/            # TaskSyncRunner (satu pintu: sinkron → notifikasi → pengingat), RefreshController, SyncHealth (gagal sinkron tidak diam-diam), NotificationHelper, NewTaskWorker, DeadlineReminderScheduler, DeadlineSnooze, ExactAlarmScheduler, receivers, SyncBackoffPolicy, OemBatteryGuide
    │   ├── update/                  # AppUpdater (GitHub Releases + verifikasi SHA-256), UpdateCheckWorker (cek ±6 jam)
    │   ├── viewer/                  # HtmlBlockParser, XlsxReader, PdfDocumentHolder (render halaman utuh & potongan zoom), PdfViewport (posisi, zoom, tata letak halaman), AuthenticatedImageLoader
    │   └── ui/                      # Tema Aplikasi Hangat (Color, Type/Nunito, Theme/motion) & komponen bersama (BackTopBar, SyncErrorCard, WarmCard, TaskRow, AcademicMonthCalendar, RichHtmlView, DataGrid, SharedTransitions)
    └── feature/
        ├── auth/                    # LoginScreen & LoginViewModel
        ├── navigation/              # PolinemaNavHost, SessionViewModel (induk ViewModel + penyimpan per sesi login)
        ├── dashboard/               # DashboardScreen (kalender akademik sebulan penuh dengan titik tenggat per tanggal, bisa dilipat jadi satu minggu dan diingat; panel tugas untuk tanggal terpilih, Berikutnya, Terlewat)
        ├── tasks/                   # TasksScreen (satu kartu per mata kuliah dengan batang per tugas, pencarian termasuk "minggu 8", verifikasi Moodle), CourseTasks (pengelompokan & pencarian)
        ├── courses/                 # CoursesScreen (petak warna dua kolom, CourseTiles: satu baris keadaan tugas per MK) & CourseDetailScreen (16 minggu, materi FileProvider)
        ├── assignment/              # AssignmentLoader (cache → halaman → form), AssignmentDetailScreen (deadline top, Online Text & Upload File, Draft vs Final)
        ├── grades/                  # GradesScreen (Overview & per MK)
        ├── chat/                    # ChatListScreen & ChatThreadScreen
        ├── viewer/                  # FileViewerScreen (PDF, .xlsx, gambar in-app), PdfViewer (kanvas PDF: gestur, lapisan tajam, gulir cepat), FileOpener (unduh dengan progres dan batal, lalu buka)
        ├── more/                    # MoreMenuScreen & AboutScreen (versi, privasi, kode sumber, lisensi Nunito)
        ├── presensi/                # PresensiScreen (tabel jam tidak hadir per semester dan tabel rincian, urut dari Semester 1; cache + login ulang via Credential Manager), PresensiTable (isi kedua tabel dan format jam)
        ├── settings/                # SettingsScreen (pengingat kustom ≤10, interval cek tugas, minggu aktif dari kalender akademik, baterai, tema Sistem/Terang/Gelap/GitHub Dark, pembaruan, Logout)
        └── update/                  # UpdateScreen (cek, unduh, pasang APK rilis terbaru)
```

## Commands
Gunakan JDK 17+ dari Android Studio JBR (karena system default bisa JDK 27):
- **Run all unit tests:** `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest`
- **Compile Kotlin:** `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew compileDebugKotlin`
- **Build Debug APK:** `JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew assembleDebug`

## Gotchas & Hard Constraints
1. **Zero Password Storage:** Password SiAkad hanya dipakai sekali saat login (`SiakadScraper.authenticate`), tidak pernah disimpan di Room DB, SharedPreferences, atau log. Yang disimpan (terenkripsi) hanya cookie sesi SiAkad (`SessionCredentials.siakadCookie`), cache presensi, dan penanda NIM yang passwordnya sudah ada di password manager (tidak ikut terhapus saat logout). Untuk login ulang ke SiAkad saat sesinya habis (Presensi), password diminta sesaat dari Android Credential Manager (`SiakadCredentials`, disimpan oleh password manager pengguna, bukan aplikasi); form password hanya cadangan.
2. **Strict Host Allowlist & TLS On:** Cookie sesi hanya dikirim ke `siakad.polinema.ac.id`, `slc.polinema.ac.id`, `lmsslc.polinema.ac.id`. Satu-satunya jaringan lain adalah pembaruan aplikasi (`core/update`): permintaan publik tanpa cookie ke host GitHub (`api.github.com`, `github.com`, CDN aset rilis) lewat klien OkHttp terpisah, dan APK wajib cocok dengan `SHA256SUMS.txt` rilis sebelum dipasang. Verifikasi TLS selalu aktif; `res/raw/polinema_intermediates.pem` hanya membantu melengkapi rantai (bukan trust anchor) dan perlu diperbarui sebelum Nov 2027. Handshake SPADA selalu dimulai dari cookie SPADA/Moodle yang bersih (termasuk cookie domain-wide `.polinema.ac.id`).
3. **`ClaudeToDoList.md`:** Kelima area logika kompleks sudah dipoles; sisa batasan per area (yang perlu diverifikasi di perangkat/akun nyata) dicatat di sana.
4. **Draft vs Final Visual Contract:** Status `DRAFT` wajib tampil amber/peringatan dan **tidak** membatalkan pengingat deadline (WorkManager maupun alarm presisi); `SUBMITTED` tampil hijau.
5. **Exact alarm opsional:** Pakai `SCHEDULE_EXACT_ALARM` (diberikan pengguna), jangan `USE_EXACT_ALARM`. WorkManager tetap jadi cadangan; dedupe lewat `notification_logs`.
6. **Online Text lossless:** Bila teks tidak diubah, kirim `ParsedEditForm.rawOnlineTextHtml` apa adanya, jangan HTML hasil sanitasi.
7. **Git Safety:** Dilarang keras menjalankan `git add`, `git commit`, atau `git push` otomatis tanpa perintah eksplisit pengguna.
8. **Dunia visual "Aplikasi Hangat" (`DESIGN.md`):** dasar krem `#FBF7F2`/`#16120E`, kartu 24dp tanpa garis tepi dengan `warmShadow`, biru `#3D5AFE` hanya untuk elemen yang bisa ditekan, warna MK hanya di titik/monogram dan petak Matkul, font Nunito (`res/font/nunito.ttf`, OFL). Hormati `LocalReducedMotion` untuk setiap animasi baru, pakai `rememberHaptics()` untuk umpan balik, dan jangan tambah label kicker di atas judul.
9. **Pengerasan keamanan:**
   - ID Moodle (cmid/courseId) wajib numerik (`MoodleUrlSecurity.requireMoodleId`). Deep link `polinema://assign/<cmid>` bisa dipicu dari web mana pun.
   - Unduhan masuk ke `cache/downloads/<hash-url>/<nama>` (`DownloadPaths`), maksimal 200 MB, ditulis lewat `.part`.
   - Logout menghapus `downloads/` dan `inline_images/` serta semua notifikasi.
   - Backup dan pemindahan antar-perangkat dimatikan (`data_extraction_rules.xml`).
   - Log berisi isi halaman hanya aktif di build debug (`BuildConfig.DEBUG`).
   - Updater menolak APK yang sertifikat penandatangannya berbeda dari aplikasi terpasang.
   - Build rilis memakai R8 (`proguard-rules.pro`).
   - Aksi GitHub dikunci ke SHA commit.
10. **Loading cepat:**
   - Parsing Jsoup/JSON di scraper wajib di `Dispatchers.Default`, jangan di main thread.
   - Layar menampilkan `PageCache`/Room dulu, lalu memperbarui di latar. Kembali ke tugas/matkul yang sama dalam `PageCache.FRESH_MS` (2 menit) tidak memuat ulang.
   - Form pengumpulan hanya boleh tampil dan dikirim saat `SubmissionFormState.READY` (data baru dari Moodle), tidak pernah dari cache. Isian yang belum disimpan tidak boleh hilang saat dimuat ulang.
   - `TaskSyncEngine.syncTasks(onTasksReady)`: indikator loading berhenti saat daftar tugas tersimpan; verifikasi Moodle menyusul di latar.
   - GET halaman dibatasi 35 detik total (`PAGE_CALL_TIMEOUT_SECONDS`), timeout diulang sekali. DNS yang macet ikut terpotong.
   - Hasil verifikasi Moodle berlaku 30 menit (10 menit bila deadline < 24 jam). Refresh manual wajib memakai `forceVerify = true`.
   - Login selesai setelah SiAkad berhasil. SPADA/Moodle disambungkan oleh permintaan pertama (`SessionCoordinator.ensureSession`), jadi `lastAuthEpochMs = 0` berarti belum tersambung.
   - Berkas unduhan dipakai lagi bila ETag-nya sama atau revisinya ada di URL (`DownloadPaths.isImmutable`).
   - ViewModel di `PolinemaNavHost` dibuat `lazy`; jangan melakukan I/O atau dekripsi di konstruktornya.
   - `app/src/main/baseline-prof.txt` adalah Baseline Profile aplikasi.
11. **Sesi dan ViewModel:**
   - ViewModel milik akun mewarisi `SessionViewModel` dan dibuat lewat `sessionViewModel(session) { ... }` di dalam layarnya. Jangan `remember { ... }`: isian hilang saat layar diputar.
   - Logout hanya lewat `AppContainer.logout()`, yang membatalkan **dan menunggu** semua pekerjaan `SessionScope` sebelum database dikosongkan. Pekerjaan di luar ViewModel wajib memakai `sessionScope.track { }`.
   - Detail tugas memakai satu ViewModel per `cmid` (`key`), supaya pilihan berkas dan unggahan tugas lain tidak hilang.
   - Login memanggil `claimLocalData(nim)`: data lokal milik NIM lain dihapus walau tidak pernah logout.
   - Navigasi mengikuti `AppContainer.sessionGeneration`, bukan callback tombol.
12. **Sinkron dan pengingat:**
   - Jangan memanggil `TaskSyncEngine.syncTasks` atau `DeadlineReminderScheduler` langsung dari layar; pakai `TaskSyncRunner`.
   - Catat "terkirim" hanya setelah notifikasi benar-benar tampil. Kunci catatan pengingat memuat waktu deadline.
   - Tugas yang disembunyikan atau diarsipkan tidak diingatkan. Untuk tampilan pakai `getActiveOnce`, bukan `getAllOnce`.
   - Halaman Moodle tanpa penanda halaman tugas wajib menjadi error, tidak pernah "belum dikumpulkan".
13. **Kirim final:** draft di Moodle yang dikirim, jadi perubahan di layar harus tersimpan dulu. Hasil pengiriman hanya boleh mengubah layar bila `cmid`-nya masih sama.
14. **Pesan error:** pakai `UserErrors.message(e, cadangan)`. Pengecualian yang pesannya untuk pengguna menandai diri dengan `HasUserMessage` (jangan memeriksa nama kelas, R8 mengubahnya).
