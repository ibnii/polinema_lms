# ClaudeToDoList — Logika Kompleks untuk Dipoles (Claude Deepthink)

Semua area di bawah sudah dipoles dari baseline (2026-12-20). Setiap item mencatat apa yang
dikerjakan dan **sisa batasan** yang masih perlu diverifikasi di perangkat/akun nyata.

## 1. Parallel Task Verification Engine ✅
- **Lokasi:** `core/domain/TaskSyncEngine.kt`, `core/domain/AdaptiveConcurrencyLimiter.kt`, `core/domain/TaskReconciler.kt`, `core/scraper/MoodleAssignStatusScraper.kt`
- **Selesai:**
  - Verifikasi paralel-batch (`async` + limiter FIFO) dengan prioritas tugas baru → deadline terdekat; parameter `verifyLimit`.
  - Limiter adaptif AIMD: konkurensi dipotong setengah + penalti jeda saat timeout / HTTP 429/5xx (`MoodleServerBusyException`), naik bertahap saat sukses beruntun; jarak minimum antar-request.
  - Pembatalan kooperatif: `CancellationException` tidak lagi tertelan; request OkHttp ikut dibatalkan (`Call.awaitData`); refresh ulang di Tugas/Dashboard membatalkan sync lama (`cancelAndJoin`); `Mutex` mencegah dua sync menimpa cache.
  - Retry parsial hanya untuk tugas yang gagal; hasil yang sudah terverifikasi tersimpan per tugas.
  - Rekonsiliasi SPADA vs Moodle (`TaskReconciler`): Moodle SUBMITTED dipertahankan walau SPADA tertinggal; DRAFT dicek ulang; negative cache kelas paralel (`You belong to...`) 24 jam via `sync_meta`.
- **Sisa:** angka konkurensi default (4, maks 6) belum diukur terhadap rate limit nyata `lmsslc`.

## 2. Edge Cases Pengumpulan Moodle Lanjutan ✅
- **Lokasi:** `core/scraper/MoodleSubmitScraper.kt`, `core/scraper/DraftFilePlanner.kt`, `core/scraper/MoodleRichText.kt`, `core/scraper/MoodleAssignScraper.kt`, `feature/assignment/*`
- **Selesai:**
  - Team submission: deteksi nama kelompok, anggota yang belum konfirmasi, dan pengumpulan kelompok yang sudah ada → dialog konfirmasi sebelum menimpa.
  - `DraftFilePlanner`: berkas bernama sama = penggantian (overwrite, tanpa hapus terpisah, tidak menambah hitungan maxFiles); nama ganda dari `ContentResolver` → akhiran ` (1)`; tidak menghapus dua kali.
  - Progress unggah per berkas (`ProgressRequestBody`, potongan 16 KB) → progress bar di UI.
  - Online Text dua arah HTML ↔ markup ringan (`**tebal**`, `*miring*`, daftar, `[teks](url)`, judul). Teks yang tidak diubah dikirim sebagai **HTML mentah asli** (memperbaiki bug baseline yang mengirim HTML hasil sanitasi). Peringatan bila draft web memuat tabel/gambar.
  - Recovery sesi: `invalidsesskey`/sesi habis di tengah alur → refresh SPADA→Moodle, ambil ulang form (itemid draft baru), ulangi seluruh rencana sekali.
- **Sisa:** pola teks team submission berbasis string Moodle EN/ID umum — verifikasi dengan tugas kelompok sungguhan.

