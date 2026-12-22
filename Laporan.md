# Laporan pengerjaan todolist, 22 Desember 2026

**85 dari 110 poin selesai**, dirilis sebagai v2.2.0.
25 poin sisanya persis daftar "Lewati, perlu pemilik proyek" di `todolist.md`.

| | Sebelum | Sesudah |
|---|---|---|
| Unit test | 190 lolos | 281 lolos |
| Lint | 5 error, 54 peringatan | 0 error, 36 peringatan |
| Build rilis (R8) | tidak diperiksa | berhasil, 3,3 MB, dijalankan di AVD |
| Rangkaian test + lint + build debug | 36 detik | 23 detik (cache Gradle aktif) |

## Yang perlu kamu tahu dulu

1. **Belum diuji dengan akun dan server kampus asli.** Todolist melarangnya. Semua bukti di bawah memakai server kampus tiruan di laptop dan aplikasi terpisah bernama "LMS Demo". PolinemaLMS yang sudah terpasang di AVD, beserta datanya, tidak saya sentuh.
2. **Pasang pembaruannya di HP-mu lebih dulu.** Database naik ke versi 4. Perpindahan dari versi 1, 2, dan 3 lolos test, tetapi belum dicoba pada data aslimu.
3. **OkHttp tetap 4.12.0.** Dengan versi 5.5.1, satu test yang menjaga cookie SiAkad tidak bocor ke server lain gagal (`clearCookiesVisibleToRemovesDomainWideCookiesLeakedFromSiakad`), jadi perlu diteliti dulu. Sepuluh pembaruan lain lolos, termasuk Kotlin 2.5.0 dan Room 2.8.5.

## Perbaikan terpenting (P0)

| No | Sebelumnya | Sekarang |
|---|---|---|
| 1 | Kirim Final mengirim draft lama | Perubahan disimpan dulu; bila gagal, berhenti |
| 2 | Jawaban hilang saat layar diputar, data akun lama bisa tertulis setelah logout | Jawaban bertahan, juga setelah aplikasi dimatikan; logout menunggu semua pekerjaan selesai |
| 3 | Hasil tugas A bisa muncul di tugas B | Tiap tugas terpisah |
| 4 | Pengingat hilang bila deadline diundur, HP mati, atau Doze | Tetap tampil dengan sisa waktu sebenarnya |
| 5 | Tugas kelas 2D, 3D, 4D, 4G tersembunyi | Tampil |
| 6 | Halaman error Moodle dianggap "belum dikumpulkan" | Dianggap gagal cek, status lama bertahan |
| 90 | Tugas mendesak kalah antre dari tugas lama | Yang mendesak diperiksa dulu |
| 91 | Indentasi dan `**` pada kode rusak saat dikirim | Terkirim utuh, ada blok kode |

Rincian semua poin beserta nama test-nya ada di `todolist.md`, di bawah tiap poin yang dicentang.

## Bukti dari AVD

### Kirim Final (nomor 1, 2, 34)

Jawaban diubah, aplikasi dimatikan paksa, dibuka lagi, lalu langsung menekan Kirim Final.

| Jawaban diubah | Pulih setelah dimatikan | Peringatan sebelum keluar | Konfirmasi setelah tersimpan | Terkirim |
|---|---|---|---|---|
| ![](docs/laporan-2026-12-22/06-isian.png) | ![](docs/laporan-2026-12-22/08-dipulihkan.png) | ![](docs/laporan-2026-12-22/09-dialog-keluar.png) | ![](docs/laporan-2026-12-22/10-konfirmasi-final.png) | ![](docs/laporan-2026-12-22/11-terkirim-final.png) |

Catatan server tiruan: simpan lebih dulu, baru kirim final.

```text
10:13:04 POST /mod/assign/view.php                        (simpan)
10:13:12 GET  /mod/assign/view.php?id=101&action=submit
10:13:12 POST /mod/assign/view.php                        (kirim final)
```

### Notifikasi dan pengingat (nomor 4, 9, 51, 52, 79)

| Tugas baru | Pengingat dari WorkManager | Izin dimatikan |
|---|---|---|
| ![](docs/laporan-2026-12-22/22-notifikasi-tugas-baru.png) | ![](docs/laporan-2026-12-22/24-pengingat-deadline.png) | ![](docs/laporan-2026-12-22/21-notifikasi-mati.png) |

### Materi (nomor 14 sampai 17)

Judulnya "Modul Pertemuan 15" tanpa ekstensi, dan server memberi halaman perantara dulu. Berkasnya tetap terbuka di aplikasi. Setelah Batal ditekan, server mencatat `sambungan unduhan diputus klien`.

