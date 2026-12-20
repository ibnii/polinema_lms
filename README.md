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

1. **Unduh APK**: buka tautan ini di HP Android:
   **[github.com/ibnii/polinema_lms/releases/latest/download/PolinemaLMS.apk](https://github.com/ibnii/polinema_lms/releases/latest/download/PolinemaLMS.apk)**
   Versi lama dan catatan perubahan ada di halaman [Releases](https://github.com/ibnii/polinema_lms/releases).
2. **Buka file `PolinemaLMS.apk`** dari notifikasi unduhan atau aplikasi *File*.
3. Kalau muncul *"Instal aplikasi tidak dikenal"*, ketuk **Setelan**, aktifkan **Izinkan dari sumber ini** untuk browser/aplikasi file yang kamu pakai, lalu kembali dan ketuk **Instal**.
4. Kalau **Play Protect** memberi peringatan, ketuk **Detail lainnya → Tetap instal**. Peringatan ini muncul karena aplikasi tidak dipasang dari Play Store, bukan karena ada masalah.
5. Buka aplikasi, lalu **login dengan NIM dan password SiAkad**.

> **Update ke versi baru:** cukup unduh APK terbaru dari tautan yang sama dan pasang di atas versi lama. Data dan login tetap tersimpan.

**Kebutuhan:** Android 8.0 (Oreo) atau lebih baru, dan koneksi internet untuk sinkronisasi.

## Fitur

- **Beranda**: tugas dengan deadline terdekat beserta hitung mundurnya, ringkasan tugas hari ini/draft/baru, dan posisi minggu ke-N dari 16.
- **Tugas**: filter (Baru, Belum, Draft, Hari Ini, Terkumpul), pencarian, status yang diverifikasi langsung ke Moodle, dan tombol untuk menyembunyikan tugas lama.
- **Kumpulkan tugas dari HP**: Online Text dan Upload File, dengan status *Draft* (amber) dan *Terkumpul* (hijau) yang jelas.
- **Mata kuliah & materi**: 16 pertemuan per mata kuliah, dan materi PDF, Excel, atau gambar bisa dibuka langsung di aplikasi.
- **Nilai** per mata kuliah dan **Pesan Moodle** (chat dengan dosen & teman).
- **Notifikasi**: tugas baru (dicek berkala) dan pengingat menjelang deadline, bisa dengan alarm presisi.
- **Tetap bisa dibuka offline**: data terakhir tersimpan di HP.
- Tema terang & gelap, dan navigasi dengan menggeser layar antar tab.

## Privasi & keamanan

- **Tanpa server perantara.** Aplikasi berkomunikasi langsung dengan `siakad.polinema.ac.id`, `slc.polinema.ac.id`, dan `lmsslc.polinema.ac.id`, tidak lewat server lain.
- **Password tidak pernah disimpan.** Password SiAkad hanya dipakai sekali saat login. Yang disimpan hanya sesi login, dan sesi itu dienkripsi oleh Android Keystore.
- **Cookie hanya dikirim ke domain Polinema**, dan verifikasi sertifikat HTTPS selalu aktif.
- Semua data (tugas, materi, nilai) hanya tersimpan di HP-mu.

> Ini proyek mahasiswa dan **bukan aplikasi resmi** Politeknik Negeri Malang.

## Pertanyaan umum

<details>
<summary><b>Notifikasi tugas tidak muncul / telat</b></summary>

Buka **Lainnya → Pengaturan** dan izinkan notifikasi. Di HP Xiaomi, Oppo, Vivo, Samsung, dan sejenisnya, matikan juga **optimasi baterai** untuk PolinemaLMS (panduannya ada di halaman Pengaturan). Tanpa itu, sistem bisa menghentikan pengecekan di latar belakang.
</details>

<details>
<summary><b>"Aplikasi tidak terpasang" saat update</b></summary>

Ini terjadi kalau versi yang terpasang dibuat dari sumber lain (mis. build sendiri dari Android Studio). Hapus aplikasi lama, lalu pasang APK dari halaman Releases.
</details>

<details>
<summary><b>Bagaimana memastikan APK-nya asli?</b></summary>

Setiap rilis menyertakan `SHA256SUMS.txt`. Cocokkan dengan hasil `sha256sum PolinemaLMS.apk`. APK dibangun otomatis oleh GitHub Actions dari kode di repositori ini.
</details>

---

## Untuk pengembang

### Build dari source

Butuh Android Studio (JDK 17+ bawaan JBR) dan Android SDK 37.

```bash
git clone https://github.com/ibnii/polinema_lms.git
cd polinema_lms
./gradlew assembleDebug        # APK ada di app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # unit test
```

Teknologi: Kotlin, Jetpack Compose (Material 3), Room, WorkManager, OkHttp + Jsoup. Peta arsitektur ada di [`AGENTS.md`](AGENTS.md), panduan visual di [`DESIGN.md`](DESIGN.md).

### Membuat rilis

APK rilis dibangun dan diunggah otomatis oleh workflow [`.github/workflows/release.yml`](.github/workflows/release.yml) setiap kali tag versi di-push.

**Sekali saja: siapkan keystore penandatangan.** Simpan file `.jks` dan password-nya baik-baik. Kalau hilang, pengguna tidak bisa update tanpa menghapus aplikasi dulu.

```bash
keytool -genkeypair -v -keystore polinema-release.jks -alias polinema \
  -keyalg RSA -keysize 2048 -validity 10000
base64 -i polinema-release.jks | pbcopy   # salin isi keystore (macOS)
```

Lalu di GitHub, buka **Settings → Secrets and variables → Actions**, dan tambahkan:

| Secret | Isi |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | hasil `base64` file `.jks` |
| `RELEASE_KEYSTORE_PASSWORD` | password keystore |
| `RELEASE_KEY_ALIAS` | `polinema` (alias di atas) |
| `RELEASE_KEY_PASSWORD` | password key |

**Setiap rilis:**

```bash
git tag v1.0.0
git push origin v1.0.0
```

Workflow akan menjalankan test, membangun APK bertanda tangan, lalu membuat GitHub Release berisi `PolinemaLMS.apk`, `PolinemaLMS-v1.0.0.apk`, dan `SHA256SUMS.txt`. Tautan unduh di atas otomatis mengarah ke rilis terbaru. Rilis juga bisa dipicu manual dari tab **Actions → Rilis APK → Run workflow**.
