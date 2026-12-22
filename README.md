<div align="center">

# PolinemaLMS

**Aplikasi Android untuk tugas, materi, nilai, dan pesan LMS Politeknik Negeri Malang.**
SiAkad, SPADA, dan Moodle dalam satu aplikasi, langsung dari HP-mu.

[![Unduh APK](https://img.shields.io/badge/Unduh-APK%20terbaru-3D5AFE?style=for-the-badge&logo=android&logoColor=white)](https://github.com/ibnii/polinema_lms/releases/latest/download/PolinemaLMS.apk)

[![Rilis terbaru](https://img.shields.io/github/v/release/ibnii/polinema_lms?label=versi&color=3D5AFE)](https://github.com/ibnii/polinema_lms/releases/latest)
[![Jumlah unduhan](https://img.shields.io/github/downloads/ibnii/polinema_lms/total?label=unduhan&color=3D5AFE)](https://github.com/ibnii/polinema_lms/releases)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)

<img src="docs/screenshots/beranda.png" width="240" alt="Beranda"> &nbsp;
<img src="docs/screenshots/tugas.png" width="240" alt="Daftar tugas"> &nbsp;
<img src="docs/screenshots/matkul.png" width="240" alt="Mata kuliah">

</div>

---

## Unduh & pasang

1. **Unduh APK** dengan membuka tautan ini di HP Android:
   **[PolinemaLMS.apk (versi terbaru)](https://github.com/ibnii/polinema_lms/releases/latest/download/PolinemaLMS.apk)**
2. **Buka file `PolinemaLMS.apk`** dari notifikasi unduhan atau aplikasi *File*.
3. Kalau muncul *"Instal aplikasi tidak dikenal"*, ketuk **Setelan**, aktifkan **Izinkan dari sumber ini**, lalu kembali dan ketuk **Instal**.
4. Kalau **Play Protect** memberi peringatan, ketuk **Detail lainnya → Tetap instal**. Peringatan ini muncul karena aplikasi tidak dipasang dari Play Store.
5. Buka aplikasi, lalu **login dengan NIM dan password SiAkad**.

**Kebutuhan:** Android 8.0 (Oreo) atau lebih baru, dan koneksi internet untuk sinkronisasi.

### Update ke versi baru

Aplikasi memberi tahu saat ada versi baru. Buka **Lainnya → Pembaruan Aplikasi** untuk mengunduh dan memasangnya langsung dari aplikasi. Data dan login tetap tersimpan. Catatan perubahan setiap versi ada di halaman [Releases](https://github.com/ibnii/polinema_lms/releases).

## Fitur

- **Beranda**: kalender akademik sebulan penuh dengan titik di setiap tanggal tenggat, minggu kuliah ke-N, dan tanggal merah. Ketuk tanggal untuk melihat tugasnya; tugas berikutnya dan yang terlewat ada di bawahnya.
- **Tugas**: satu kartu per mata kuliah, diurutkan dari tenggat terdekat, dengan jumlah tugas terkumpul dan terlewat. Ada pencarian (judul, mata kuliah, atau "minggu 8"), status yang diverifikasi langsung ke Moodle, dan pilihan untuk menyembunyikan tugas.
- **Kumpulkan tugas dari HP**: Online Text dan Upload File, dengan status *Draft* (amber) dan *Terkumpul* (hijau) yang jelas.
- **Mata kuliah & materi**: 16 pertemuan per mata kuliah. Materi PDF, Excel, atau gambar bisa dibuka langsung di aplikasi.
- **Nilai** per mata kuliah dan **Pesan Moodle** untuk chat dengan dosen dan teman.
- **Presensi** langsung dari SiAkad: tabel jam alpha, sakit, dan izin per semester beserta totalnya, dan rincian per pertemuan. Tetap bisa dibuka offline.
- **Notifikasi**: tugas baru dicek berkala (interval 15 menit sampai 12 jam, bisa diatur) dan pengingat menjelang deadline, bisa dengan alarm presisi.
- **Tetap bisa dibuka offline**: data terakhir tersimpan di HP.
- **Tampilan**: tema Sistem, Terang, Gelap, atau GitHub Dark, dan pindah tab dengan menggeser layar.

## Privasi & keamanan

- **Tanpa server perantara.** Aplikasi terhubung langsung ke `siakad.polinema.ac.id`, `slc.polinema.ac.id`, dan `lmsslc.polinema.ac.id`. Selain itu hanya GitHub, untuk mengecek dan mengunduh pembaruan.
- **Password tidak pernah disimpan oleh aplikasi.** Password SiAkad hanya dipakai saat login. Yang disimpan hanya sesi login, dan sesi itu dienkripsi oleh Android Keystore. Kalau kamu mau, password bisa disimpan di Google Password Manager (lewat Credential Manager Android) supaya Presensi bisa memperbarui data tanpa mengetik ulang.
- **Cookie hanya dikirim ke domain Polinema**, dan verifikasi sertifikat HTTPS selalu aktif.
- **Data tetap di HP-mu.** Tugas, materi, nilai, dan presensi hanya tersimpan di perangkat dan dihapus saat logout.

## Pertanyaan umum

<details>
<summary><b>Notifikasi tugas tidak muncul atau telat</b></summary>

Buka **Lainnya → Pengaturan** dan izinkan notifikasi. Di HP Xiaomi, Oppo, Vivo, Samsung, dan sejenisnya, matikan juga **optimasi baterai** untuk PolinemaLMS (panduannya ada di halaman Pengaturan). Tanpa itu, sistem bisa menghentikan pengecekan di latar belakang.
</details>

<details>
<summary><b>"Aplikasi tidak terpasang" saat update</b></summary>

Ini terjadi kalau versi yang terpasang dibuat dari sumber lain, misalnya build sendiri dari Android Studio. Hapus aplikasi lama, lalu pasang APK dari halaman [Releases](https://github.com/ibnii/polinema_lms/releases).
</details>

<details>
<summary><b>Bagaimana memastikan APK-nya asli?</b></summary>

Setiap rilis menyertakan `SHA256SUMS.txt`. Cocokkan isinya dengan hasil `sha256sum PolinemaLMS.apk`. APK dibangun otomatis oleh GitHub Actions dari kode di repositori ini, dan pembaruan dari dalam aplikasi menolak APK yang tidak cocok.
</details>

## Membuat rilis

Rilis dibangun oleh GitHub Actions (`.github/workflows/release.yml`) saat tag versi dikirim.

1. Isi empat *secret* repositori (**Settings → Secrets and variables → Actions**), cukup sekali:

   | Secret | Isi |
   |---|---|
   | `RELEASE_KEYSTORE_BASE64` | Berkas keystore dalam base64 (`base64 -i polinema-release.jks`) |
   | `RELEASE_KEYSTORE_PASSWORD` | Password keystore |
   | `RELEASE_KEY_ALIAS` | Alias kunci |
   | `RELEASE_KEY_PASSWORD` | Password kunci |

2. Pastikan pemeriksaan di `main` hijau, lalu kirim tag: `git tag v2.2.0 && git push origin v2.2.0`.
3. APK, `SHA256SUMS.txt`, dan catatan rilis (diambil dari pesan commit) muncul di halaman Releases.

Simpan salinan keystore di luar laptop. Tanpa kunci yang sama, pengguna tidak bisa memperbarui aplikasi. Untuk membaca laporan crash versi rilis, unduh artefak `mapping-<tag>` dari halaman workflow (disimpan 90 hari) lalu jalankan `retrace mapping.txt crash.txt`.

---

<div align="center">

Dibuat oleh [Ibni Andarta](https://github.com/ibnii) · Proyek mahasiswa, **bukan aplikasi resmi** Politeknik Negeri Malang.

</div>
