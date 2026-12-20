# System Design Specification: PolinemaLMS Android

- **Date:** 2026-12-20
- **Status:** Approved (2026-12-20) — Implementation Plan Ready
- **Target Repo:** `/Users/ibennn/Developer/Project/polinema_lms`
- **Reference Web Codebase:** `/Users/ibennn/Developer/Project/PolinemaLMS`
- **Platform & Stack:** Native Android (Kotlin, Jetpack Compose, Material 3, Room DB, WorkManager, OkHttp, Jsoup)
- **Visual Direction:** `Polytechnic Jobsheet Ledger` (`pick-jobsheet-ledger.html`, `seed:cda79165389dfcd4`)

---

## 1. Intent & The Why

Versi web `PolinemaLMS` berhasil menyatukan SiAkad, SPADA (`slc.polinema.ac.id/spada/`), dan Moodle 3.x (`lmsslc.polinema.ac.id`) tanpa server database, tetapi dirancang *desktop-first*. Saat diakses dari ponsel, pengguna masih menghadapi hambatan besar: tidak ada notifikasi proaktif saat dosen memberi tugas baru atau mendekati deadline, sesi cookie browser kedaluwarsa setiap 24 jam, dan tata letak mobile masih menyembunyikan informasi krusial (deadline berada di bawah lipatan, hitung mundur `< 1 jam` tidak presisi, dan aksi akun seperti keluar/tema tidak tersedia di drawer mobile).

**PolinemaLMS Android** adalah klien LMS native yang berjalan **100% langsung di perangkat Android tanpa server perantara**, dengan 1x login, cache offline via Room DB, notifikasi lokal otomatis untuk tugas baru maupun pengingat tenggat, serta antarmuka Material 3 yang dirancang ulang khusus untuk penggunaan satu tangan mahasiswa Polinema.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals (Masuk Scope Aplikasi)
1. **1x Login & Auto-Refresh Sesi Tanpa Menyimpan Password:**
   - Autentikasi awal memakai NIM + password ke SiAkad (`siakad.polinema.ac.id/login` & `/beranda`), lalu password langsung dibuang dari memori.
   - `UserProfile` dan cookie sesi disimpan di penyimpanan terenkripsi Android (`EncryptedSharedPreferences` / Keystore). Saat cookie SPADA/Moodle kedaluwarsa, aplikasi otomatis memperbarui sesi diam-diam menggunakan `establishSpadaAndMoodleSession(profile)` tanpa memaksa user login ulang tiap 24 jam.
2. **Notifikasi Langsung ke HP Tanpa Server / Webhook:**
   - **Tugas Baru & Verifikasi:** `WorkManager` (`PeriodicWorkRequest`, interval minimum 15 menit saat perangkat online) mengambil daftar tugas SPADA (`?get_tree_ugas=1`), lalu memverifikasi tugas `PENDING`/`DRAFT` terdekat secara **sekuensial** ke `MoodleAssignStatusScraper` (`mod/assign/view.php`) di Baseline agar status aktual dan restriksi kelas (`You belong to...`) akurat sebelum memicu notifikasi (setelah sinkronisasi baseline awal selesai).
   - **Mendekati Deadline:** Penjadwalan lokal menggunakan `WorkManager` `OneTimeWorkRequest` di Baseline *(keputusan arsitek: menghindari kewajiban izin khusus `SCHEDULE_EXACT_ALARM` Android 14+ pada Baseline)* berdasarkan `deadlineIso` di Room DB (default: H-24 jam, H-6 jam, dan H-1 jam sebelum cutoff, dapat dikonfigurasi user). Pengingat otomatis dibatalkan jika status tugas menjadi `SUBMITTED`. Optimasi `AlarmManager` exact alarm dicatat ke `ClaudeToDoList.md`.
3. **Cache Offline-First dengan Room DB:**
   - Menyimpan daftar mata kuliah, pertemuan & materi, tugas beserta status/deadline, riwayat nilai, dan log notifikasi terkirim agar aplikasi cepat dibuka serta tetap bisa melihat jadwal/tugas saat sinyal kampus lemah.
