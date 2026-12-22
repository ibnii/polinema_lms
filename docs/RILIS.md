# Membuat rilis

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
