# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

Native Android (Kotlin, Jetpack Compose, Material 3, Room DB, WorkManager, OkHttp, Jsoup). Referensi logika & kontrak data berasal dari `/Users/ibennn/Developer/Project/PolinemaLMS`.

## Users

Mahasiswa Politeknik Negeri Malang (Polinema) yang memantau tugas, materi praktikum/jobsheet, nilai, dan pesan LMS melalui smartphone Android (di kelas, laboratorium, maupun saat mobilitas).

## Product Purpose

Klien LMS mobile native yang menyatukan SiAkad, SPADA (`slc.polinema.ac.id/spada/`), dan Moodle 3.x (`lmsslc.polinema.ac.id`) dengan antarmuka yang dirancang ulang khusus untuk mobile, cache offline via Room DB, 1x login tanpa server perantara, serta notifikasi langsung ke HP untuk tugas baru dan pengingat mendekati deadline.

## Positioning

Satu-satunya klien LMS mobile Polinema yang berjalan 100% langsung di perangkat Android mahasiswa (tanpa server proxy dan tanpa menyimpan password SiAkad), sehingga menjaga privasi sekaligus tetap proaktif memberi notifikasi tugas baru dan deadline.

## Operating Context

- Siklus perkuliahan Polinema berjalan dalam ritme **16 minggu** (*Minggu / Pertemuan 1–16*, mencakup teori, *Jobsheet / Praktikum*, dan UTS/UAS).
- Momen penggunaan paling kritis di mobile: mengecek tugas mendesak menjelang cutoff malam (mis. 23:59 WIB), menerima notifikasi tugas baru / H-N jam deadline, membuka atau mengunduh materi PDF/jobsheet saat di kelas, dan mengumpulkan tugas (Online Text & Upload File) langsung dari HP.
- Fitur referensi dari `PolinemaLMS` yang dibawa ke mobile (menunggu konfirmasi akhir jika ada yang ingin ditunda): Dashboard, Daftar Tugas & Notifikasi, Mata Kuliah & Materi Pertemuan, Detail & Submit Tugas, Nilai (Grades), dan Chat Moodle.

## Capabilities and Constraints

- **Zero-Server & Direct HTTP Scraping:** Seluruh komunikasi ke `siakad.polinema.ac.id`, `slc.polinema.ac.id/spada/`, dan `lmsslc.polinema.ac.id` dilakukan langsung dari aplikasi Android memakai `OkHttp` + `Jsoup` (tanpa Playwright dan tanpa backend server).
- **1x Login + Encrypted Storage:** Password SiAkad dipakai sekali saat login awal untuk memverifikasi NIM dan menarik profil resmi dari `/beranda`, lalu dibuang. `UserProfile` dan cookie sesi disimpan di penyimpanan terenkripsi Android (`KeystoreCipher`: AES-256-GCM dengan kunci Android Keystore), sementara sesi SPADA/Moodle diperbarui otomatis di latar belakang memakai `UserProfile` tanpa meminta login ulang tiap 24 jam.
- **Room DB Lokal:** Menyimpan cache mata kuliah, pertemuan, daftar tugas, status notifikasi yang sudah pernah dikirim, dan jadwal pengingat lokal.
- **Notifikasi Tanpa Webhook/Server:** Deteksi tugas baru menggunakan `WorkManager` periodik (minimum 15 menit saat online, membandingkan `?get_tree_ugas=1` terhadap Room DB); pengingat mendekati deadline dijadwalkan lokal tepat waktu (`AlarmManager` / WorkManager) berdasarkan `deadlineIso`.
- **Upload File Langsung ke Moodle:** Karena tidak melewati serverless proxy Vercel, batas ukuran file mengikuti batas aktual per tugas di Moodle (bukan batas 4,2 MB proxy), namun tetap memvalidasi `maxBytes` dari form tugas dan menjaga tombol buka Moodle asli sebagai fallback.
- **Baseline Logic & `ClaudeToDoList.md`:** Logika kompleks (seperti *parallel task verification* lintas Moodle, edge case *team submission*, atau optimasi konkurensi) dikerjakan sebagai baseline yang berjalan terlebih dahulu dan dicatat di `ClaudeToDoList.md` untuk pemolesan lanjutan.
- **TLS Verification On:** Koneksi HTTPS ke `*.polinema.ac.id` wajib tetap memverifikasi TLS (mendukung penambahan intermediate CA Polinema bila diperlukan, tidak pernah menonaktifkan verifikasi sertifikat).

## Product Principles

1. **Peka Waktu & Kejujuran Deadline:** Selalu tampilkan jam cutoff eksplisit (mis. `23:59 WIB`) dan presisi menit di bawah 1 jam; bedakan tegas antara *Draft* (amber/peringatan) dan *Final Submitted* (hijau).
2. **Mobile-First, Bukan Web yang Diperkecil:** Target sentuh minimal 48×48 dp, aksi penting (deadline, status, submit, logout, tema) langsung terjangkau ibu jari tanpa terkubur di bawah lipatan atau menu tersembunyi.
3. **Privasi Lokal Tanpa Kompromi:** Zero password storage, zero third-party tracking server; semua data mahasiswa tinggal di perangkat sendiri.
4. **Transparan Terhadap Kegagalan & Sinkronisasi:** Selalu tampilkan waktu sinkronisasi terakhir (*last synced*), bedakan status offline cache vs live fetch, dan gagal secara eksplisit dengan jalur pemulihan jika struktur HTML kampus berubah.