4. **Redesign Mobile-First (`Polytechnic Jobsheet Ledger`):**
   - Material 3 Light & Dark mode penuh, navigasi jempol 4 tab (`Beranda`, `Tugas`, `Matkul`, `Lainnya`), target sentuh ≥ 48×48 dp, ritme semester **Minggu 1–16**, jam cutoff eksplisit (`23:59 WIB`), presisi menit di bawah 1 jam, dan pembedaan visual tegas **Draft (amber)** vs **Terkirim Final (hijau)**.
5. **Cakupan Penuh Fitur Inti `PolinemaLMS`:**
   - Login SiAkad, Beranda, Daftar Tugas + Filter + Sinkronisasi, Detail Mata Kuliah (Pertemuan + Materi PDF/URL/Folder/Page + Download/Preview), Detail & Pengumpulan Tugas (Online Text + Upload File langsung ke Moodle), Nilai (`Grades`), Chat Moodle, serta Pengaturan (Jadwal Notifikasi, Tema Terang/Gelap/Sistem, Status Background Sync, Logout terkonfirmasi).
6. **Baseline Logic + `ClaudeToDoList.md`:**
   - Logika scraping & konkurensi yang rumit dikerjakan sebagai baseline fungsional yang bersih terlebih dahulu, sementara seluruh titik penyempurnaan tingkat lanjut dicatat terstruktur dalam `ClaudeToDoList.md` untuk dipoles dengan Claude deepthink.

### Non-Goals
- **Server / Backend Proxy / Webhook:** Tidak ada server eksternal, Firebase/FCM, maupun database cloud; semua berjalan lokal di HP.
- **Quiz / UTS / UAS Native:** Aktivitas ujian tetap diarahkan aman ke browser perangkat via SSO SPADA (`?gotourl=...`).
- **Fitur Admin/Dosen atau iOS/KMP:** Fokus 100% mahasiswa Polinema di Android native.

### Anti-Goals
- Menyimpan password SiAkad mentah di Room DB, SharedPreferences biasa, atau log.
- Mematikan verifikasi TLS/SSL secara global (`TrustAllCerts`) demi menembus server kampus.
- Memberi status hijau untuk pengumpulan berstatus `DRAFT` atau memunculkan badai notifikasi palsu pada login pertama.
- Menulis UI berdesain generik/slop dengan target sentuh < 48 dp atau memotong teks saat `fontScale = 1.3`.

---

## 3. Approaches Considered

| Pendekatan | Ringkasan | Trade-off | Keputusan |
|---|---|---|---|
| **1. Native Android-Only** *(Dipilih)* | Kotlin + Jetpack Compose + Material 3 + Room + WorkManager + OkHttp + Jsoup. | Terbatas di Android saja; butuh porting parser dari TypeScript ke Kotlin. Namun paling ringan, stabil untuk TLS/OkHttp & file picker Android, dan paling andal untuk WorkManager background sync. | **Dipilih pengguna** |
| **2. Compose Multiplatform (KMP)** | Compose Multiplatform + Ktor + Ksoup + Room KMP (`androidMain` + `iosMain`). | Bisa jalan di Android & iOS dari 1 codebase, tetapi overhead Gradle/Xcode lebih tinggi dan iOS membatasi keras `BGAppRefreshTask` untuk polling tugas baru. | Ditolak (user memilih Android native) |

---

## 4. System Architecture & Data Flow

Aplikasi mengikuti arsitektur modular per fitur & lapisan tanggung jawab (*Single Responsibility Principle*, file ringkas ≤ 300 baris):