| Teks dosen tampil | PDF di aplikasi | Unduhan dengan Batal |
|---|---|---|
| ![](docs/laporan-2026-12-22/13-materi.png) | ![](docs/laporan-2026-12-22/14-pdf.png) | ![](docs/laporan-2026-12-22/15-unduhan.png) |

### Layar lain

| Beranda | Tugas (kelas 2D tampil) | Pencarian | Server mati |
|---|---|---|---|
| ![](docs/laporan-2026-12-22/03-beranda.png) | ![](docs/laporan-2026-12-22/04-tugas.png) | ![](docs/laporan-2026-12-22/29-pencarian.png) | ![](docs/laporan-2026-12-22/23-server-mati.png) |

| Pesan: jam dan nama | Nilai: baris baru terjaga | Presensi: satu semester gagal | Tentang: lisensi |
|---|---|---|---|
| ![](docs/laporan-2026-12-22/17-percakapan.png) | ![](docs/laporan-2026-12-22/18-nilai.png) | ![](docs/laporan-2026-12-22/19-presensi.png) | ![](docs/laporan-2026-12-22/25-tentang.png) |

Tangkapan lain (login, Pengaturan, tema gelap, layar diputar, logout) ada di `docs/laporan-2026-12-22/`.

## Cara memeriksanya

- Bug umumnya dibuktikan dengan test yang gagal dulu, baru diperbaiki. Untuk sebagian poin Gelombang 3 sampai 6, test ditulis setelah kodenya. Enam perbaikan di antaranya saya rusak sementara untuk memastikan test-nya mendeteksi. Dua test ternyata lemah dan sudah diperkuat.
- Perubahan yang murni tampilan (misalnya nomor 45, 46, 92, 94, 99) tidak punya test otomatis.
- Satu subagent (sekitar 286 ribu token, di bawah batas 400 ribu) meninjau hasilnya dan menemukan lima bug tambahan. Semuanya sudah diperbaiki dan diberi test:
  1. Berkas yang masih dibaca bisa tidak ikut terkirim final.
  2. Pilihan berkas atau pesan gagal unggah hilang saat membuka tugas lain.
  3. Materi yang diganti dosen tetap menampilkan versi lama.
  4. Data akun lama terbawa ke akun baru bila sesi hilang tanpa logout.
  5. Menyembunyikan satu tugas bisa membuang pengingat tugas lain yang tertunda.
- Uji di AVD juga menemukan hal kecil yang ikut dibetulkan: kolom tabel tidak sejajar, satu kartu tidak selebar layar, sisa kata "Anda", dan login yang membuka tab terakhir, bukan Beranda.

## Yang perlu dicoba di HP

- [ ] Perbarui dari versi terpasang; pastikan tidak perlu login ulang dan tema tidak berubah.
- [ ] Login, sinkron, dan buka satu tugas asli. Aplikasi kini menolak halaman yang tidak dikenali, jadi pastikan tidak muncul pesan "tidak dikenali".
- [ ] Pilih berkas dari HP dan dari Google Drive, lalu simpan sebagai draft. Unggah berkas hanya diuji lewat unit test.
- [ ] Buka materi PDF yang judulnya tanpa ekstensi.
- [ ] Kirim pesan Moodle, dan muat pesan lama.
- [ ] Buka Presensi, termasuk login ulang lewat password tersimpan.
- [ ] Tombol "Ingatkan 1 jam lagi" dan ekspor kalender sampai acaranya tersimpan. Di AVD, Google Calendar terbuka tetapi impornya tidak diselesaikan.
- [ ] Periksa apakah tanggal buka dan batas akhir tugas (nomor 35) tampil di halaman kampus asli.

## Yang dilewati

| Alasan | Nomor |
|---|---|
| Butuh akun nyata atau HP fisik | 87, 88, 89, 108, 110 |
| Keputusanmu | 58 (cadangan keystore), 74, 103 (lisensi repositori) |
| Menunggu data atau waktunya | 57, 85 (sebelum 21 Agustus 2027), 86 (sebelum 2 November 2027) |
| Terlalu besar tanpa ditinjau | 33, 42, 49, 62, 65, 67, 72 |
| Ide fitur baru | 75, 76, 77, 80, 81, 82, 83 |

**Nomor 58 sebaiknya segera:** `polinema-release.jks` hanya ada di folder proyek. Kalau hilang, pengguna tidak bisa memperbarui aplikasi.

## Sisa di laptop

Salinan pengaman tiap gelombang ada di `.superpowers/malam/` (16 MB, diabaikan git). Boleh dihapus setelah kamu puas dengan hasilnya.