## 3. Optimasi Exact Alarm & Ketahanan Doze / OEM ✅
- **Lokasi:** `core/notification/ExactAlarmScheduler.kt`, `DeadlineReminderScheduler.kt`, `DeadlineNotifier.kt`, `DeadlineAlarmReceiver.kt`, `RescheduleReceiver.kt`, `SyncBackoffPolicy.kt`, `OemBatteryGuide.kt`, `NewTaskWorker.kt`, `feature/settings/SettingsScreen.kt`
- **Selesai:**
  - `setExactAndAllowWhileIdle` opsional untuk H-1 jam & H-30 menit bila `SCHEDULE_EXACT_ALARM` diberikan (bukan `USE_EXACT_ALARM`); WorkManager tetap cadangan; dedupe lewat log + mutex. DRAFT tetap diingatkan.
  - `RescheduleReceiver`: BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED, perubahan izin exact alarm.
  - Back-off cerdas: ≥3 kegagalan jaringan beruntun → sync dilewati 15→30→60→120 menit; error non-jaringan memakai retry terbatas.
  - Panduan & pintasan pengaturan OEM (MIUI/HyperOS, ColorOS/realme/OxygenOS, One UI, Funtouch/OriginOS, EMUI/MagicOS) + tombol izin alarm presisi di Pengaturan.
- **Sisa:** nama komponen Activity OEM belum diuji di perangkat fisik tiap vendor (ada fallback ke detail aplikasi).

## 4. Ketahanan Jaringan & TLS Sertifikat Kampus Dinamis ✅
- **Lokasi:** `core/network/IntermediateAwareTrustManager.kt`, `TransientRetryInterceptor.kt`, `SoftRedirect.kt`, `PolinemaHttpClient.kt`, `SessionCoordinator.kt`, `res/raw/polinema_intermediates.pem`
- **Selesai:**
  - TrustManager komposit: sistem dulu; bila gagal, bangun ulang jalur PKIX dengan intermediate yang dibundel (GeoTrust TLS RSA CA G1, Let's Encrypt YE2, ISRG Root YE, ISRG Root X2 cross-sign). Intermediate **bukan** trust anchor; leaf wajib berlaku & ber-EKU serverAuth; hostname tetap diverifikasi.
  - Retry idempoten: GET/HEAD pada timeout/gagal konek/502-504 (backoff, hormati `Retry-After`); POST hanya bila koneksi belum terbentuk.
  - Redirect berantai: loop "Too many follow-up requests" → refresh sesi sekali; redirect JS/meta-refresh (`gotourl`) diikuti maksimal 3 hop, hanya ke host allowlist.
- **Sisa:** bundel intermediate kedaluwarsa paling awal **2 Nov 2027** (GeoTrust) — perbarui dari rantai server bila kampus ganti sertifikat.

## 5. In-App File & HTML Viewer Lanjutan ✅
- **Lokasi:** `core/viewer/*`, `core/ui/components/RichHtmlView.kt`, `feature/viewer/FileViewerScreen.kt`, `feature/courses/*`, `feature/assignment/*`
- **Selesai:**
  - PDF in-app (`PdfRenderer`, akses diserialkan): satu kanvas dengan `PdfViewport` (zoom sampai 8x berpusat di jari, geser bebas arah, fling, posisi bertahan saat layar diputar). Halaman utuh selebar layar di-cache LRU; saat di-zoom hanya bagian yang terlihat yang dirender ulang tajam, jadi memori tidak ikut membesar. Ukuran halaman dibaca menyusul di latar. Pegangan gulir cepat untuk dokumen panjang. Belum dicoba di perangkat nyata: kelancaran gestur, ketajaman setelah zoom, dan PDF dengan ukuran halaman campuran.
  - HTML Moodle native: judul, paragraf bergaya, daftar, tabel scroll horizontal, blok kode monospace, kutipan, tautan (Moodle via SSO), gambar inline terautentikasi (host kampus saja; ikon tema diabaikan).
  - Pratinjau `.xlsx` tanpa dependensi (ZIP+XML): shared/inline string, angka, boolean, nilai cache rumus, sel jarang, multi-sheet; batas 1.000×50 & pelindung zip-bomb.
  - Gambar dibuka in-app dengan zoom; jenis lain tetap lewat `ACTION_VIEW` / "Buka dengan aplikasi lain".
- **Sisa:** format tanggal Excel tampil sebagai nomor seri; `.xls`/`.docx`/`.pptx` belum dipratinjau in-app.