```text
app/src/main/java/id/polinema/lms/
├── core/
│   ├── model/         # Kontrak domain Kotlin (UserProfile, TaskItem, CourseSummary, AssignmentDetail, GradeItem, ChatConversation)
│   ├── security/      # SecureSessionStore (EncryptedSharedPreferences / Keystore untuk UserProfile & cookies)
│   ├── network/       # PolinemaHttpClient (OkHttp + Persistent CookieJar + Host allowlist *.polinema.ac.id + custom CA support)
│   ├── scraper/       # SiakadScraper, SpadaScraper, MoodleCourseScraper, MoodleAssignScraper, MoodleSubmitScraper, MoodleGradesScraper, MoodleChatScraper
│   ├── database/      # AppDatabase, Entities (Course, Task, Meeting, NotificationLog, SyncMeta), DAOs
│   ├── domain/        # DateUtils (WIB parser + precise countdown), CourseFilter (class matching), TaskSyncEngine
│   └── notification/  # NewTaskWorker (WorkManager), DeadlineReminderScheduler (AlarmManager), NotificationHelper (channels)
└── feature/
    ├── auth/          # LoginScreen & LoginViewModel
    ├── dashboard/     # DashboardScreen (Minggu N/16, KPI cards, tugas prioritas, last synced)
    ├── tasks/         # TasksScreen (filter Semua/Baru/Hari Ini/Draft/Selesai, kelas toggle, manual sync)
    ├── courses/       # CoursesScreen & CourseDetailScreen (collapsible 16 minggu, filter tugas saja, materi download/viewer)
    ├── assignment/    # AssignmentDetailScreen (deadline di atas lipatan, instruksi, Online Text, File Upload, Draft vs Final confirm)
    ├── grades/        # GradesScreen (Overview + Detail nilai per matkul)
    ├── chat/          # ChatListScreen & ChatThreadScreen
    └── settings/      # SettingsScreen (profil, pengingat deadline, izin baterai/notifikasi, tema Light/Dark/System, Logout terkonfirmasi)
```

### 4.1 Alur 1x Login & Auto-Refresh Sesi
1. **Login Awal (`SiakadScraper`):**
   - `GET https://siakad.polinema.ac.id/` → inisialisasi cookie.
   - `POST https://siakad.polinema.ac.id/login` (`username`, `password`, header `X-Requested-With: XMLHttpRequest`) → cek JSON `{"output":"ok"}`.
   - `GET https://siakad.polinema.ac.id/beranda` → parsing `UserProfile` (`nim`, `email`, `name`, `prodi`, `classCode`).
   - Segera buang variabel `password` dari memori.
2. **Inisialisasi SPADA & Moodle (`SpadaScraper`):**
   - `GET https://slc.polinema.ac.id/spada/` → ekstrak `var IDXPG`.
   - `POST https://slc.polinema.ac.id/spada/?lg=1` (`sesi=IDXPG`, `email`, `name`, `pic=""`).
   - `GET https://slc.polinema.ac.id/spada/?gotourl=https://lmsslc.polinema.ac.id/` → simpan cookie `POLIMASPADA`, `PHPSESSID`, `SESSIONKEY`, `SESSIONSIAK`, dan `MoodleSession` ke `SecureSessionStore`.
3. **Auto-Refresh Transparan:**
   - Setiap request ke SPADA/Moodle yang mendapat respon redirect login / sesi invalid (atau gagal parse tree JSON), `SessionCoordinator` membaca `UserProfile` dari `SecureSessionStore`, menjalankan ulang `establishSpadaAndMoodleSession(profile)`, memperbarui cookie terenkripsi, lalu mengulang request 1x secara otomatis.
   - Hanya jika `UserProfile` tidak ada atau user menekan **Keluar (Logout)**, pengguna diarahkan ke layar Login.

### 4.2 Keamanan Jaringan & TLS
- `PolinemaHttpClient` membatasi pengiriman cookie sesi secara ketat hanya ke host allowlist: `siakad.polinema.ac.id`, `slc.polinema.ac.id`, dan `lmsslc.polinema.ac.id`.
- Verifikasi TLS **selalu aktif**. *(Keputusan arsitek: hasil pengecekan langsung `siakad.polinema.ac.id` dan `slc.polinema.ac.id` menunjukkan rantai sertifikat lengkap `Verify return code: 0 (ok)`, sehingga Baseline menggunakan TLS standar Android/OkHttp tanpa custom CA statis; dukungan CA intermediate dinamis dicatat di `ClaudeToDoList.md`.)*

---

## 5. Room DB, Background Sync & Notification Pipeline

