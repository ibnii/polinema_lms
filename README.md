<div align="center">

# PolinemaLMS

**Aplikasi Android untuk tugas, materi, nilai, dan pesan LMS Politeknik Negeri Malang.**
SiAkad, SPADA, dan Moodle dalam satu aplikasi, langsung dari HP-mu.

[![Unduh APK](https://img.shields.io/badge/Unduh-APK%20terbaru-3D5AFE?style=for-the-badge&logo=android&logoColor=white)](https://github.com/ibnii/polinema_lms/releases/latest/download/PolinemaLMS.apk)

[![Rilis terbaru](https://img.shields.io/github/v/release/ibnii/polinema_lms?label=versi&color=3D5AFE)](https://github.com/ibnii/polinema_lms/releases/latest)
[![Jumlah unduhan](https://img.shields.io/github/downloads/ibnii/polinema_lms/total?label=unduhan&color=3D5AFE)](https://github.com/ibnii/polinema_lms/releases)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)

<img src="docs/screenshots/beranda.png" width="240" alt="Beranda: kalender akademik dan tugas hari ini"> &nbsp;
<img src="docs/screenshots/tugas.png" width="240" alt="Tugas per mata kuliah"> &nbsp;
<img src="docs/screenshots/matkul.png" width="240" alt="Mata kuliah">

</div>

---

## Unduh dan pasang

1. **Unduh APK** dengan membuka tautan ini di HP Android:
   **[PolinemaLMS.apk (versi terbaru)](https://github.com/ibnii/polinema_lms/releases/latest/download/PolinemaLMS.apk)**
2. **Buka file `PolinemaLMS.apk`** dari notifikasi unduhan atau aplikasi *File*.
3. Kalau muncul *"Instal aplikasi tidak dikenal"*, ketuk **Setelan**, aktifkan **Izinkan dari sumber ini**, lalu kembali dan ketuk **Instal**.
4. Kalau **Play Protect** memberi peringatan, ketuk **Detail lainnya → Tetap instal**. Peringatan ini muncul karena aplikasi tidak dipasang dari Play Store.
5. Buka aplikasi, lalu **login dengan NIM dan password SiAkad**.

**Kebutuhan:** Android 8.0 (Oreo) atau lebih baru, dan koneksi internet untuk sinkronisasi.

### Memperbarui aplikasi

Aplikasi memberi tahu saat ada versi baru. Buka **Lainnya → Pembaruan Aplikasi** untuk mengunduh dan memasangnya langsung dari aplikasi. Data dan login tetap tersimpan. Catatan perubahan setiap versi ada di halaman [Releases](https://github.com/ibnii/polinema_lms/releases).

## Fitur

- **Beranda**: kalender akademik sebulan penuh dengan minggu kuliah, tanggal merah, dan titik di setiap tanggal tenggat. Ketuk tanggal untuk melihat tugasnya, atau lipat kalender jadi satu minggu. Di bawahnya ada tugas berikutnya dan yang terlewat.
- **Tugas**: satu kartu per mata kuliah, dengan batang yang menunjukkan tugas terkumpul dan terlewat. Kamu bisa mencari berdasarkan judul, mata kuliah, atau minggu (misalnya "minggu 8"), menyembunyikan tugas yang tidak perlu, dan mengekspor tenggat ke kalender HP.
- **Kumpulkan tugas dari HP**: tulis jawaban atau unggah file. Status *Draft* (amber) berarti belum dikirim final, *Terkumpul* (hijau) berarti sudah.
- **Mata kuliah dan materi**: petak warna per mata kuliah dengan keadaan tugasnya, dan materi 16 pertemuan. PDF, Excel, dan gambar bisa dibuka langsung di aplikasi, dan PDF tetap tajam saat diperbesar.
- **Nilai dan pesan**: nilai per mata kuliah, serta chat Moodle dengan dosen dan teman.
- **Presensi**: jam alpha, sakit, dan izin per semester dari SiAkad, lengkap dengan rincian per pertemuan.
- **Notifikasi**: pemberitahuan tugas baru dan pengingat menjelang tenggat. Waktunya bisa diatur.
- **Offline**: data yang terakhir dimuat tetap bisa dibuka tanpa internet.
- **Tema**: Sistem, Terang, Gelap, atau GitHub Dark.

## Privasi dan keamanan

- **Password tidak disimpan oleh aplikasi.** Password SiAkad hanya dipakai saat login. Kalau mau, kamu bisa menyimpannya di pengelola password HP-mu supaya Presensi bisa diperbarui tanpa mengetik ulang.
- **Data tetap di HP-mu.** Tugas, materi, nilai, dan presensi hanya tersimpan di perangkat dan dihapus saat logout. Sesi login disimpan terenkripsi.
- **Tanpa server perantara.** Aplikasi terhubung langsung ke situs Polinema (SiAkad, SPADA, dan Moodle). Selain itu hanya ke GitHub, untuk mengecek dan mengunduh pembaruan.

## Pertanyaan umum

<details>
<summary><b>Notifikasi tugas tidak muncul atau telat</b></summary>

Buka **Lainnya → Pengaturan** dan izinkan notifikasi. Di HP Xiaomi, Oppo, Vivo, Samsung, dan sejenisnya, matikan juga **optimasi baterai** untuk PolinemaLMS (panduannya ada di halaman Pengaturan). Tanpa itu, sistem bisa menghentikan pengecekan di latar belakang.
</details>

<details>
<summary><b>"Aplikasi tidak terpasang" saat update</b></summary>

Ini terjadi kalau aplikasi yang terpasang bukan berasal dari halaman Releases. Hapus aplikasi lama, lalu pasang APK dari halaman [Releases](https://github.com/ibnii/polinema_lms/releases).
</details>

<details>
<summary><b>Bagaimana memastikan APK-nya asli?</b></summary>

Unduh hanya dari halaman [Releases](https://github.com/ibnii/polinema_lms/releases) ini. Pembaruan dari dalam aplikasi diperiksa otomatis, dan APK yang tidak cocok ditolak.

Untuk memeriksa sendiri, cocokkan hasil `sha256sum PolinemaLMS.apk` dengan isi `SHA256SUMS.txt` di rilis yang sama.
</details>

## Lisensi

Kode aplikasi ini memakai [lisensi MIT](LICENSE): bebas dipakai, diubah, dan dibagikan selama pemberitahuan hak cipta dan teks lisensinya tetap disertakan. Font Nunito dan pustaka pihak ketiga mengikuti lisensinya masing-masing. Nama Politeknik Negeri Malang adalah milik pemiliknya dan tidak termasuk dalam lisensi ini.

---

<div align="center">

Dibuat oleh [Ibni Andarta](https://github.com/ibnii) · Proyek mahasiswa, **bukan aplikasi resmi** Politeknik Negeri Malang.

</div>