### 5.1 Skema Room DB (`AppDatabase`)
- `CourseEntity` (`id`, `title`, `rawTitle`, `classCode`, `colorToken`, `isPinned`, `updatedAt`)
- `TaskEntity` (`cmid` PK, `courseId`, `courseTitle`, `meetingTitle`, `title`, `deadlineRaw`, `deadlineEpochMs`, `status` [`PENDING`/`DRAFT`/`SUBMITTED`], `isWrongClass`, `verified`, `firstSeenAt`, `lastSyncedAt`)
- `MeetingEntity` (`id` PK, `courseId`, `index`, `title`, `summaryHtml`, `activitiesJson`, `updatedAt`)
- `NotificationLogEntity` (`key` PK — mis. `"new_<cmid>"` atau `"due_<cmid>_24h"`, `cmid`, `type`, `sentAt`)
- `SyncMetaEntity` (`key` PK, `value`, `updatedAt` — menyimpan `initial_tasks_seeded`, `last_sync_at`, `last_sync_status`)

### 5.2 Deteksi Tugas Baru (`NewTaskWorker` via WorkManager)
- Dijadwalkan `PeriodicWorkRequest` setiap **15 menit** (interval minimum sistem Android) dengan constraint `NetworkType.CONNECTED`.
- Alur kerja Worker:
  1. Cek apakah `UserProfile` ada dan `initial_tasks_seeded == true` (jika belum login, berhenti bersih).
  2. Panggil `SpadaScraper.fetchTaskTree()` (`?get_tree_ugas=1`); jika sesi SPADA habis, refresh via `SessionCoordinator`.
  3. Filter tugas kelas lain (`isWrongClass`) dari judul, lalu untuk tugas `PENDING`/`DRAFT` terdekat (dibatasi kuota aman di Baseline, misal maks 10 tugas belum terverifikasi per siklus) jalankan verifikasi **sekuensial** via `MoodleAssignStatusScraper` untuk membaca status aktual & restriksi `You belong to...` sebelum menandai notifikasi.
  4. Bandingkan setiap `cmid` aktif terhadap `TaskEntity` di Room DB:
     - **Pada sinkronisasi pertama saat login (`initial_tasks_seeded == false`):** seluruh tugas yang sudah ada langsung disimpan ke Room DB *tanpa* memicu notifikasi tugas baru, lalu set `initial_tasks_seeded = true`.
     - **Pada sinkronisasi berikutnya:** setiap tugas `PENDING`/`DRAFT` baru yang lolos filter kelas dan `cmid`-nya belum pernah tercatat di `TaskEntity` maupun `NotificationLogEntity` memicu notifikasi pada channel **`Tugas Baru`** (ringkasan berkelompok bila > 3 tugas sekaligus), lalu mencatat `"new_<cmid>"` ke `NotificationLogEntity`.
  5. Simpan/perbarui seluruh `TaskEntity` dan jadwalkan ulang pengingat deadline.

### 5.3 Pengingat Mendekati Deadline (`DeadlineReminderScheduler`)
- Berjalan lokal dari data `TaskEntity` (`deadlineEpochMs != null && status != SUBMITTED && !isWrongClass`).
- Titik pengingat default: **H-24 jam**, **H-6 jam**, dan **H-1 jam** sebelum `deadlineEpochMs` (user bisa mengubah/memilih di Settings).
- Setiap pengingat pada Baseline menggunakan `WorkManager` `OneTimeWorkRequest` dengan tag unik per `(cmid, threshold)` dan dicek ulang terhadap `NotificationLogEntity` + status terbaru di Room DB sebelum tampil (sehingga tugas yang sudah `SUBMITTED` tidak akan memicu notifikasi palsu). *(Keputusan arsitek: exact `AlarmManager` dengan `SCHEDULE_EXACT_ALARM` ditunda ke `ClaudeToDoList.md` agar Baseline bebas izin khusus Android 14+.)*
- Mengetuk notifikasi langsung membuka **Deep Link** ke layar `AssignmentDetailScreen(cmid)`.

### 5.4 Izin & Perilaku Android
- Meminta izin runtime `POST_NOTIFICATIONS` (Android 13+ / API 33+) secara kontekstual setelah login berhasil atau saat mengaktifkan pengingat di Pengaturan, lengkap dengan fallback penjelasan jika ditolak.
- Memisahkan dua Notification Channel:
  1. `channel_new_tasks` (*Importance High* — Tugas Baru)
  2. `channel_deadline_alerts` (*Importance High* — Pengingat Deadline)
- Di Pengaturan, menampilkan status ringkas kapan terakhir background sync berjalan + panduan singkat mengecualikan optimasi baterai (*Don't optimize / Unrestricted*) agar OEM agresif (Xiaomi, Samsung, Oppo) tidak mematikan `WorkManager`.

---

## 6. Mobile-First Visual Redesign (`Polytechnic Jobsheet Ledger`)

Mengadopsi arah visual yang telah dipilih pengguna (**`pick-jobsheet-ledger.html`**, mode `operate`) serta memperbaiki seluruh temuan P0/P1 dari audit mobile `PolinemaLMS`:

### 6.1 Sistem Warna & Tipografi Material 3
- **Light Theme:** Ground `#F6F7F9`, Surface `#FFFFFF`, Subtle `#F4F4F5`, Hairline `#E4E4E7`, Text Primary `#09090B`, Text Secondary `#52525B`, Primary Cobalt `#1D4ED8`, Danger `#B91C1C` (bg `#FEE2E2`), Warning/Draft `#B45309` (bg `#FEF3C7`), Success/Submitted `#15803D` (bg `#DCFCE7`).
- **Dark Theme (First-Class):** Ground `#0B0E14`, Surface `#141923`, Subtle `#1C2230`, Hairline `#2A3244`, Text Primary `#F4F4F6`, Text Secondary `#A1A7B8`, Primary `#60A5FA` (onPrimary `#0B1120`, agar kontras ≥ 4.5:1 di dark mode), Danger `#FDA4AF`, Warning `#FBBF24`, Success `#6EE7B7`.
- **Tipografi:** Skala Material 3 berbasis `sp` (menghormati `fontScale` sistem hingga `1.3x`), angka tabular (`fontFeatureSettings = "tnum"`) untuk jam cutoff, hitung mundur, minggu kuliah, dan nilai.

### 6.2 Struktur Navigasi & Layar Utama
- **Bottom `NavigationBar` Material 3 (4 Tab Utama, target sentuh ≥ 48×48 dp, edge-to-edge WindowInsets):**
  1. **Beranda:** Top bar dengan identitas kelas (`TI-2G`) + waktu sinkronisasi terakhir (*"Sinkron 4 mnt lalu"*) + tombol refresh manual; strip progres **Minggu N / 16** *(keputusan arsitek: `N` otomatis diturunkan dari nomor pertemuan tertinggi pada `?get_tree_ugas=1`/daftar pertemuan yang dibuka, di-clamp 1..16, dengan opsi atur manual di Pengaturan)*; 2 kartu KPI interaktif (`Deadline Hari Ini` termasuk yang lewat batas, `Tugas Baru`); daftar tugas prioritas dengan cutoff eksplisit (`23:59 WIB`) dan presisi menit (`42 mnt lagi`).
  2. **Tugas:** Filter chip horizontal (*Semua*, *Belum*, *Draft*, *Hari Ini*, *Selesai*) + pencarian cepat + toggle *Sembunyikan kelas lain* dengan penjelasan singkat + pull-to-refresh + indikator status verifikasi Moodle.
  3. **Matkul:** Daftar mata kuliah semester aktif (dengan opsi *Pin* langsung terlihat tanpa butuh hover) → masuk ke `CourseDetailScreen` dengan accordion 16 pertemuan yang **bisa di-collapse/expand semua**, filter *"Tugas saja"*, unduh file materi terautentikasi via `PolinemaHttpClient` lalu buka dengan viewer sistem Android via `FileProvider` (`ACTION_VIEW`) + render native `mod/page` & `mod/folder` *(keputusan arsitek: viewer PDF/Excel/kode in-app ditunda ke `ClaudeToDoList.md`)*, serta fallback 1-tap ke Moodle SSO untuk Quiz/UTS/UAS/Forum.
  4. **Lainnya:** Akses cepat ke **Nilai (`Grades`)** (Overview + Detail per MK), **Chat Moodle** (thread aman dari Wi-Fi drop karena draft pesan tidak dihapus sebelum request sukses), dan **Pengaturan** (konfigurasi jadwal notifikasi, status sync terakhir & panduan baterai, pilihan tema Light/Dark/System, serta tombol **Keluar** dengan dialog konfirmasi).
- **Detail & Pengumpulan Tugas (`AssignmentDetailScreen`):**
  - Ringkasan status, nilai/feedback, dan **deadline + sisa waktu selalu berada di bagian atas layar** (bukan di bawah lipatan).
  - Pemisahan tegas antara aksi **Simpan Draft** (status badge **amber**) dan **Kirim Final** (konfirmasi dialog + *submission statement* jika ada → status badge **hijau**).
  - Editor Online Text menggunakan teks bersih tanpa menyuntikkan tag HTML mentah ke input pengguna (dikonversi bersih saat kirim ke Moodle), serta pemilih file native Android (`ActivityResultContracts.OpenMultipleDocuments`) yang mencegah duplikat dan memvalidasi `maxBytes` aktual Moodle.

---

## 7. Baseline Scope vs `ClaudeToDoList.md`

Agar progres cepat teruji sambil menjaga kualitas kode tetap tinggi, implementasi dibagi dua lapis sesuai keputusan pengguna (**1B & 2B**):
1. **Lapisan Baseline (Dikerjakan penuh hingga build & test berjalan):**
   - Struktur proyek Android Gradle + Material 3 theme (`Polytechnic Jobsheet Ledger`) + 4-tab Navigation.
   - 1x Login SiAkad + `SecureSessionStore` + auto-refresh SPADA/Moodle.
   - Room DB lengkap + `SpadaScraper` (`?get_tree_ugas=1`) + verifikasi **sekuensial** `MoodleAssignStatusScraper` untuk tugas `PENDING`/`DRAFT` terdekat + `NewTaskWorker` + `DeadlineReminderScheduler` (`WorkManager`).
   - Native pengumpulan tugas (`MoodleSubmitScraper`): porting baseline Online Text & Upload File (`sesskey`, `itemid`, `repository_ajax.php`, `savesubmission`, `submitforgrading` + konfirmasi `submissionstatement`).
   - Unduh file materi terautentikasi via `FileProvider` (`ACTION_VIEW`) + render native `mod/page` dan `mod/folder`.
   - Seluruh layar utama (Beranda, Tugas, Matkul & Pertemuan, Detail Tugas, Nilai, Chat, Pengaturan) dengan fungsionalitas baseline yang bersih.
2. **Ditandai di `ClaudeToDoList.md` (untuk dipoles dengan Claude deepthink):**
   - **Parallel Task Verification Engine:** Mengubah verifikasi sekuensial Baseline menjadi paralel-batch (`cmid` concurrency, rate-limiting, pembatalan aman saat navigasi, dan retry parsial tanpa memblokir UI).
   - **Edge Cases Pengumpulan Moodle Lanjutan:** Hardening *group/team submission*, penghapusan/diff file draft parsial, konversi HTML ↔ rich-text kompleks pada Online Text editor, dan recovery ketika sesi Moodle kedaluwarsa di tengah upload file besar.
   - **Ketahanan Jaringan & TLS Kampus:** Dukungan bundel intermediate CA dinamis/statis untuk `*.polinema.ac.id` jika sertifikat kampus berubah dan penanganan redirect berantai Moodle.
   - **Optimasi Exact Alarm & OEM Doze:** Peningkatan dari `WorkManager` ke `AlarmManager` exact (`SCHEDULE_EXACT_ALARM` + alur izin Android 14+ + panduan OEM Doze).
   - **In-App File & HTML Viewer Lanjutan:** Pratinjau PDF (`PdfRenderer`), tabel/gambar kompleks Moodle, dan pratinjau spreadsheet `.xlsx` langsung di dalam aplikasi.

---

## 8. What's Left to the Builder

- Penentuan DI container (Hilt vs manual `AppContainer` ringan untuk mengurangi boilerplate Gradle).
- Versi persis katalog dependensi Gradle (`libs.versions.toml`) menyesuaikan Android Studio / AGP terbaru yang terpasang di mesin build.
- Dekomposisi detail tiap Composable kecil dan penulisan unit test (JUnit5/MockWebServer/Room in-memory test) untuk setiap scraper & engine notifikasi.
