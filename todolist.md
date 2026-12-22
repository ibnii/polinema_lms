# Daftar Perbaikan PolinemaLMS

Hasil audit kode 22 Desember 2026 pada commit `bba475b`. 85 dari 110 poin sudah dikerjakan, lihat `Laporan.md`.

**Kondisi saat audit:** 190 unit test lolos. `lintDebug` gagal dengan 5 error dan 54 peringatan. APK rilis sekitar 3,3 MB.

**Cara membaca**

- Prioritas: **P0** bisa merugikan pengguna (salah kumpul, pengingat hilang), **P1** bug yang terasa, **P2** peningkatan, **P3** kerapian dan ide.
- Usaha: **S** di bawah setengah hari, **M** 1 sampai 2 hari, **L** lebih dari itu (perkiraan kasar).
- Bukti: **[test]** dibuktikan dengan test sementara, **[kode]** disimpulkan dari alur kode, **[cek]** perlu dipastikan di HP atau akun nyata.
- Path relatif terhadap `app/src/main/java/id/polinema/lms/`.

- Nomor adalah nama tetap, bukan urutan. Temuan putaran kedua memakai nomor 90 ke atas.

---

## Panduan untuk sesi yang mengerjakan

Pemilik proyek sedang tidur dan tidak bisa menjawab. Jangan berhenti untuk bertanya: pakai keputusan bawaan di bawah. Bila sebuah poin tetap buntu, tulis alasannya di "Catatan pengerjaan", lewati, lalu lanjut ke poin berikutnya.

### Aturan

1. Baca `AGENTS.md` dan `DESIGN.md` dulu. Aturannya tetap berlaku.
2. **Jangan `git add`, commit, push, membuat tag, atau membuat PR.** Semua perubahan dibiarkan di working tree untuk ditinjau pagi hari. Jangan pakai `git stash`, `git reset`, `git checkout`, atau `git clean`.
3. Jangan mengirim permintaan ke server kampus, jangan login, dan jangan memakai akun atau password siapa pun. Uji dengan MockWebServer dan HTML contoh.
4. Jangan menyentuh `polinema-release.jks`, `local.properties`, `.claude/`, dan `docs/mockups/`.
5. Kerjakan satu poin sampai selesai sebelum pindah. Untuk bug: tulis test yang gagal dulu, lalu perbaiki.
6. Periksa ulang kode sebelum mengubah. Nomor baris bergeser setelah perubahan pertama, dan poin [kode] bisa saja keliru. Bila keliru, catat dan lewati.
7. Jangan melemahkan atau menghapus test supaya lolos.

### Setelah tiap poin

- Jalankan test terkait. Centang poinnya (`[x]`) hanya bila test lolos, dan tambahkan satu baris: apa yang diubah dan nama test-nya.
- Bila hanya sebagian selesai, biarkan `[ ]` dan tulis sisanya.

### Setelah tiap gelombang

```bash
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew testDebugUnitTest lintDebug assembleDebug --continue
```

- Semua test harus lolos. Jumlah error lint tidak boleh bertambah, dan harus nol setelah nomor 60.
- Simpan salinan pengaman: salin `app/src`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, dan `todolist.md` ke `.superpowers/malam/gelombang-N/` (folder ini diabaikan git). Bila gelombang berikutnya rusak dan tidak bisa diperbaiki, pulihkan dari salinan itu.

### Urutan gelombang

| Gelombang | Poin | Catatan |
|---|---|---|
| 1 | 60, 90, 5, 6, 97, 91, 21, 31, 25, 28, 54 | Kecil, terpisah, mudah diuji |
| 2 | 4, 39, 12, 10, 9, 8, 7, 11, 95 | Sinkron dan pengingat. 7 butuh migrasi Room v4 beserta 63 |
| 3 | 2, 3, 1, 109, 13, 34, 32, 18 | ViewModel dan pengumpulan. Kerjakan 2 lebih dulu |
| 4 | 14, 15, 16, 17, 19, 30, 56, 40 | Materi dan berkas |
| 5 | 20, 22, 23, 24, 26, 27, 29, 92, 93, 94, 106, 107 | Pesan, Nilai, Presensi, Beranda |
| 6 | 37, 38, 98, 41, 55, 36, 43 sampai 48, 51, 52, 53, 96, 99, 100, 101, 102 | Performa, aksesibilitas, tampilan |
| 7 | 59, 61, 66, 104, 105, 68, 69, 70, 71, 73, 50 | Proyek dan kerapian |
| 8 | 64 | Dependensi, satu per satu. Kembalikan versi lama bila test, lint, atau `assembleRelease` gagal |
| 9 | 78, 79, 84, 35 | Hanya bila gelombang 1 sampai 8 selesai |

### Keputusan bawaan

- **1:** Kirim Final menyimpan perubahan dulu. Dialog konfirmasi final baru muncul setelah simpan berhasil. Bila gagal, berhenti dan tampilkan error.
- **4b:** bila beberapa pengingat terlewat sekaligus, tampilkan satu saja, dengan sisa waktu yang sebenarnya.
- **5:** bila ragu tugas itu milik kelas mana, tampilkan. Menyembunyikan tugas sendiri lebih merugikan daripada menampilkan tugas kelas lain.
- **7:** arsipkan setelah hilang dari 3 sinkron sukses berturut-turut **dan** minimal 24 jam. Jangan hitung respons kosong. Tugas arsip tidak tampil dan tidak diingatkan, dan kembali bila muncul lagi di SPADA.
- **8:** periksa ulang tugas Terkumpul tiap 24 jam selama deadline belum lewat.
- **12:** tugas tersembunyi tidak diingatkan. Ditampilkan lagi berarti diingatkan lagi. Jelaskan di pesan snackbar.
- **40:** batas 300 MB untuk berkas, buang yang paling lama tidak dipakai. Log dan cache halaman disimpan 180 hari.
- **50:** bawaan "Sistem" hanya untuk pemasangan baru. Pilihan pengguna lama tidak berubah.
- **60:** `CredManMissingDal` dikecualikan dengan alasan tertulis. Jangan mematikan aturan lint lain.
- **68, 70:** hanya bila test sudah menjaga perilakunya.
- **101:** sapaan "kamu", judul "Tentang", ejaan "izin".

### Lewati, perlu pemilik proyek

33, 42, 49, 57, 58, 62, 65, 67, 72, 74, 75, 76, 77, 80, 81, 82, 83, 85, 86, 87, 88, 89, 103, 108, 110. Alasannya: butuh akun nyata, HP fisik, data resmi, keputusan, atau perubahannya terlalu besar untuk dikerjakan tanpa ditinjau.

### Penutup

Perbarui `AGENTS.md` bila arsitektur berubah. Isi "Catatan pengerjaan" di akhir file: yang selesai, yang dilewati dan alasannya, hasil test terakhir, daftar hal yang perlu dicoba di HP, dan usulan pembagian commit. Lalu tanyakan izin commit di chat.

---

## P0: kerjakan dulu

- [x] **1. "Kirim Final" mengabaikan perubahan yang belum disimpan** · S · [kode]
  - Pengguna memilih berkas baru atau mengubah teks, lalu langsung menekan Kirim Final. Yang terkirim adalah draft lama di Moodle, dan setelah itu mungkin tidak bisa diubah lagi.
  - Lokasi: `feature/assignment/AssignmentViewModel.kt:374` (`requestConfirmFinal`) dan `:382` (`submitFinal`).
  - Perbaikan: bila ada `pendingFiles`, `removedFileNames`, atau `onlineTextEdited`, simpan dulu lalu kirim, atau tahan dengan pesan yang jelas.
  - Selesai bila: ada test bahwa kirim final tidak pernah berjalan selagi ada perubahan yang belum tersimpan.
  - Selesai: Kirim Final menyimpan dulu, dialog baru muncul bila berhasil. Test `sendFinalSavesTheEditedAnswerFirst`, `failedSaveStopsTheFinalSubmission`.

- [x] **2. ViewModel tidak pernah dibersihkan dan isian hilang saat layar diputar** · M · [kode]
  - Semua ViewModel dibuat dengan `remember { lazy { ... } }`, bukan lewat `ViewModelStore`. Akibatnya:
    - Jawaban yang sudah diketik dan berkas pilihan hilang saat rotasi, ganti ukuran font, atau tema sistem berganti.
    - `viewModelScope` tidak pernah dibatalkan, jadi sinkron lama tetap berjalan. Setelah logout, respons yang terlambat bisa menulis tugas akun lama ke database akun baru.
    - Unduhan pembaruan kehilangan layarnya bila pengguna keluar dari halaman Pembaruan.
  - Lokasi: `feature/navigation/PolinemaNavHost.kt:153-160`, `:251`, `:408`.
  - Perbaikan: pakai `viewModel(factory = ...)` dengan `ViewModelStoreOwner` per sesi login. Batalkan semua sinkron dan tunggu selesai sebelum database dikosongkan saat logout. Simpan draft teks per `cmid` supaya tahan terhadap proses yang dimatikan sistem.
  - Selesai: ViewModel disimpan per sesi login, tahan rotasi; logout membatalkan dan menunggu semua pekerjaan; jawaban yang diketik disimpan per tugas. Test `LogoutTest`, `typedAnswerSurvivesProcessDeath`.

- [x] **3. Hasil simpan atau berkas pilihan bisa masuk ke tugas yang salah** · S · [kode]
  - `saveDraft`, `submitFinal`, dan `addFilesFromUris` menulis hasilnya ke state tanpa memeriksa apakah tugas yang terbuka masih sama. Bila pengguna pindah ke tugas B saat unggahan tugas A belum selesai, detail A tampil di layar B. Berkas yang lama dibaca juga bisa menempel ke tugas B.
  - Lokasi: `feature/assignment/AssignmentViewModel.kt:264`, `:340`, `:405`.
  - Perbaikan: cocokkan `cmid` sebelum menulis state dan pakai `_state.update`. Pilihan lain: satu ViewModel per tugas (terselesaikan bersama nomor 2).
  - Selesai: hasil hanya ditulis bila tugasnya masih terbuka. Test `resultOfAnotherAssignmentIsNotShownHere`.

- [x] **4. Pengingat deadline bisa hilang** · M · [test]
  - **a. Deadline diundur, pengingat tidak muncul lagi.** Kunci log hanya berisi cmid dan jarak pengingat (`due_<cmid>_24h`), jadi pengingat untuk deadline baru dianggap sudah terkirim. Lokasi: `core/notification/DeadlineReminderScheduler.kt:24`. Perbaikan: masukkan waktu deadline ke dalam kunci.
  - **b. Pengingat yang tertunda Doze ikut terhapus.** `rescheduleAll` membatalkan semua pekerjaan, lalu hanya memasang yang waktunya belum lewat. Pengingat yang seharusnya sudah tampil tetapi masih ditahan sistem hilang tanpa jejak. Hal yang sama terjadi setelah HP mati melewati waktu pengingat. Lokasi: `:41-65` dan `:95`. Perbaikan: bila waktu pengingat sudah lewat, belum tercatat terkirim, dan deadline belum lewat, tampilkan segera.
  - **c. Dicatat terkirim walau izin notifikasi mati.** `notifyDeadline` berhenti diam-diam, lalu log tetap ditulis. Lokasi: `core/notification/DeadlineNotifier.kt:29-30`. Perbaikan: catat hanya bila notifikasi benar-benar ditampilkan.
  - **d. Isi pesan bisa salah.** Judul memakai jarak pengingat, bukan sisa waktu sebenarnya, sehingga pengingat yang terlambat tetap menulis "24 jam menuju deadline". Lokasi: `core/notification/NotificationHelper.kt:97`.
  - Selesai: a: kunci memuat waktu deadline; b: pengingat terlewat ditampilkan sekali per tugas; c: dicatat hanya bila tampil; d: judul memakai sisa waktu sebenarnya. Test `ReminderDeliveryTest`.

- [x] **5. Tugas untuk kelas 2D, 3D, 4D, dan 4G bisa disembunyikan** · S · [test]
  - Token itu dianggap bukan nama kelas (maksudnya "gambar 3D" atau "jaringan 4G"). Untuk mahasiswa TI-2D, tugas "TI-2D dan TI-2E" dinilai milik kelas lain. Untuk TI-2A, kasus yang sama dinilai benar. Tugas yang salah nilai ini juga tidak diingatkan.
  - Lokasi: `core/domain/CourseFilter.kt:11`, `:90-102`, `:104-120`.
  - Perbaikan: jangan buang token bila didahului kode prodi (`TI-2D`) atau sama dengan kelas pengguna.
  - Selesai: token didahului kode prodi atau sama dengan kelas pengguna dianggap kelas. Test `classNamesThatLookLikeDimensionsAreStillClasses`.

- [x] **6. Halaman error Moodle dianggap "Belum dikumpulkan, sudah diverifikasi"** · S · [test]
  - Hanya HTTP 429 dan 5xx yang ditolak. Halaman 403, 404, login, atau struktur yang tidak dikenal menghasilkan `PENDING` dan tersimpan sebagai hasil sah, sehingga status Draft bisa tertimpa.
  - Lokasi: `core/scraper/MoodleAssignStatusScraper.kt:28-30` dan `:69-71`. Layar detail punya masalah serupa lewat `AssignmentViewModel.persist` (`:196`).
  - Perbaikan: wajibkan penanda halaman tugas. Bila tidak ada, lempar `ScraperParseException` dan pertahankan status lama. `fetchMoodleResponse` juga perlu memeriksa ulang halaman login setelah sesi diperbarui (`core/network/SessionCoordinator.kt:140`).
  - Selesai: halaman tanpa penanda tugas, HTTP gagal, dan login berulang kini error sehingga status lama bertahan. Test `rejectsPagesThatAreNotAnAssignment`, `loginPageAfterRefreshIsAnErrorNotContent`.

- [x] **90. Jatah pengecekan Moodle habis untuk tugas lama yang sudah terlewat** · S · [test]
  - Kandidat diurutkan dari deadline paling awal, jadi tugas terlewat yang paling tua selalu didahulukan. Pada test dengan 12 tugas terlewat dan 1 tugas bertenggat 1 jam lagi, penyegaran manual memeriksa 10 tugas terlewat dan tidak pernah memeriksa yang mendesak. Akibatnya, tugas yang sudah dikumpulkan lewat web bisa tetap tampil belum terkumpul dan terus diingatkan.
  - Lokasi: `core/domain/TaskSyncEngine.kt:156-164`.
  - Perbaikan: tugas baru, lalu yang belum lewat dari tenggat terdekat, lalu yang terlewat dari yang terbaru. Tugas terlewat lama cukup diperiksa sekali sehari.
  - Selesai: urutan cek baru: tugas baru, mendesak, tanpa batas, lalu terlewat terbaru; terlewat > 7 hari dicek sekali sehari. Test `urgentTaskIsVerifiedBeforeOldOverdueOnes`, `longOverdueTasksAreCheckedOncePerDay`.

- [x] **91. Jawaban berisi kode program rusak saat dikirim** · M · [test]
  - Indentasi setiap baris dibuang, dan `**` dianggap huruf tebal. `x ** 2 ** 3` terkirim sebagai "x <strong> 2 </strong> 3", dan `char **a, **b;` kehilangan tanda bintangnya. Python tanpa indentasi tidak bisa dijalankan.
  - Lokasi: `core/scraper/MoodleRichText.kt:150`, `:157-158`, `:176-178`.
  - Perbaikan: pertahankan spasi di awal baris, tolak penanda tebal atau miring yang menempel ke spasi, dan dukung blok kode dengan tiga backtick menjadi `<pre>`. Tambahkan contohnya di teks bantuan isian.
  - Selesai: indentasi dipertahankan, penanda yang menempel ke spasi ditolak, blok tiga backtick jadi `<pre>`. Test `operatorsAreNotMistakenForEmphasis`, `leadingSpacesSurviveSendingAndReopening`, `fencedBlockBecomesPreAndRoundTrips`.

---

## P1: bug yang terasa

### Sinkronisasi dan notifikasi

- [x] **7. Tugas yang dihapus dosen tidak pernah hilang** · M · [kode]
  - `mergeFromSpada` dan `upsertCourses` hanya menambah atau memperbarui. Tugas yang ditarik dan matkul semester lama tetap tampil serta tetap diingatkan.
  - Lokasi: `core/database/Daos.kt:50-68`, `core/domain/TaskSyncEngine.kt:97`.
  - Perbaikan: tandai yang tidak ada di beberapa sinkron sukses berturut-turut, lalu arsipkan. Jangan langsung hapus, karena respons SPADA bisa tidak lengkap.
  - Selesai: arsip setelah hilang dari 3 sinkron dan 24 jam (Room v4). Test `withdrawnTaskIsArchivedOnlyAfterThreeSyncsAndADay`, `emptyOrInterruptedAbsenceDoesNotArchive`, `coursesMissingFromSpadaAreArchivedToo`.

- [x] **8. Status "Terkumpul" tidak pernah dicek ulang** · S · [test]
  - Bila dosen mengembalikan tugas ke draft atau meminta revisi, aplikasi tetap menulis Terkumpul dan tidak mengingatkan, sampai pengguna membuka detail tugasnya.
  - Lokasi: `core/domain/TaskReconciler.kt:43-50`, `core/domain/TaskSyncEngine.kt:157`.
  - Perbaikan: beri masa berlaku, misalnya 24 jam, untuk tugas yang deadline-nya belum lewat.
  - Selesai: status Terkumpul dicek ulang tiap 24 jam selama deadline belum lewat. Test `submittedTaskIsRecheckedDailyUntilItsDeadline`.

- [x] **9. Menyegarkan dari tab Matkul menelan notifikasi tugas baru** · S · [kode]
  - Hasil `syncTasks` dibuang padahal tugas baru sudah dicatat "diberitahukan", dan pengingat tidak dijadwalkan ulang. Beranda dan Tugas melakukannya dengan benar.
  - Lokasi: `feature/courses/CoursesViewModel.kt:146-150`.
  - Perbaikan: satukan "sinkron, beri tahu, jadwalkan" dalam satu fungsi untuk ketiga ViewModel dan worker.
  - Selesai: semua layar dan worker memakai `TaskSyncRunner`. Test `syncNotifiesNewTasksAndSchedulesTheirReminders`.

- [x] **10. Tugas baru bisa tidak pernah diberitahukan bila proses mati di tengah sinkron** · S · [kode]
  - Daftar tugas baru hanya ada di memori (`pendingNewCmids`), sedangkan tugasnya sudah tersimpan. Pencatatan "terkirim" juga dilakukan sebelum notifikasi tampil.
  - Lokasi: `core/domain/TaskSyncEngine.kt:51`, `:140`, `:189-198`.
  - Selesai: tugas baru dihitung dari database dan baru dicatat setelah notifikasinya tampil. Test `newTaskSurvivesProcessDeathBeforeNotification`, `newTaskIsReportedLaterWhenItsNotificationCouldNotBeShown`.

- [x] **11. Sinkron latar yang rusak tidak pernah diketahui pengguna** · M · [kode]
  - Bila struktur SPADA berubah atau sesi gagal, worker selesai dengan `success` tanpa jejak. `KEY_LAST_SYNC_STATUS` hanya pernah berisi "OK" dan tidak dibaca di mana pun. Ini bertentangan dengan prinsip ke-4 di `PRODUCT.md`.
  - Lokasi: `core/notification/NewTaskWorker.kt:43-54`.
  - Perbaikan: simpan alasan gagal, tampilkan di Beranda dan Pengaturan, dan beri satu notifikasi bila gagal lebih dari 24 jam.
  - Selesai: alasan gagal disimpan (`SyncHealth`), tampil di Beranda dan Pengaturan, satu notifikasi bila lebih dari 24 jam. Test `failedBackgroundSyncIsRecordedAndClearedBySuccess`, `syncFailingForMoreThanADayIsNotifiedOnce`.

- [x] **12. Tugas yang disembunyikan tetap diingatkan** · S · [kode]
  - `rescheduleAll` tidak membaca `HiddenTasks`. Putuskan perilakunya, lalu tulis di layar.
  - Selesai: tugas tersembunyi tidak diingatkan, dan dijelaskan di snackbar. Test `hiddenTasksAreNotRemindedUntilShownAgain`.

- [x] **13. Deep link terbuka lagi setelah rotasi** · S · [kode]
  - `onCreate` selalu membaca ulang intent, jadi tugas dari notifikasi terbuka kembali walau sudah ditutup.
  - Lokasi: `MainActivity.kt:23-24`. Perbaikan: baca hanya bila `savedInstanceState == null`.
  - Selesai: intent hanya dibaca saat Activity baru dibuat.

- [x] **95. Pengecekan status di Moodle berjalan tanpa tanda, dan kegagalannya tidak ditampilkan** · S · [kode]
  - Tulisan "Memeriksa status di Moodle…" tampil saat daftar SPADA diambil, lalu hilang tepat ketika pengecekan Moodle dimulai. `failedVerificationCount` dihitung tetapi tidak dibaca di mana pun.
  - Lokasi: `feature/tasks/TasksScreen.kt:179`, `core/domain/TaskSyncEngine.kt:208`.
  - Selesai: tanda pengecekan mengikuti proses sebenarnya dan jumlah gagal ditampilkan. Test `reportsVerificationProgressAndFailures`.

- [x] **97. Tanggal yang tidak terbaca berubah jadi "Tanpa batas"** · S · [test] untuk parser, [cek] untuk format server
  - Singkatan seperti "Agt" dan "Sept" menghasilkan `null`. Tugasnya lalu tampil tanpa batas waktu dan tidak pernah diingatkan, padahal teks aslinya ada di `deadlineRaw`.
  - Lokasi: `core/domain/DateUtils.kt:25-38`, `core/ui/components/TaskCards.kt:338`.
  - Perbaikan: lengkapi singkatan (agt, ags, sept, nop, peb). Bila tetap gagal, tampilkan teks asli dan beri tanda bahwa pengingat tidak aktif.
  - Selesai: singkatan bulan ditambah; tanggal yang tetap tidak terbaca tampil apa adanya dengan tanda tanpa pengingat. Test `parsesLessCommonIndonesianMonthAbbreviations`, `unreadableDeadlineIsReportedInsteadOfHidden`.

### Materi dan berkas

- [x] **14. Materi PDF sering tidak terbuka di dalam aplikasi** · M · [test] untuk jenis berkas, [cek] untuk respons Moodle
  - Nama berkas diambil dari judul aktivitas ("Modul Pertemuan 3") yang biasanya tanpa ekstensi, sehingga dianggap `OTHER` dan dilempar ke aplikasi lain sebagai `*/*`.
  - Lokasi: `feature/courses/CourseDetailScreen.kt:239-243` (cabang `RESOURCE`), `feature/courses/CoursesViewModel.kt:270-287`.
  - Perbaikan: tentukan nama dan jenis dari `Content-Disposition`, URL akhir, atau `Content-Type`. Tangani juga resource yang menampilkan halaman perantara HTML.
  - Selesai: nama dan jenis dari `Content-Disposition`, URL akhir, `Content-Type`, lalu isi berkas; halaman perantara diikuti. Test `pdfWithoutExtensionOpensInsideTheApp`, `fileNameComesFromTheServerNotTheActivityTitle`, `findsTheFileBehindAnIntermediateResourcePage`.

- [x] **15. Teks dari dosen di halaman matkul tidak tampil** · S · [kode]
  - `descriptionHtml`, `summaryHtml`, dan `competencies` sudah diambil tetapi tidak dipakai layar mana pun. Aktivitas label muncul sebagai baris "INFO / Aktivitas N" yang tidak bereaksi saat ditekan.
  - Lokasi: `feature/courses/CourseDetailScreen.kt` (`ActivityItemRow`).
  - Selesai: ringkasan pertemuan, deskripsi, dan label dosen tampil sebagai teks. Test `lecturerLabelsAreTextAndEmptySummariesTakeNoSpace`.

- [x] **16. Bilah loading berputar terus setelah gagal membuka materi** · S · [kode]
  - `statusMessage` dipakai untuk "sedang memuat" dan juga pesan gagal, dan pesan gagal tidak pernah dihapus.
  - Lokasi: `feature/courses/CourseDetailScreen.kt` (blok `state.isLoading || state.statusMessage != null`), `feature/courses/CoursesViewModel.kt:253`, `:262`, `:292`.
  - Selesai: pemuatan dan pesan gagal dipisah; pesan bisa ditutup. Test `failureShowsANoticeAndStopsTheProgressBar`.

- [x] **17. Unduhan tidak bisa dibatalkan dan tanpa progres** · M · [kode]
  - Panggilan OkHttp yang memblokir tidak ikut batal saat pengguna keluar, padahal batasnya 200 MB. Mengetuk dua kali memulai dua unduhan ke berkas `.part` yang sama.
  - Lokasi: `core/network/PolinemaHttpClient.kt:209-280`.
  - Selesai: progres, tombol batal, dan satu unduhan per berkas. Test `cancellingStopsTheTransferQuicklyAndLeavesNoFile`, `doubleTapDownloadsOnceAndCancelWorks`.

- [x] **18. Berkas yang gagal dibaca saat dipilih hilang tanpa pesan** · S · [kode]
  - Lokasi: `feature/assignment/AssignmentViewModel.kt:258` (`?: continue`).
  - Selesai: berkas yang gagal dibaca disebutkan namanya. Test `unreadableFileIsReportedAndReadableOnesAreKept`.

- [x] **19. Penampil berkas rapuh terhadap berkas rusak atau besar** · S · [kode]
  - Gambar rusak membuat indikator berputar selamanya, dan gambar yang sangat panjang hanya dikecilkan berdasarkan lebar.
  - PDF dibuka di main thread sambil membaca ukuran semua halaman. Kegagalan merender satu halaman tidak ditangkap.
  - Lokasi: `feature/viewer/FileViewerScreen.kt` (`PdfViewer`, `ImageViewer`), `core/viewer/PdfDocumentHolder.kt:29`, `:55`.
  - Selesai: gambar rusak atau sangat panjang dan PDF rusak ditangani, PDF dibuka di latar. Test `veryTallImagesAreScaledByPixelCount`.

### Pesan Moodle

- [x] **20. Percakapan terbuka di pesan paling lama** · S · [kode]
  - Pesan diurutkan dari yang terlama, dan daftar tidak pernah digulir ke bawah saat dibuka atau setelah mengirim. Perbaikan: `reverseLayout` atau gulir ke pesan terakhir.
  - Lokasi: `feature/chat/ChatScreens.kt:264`.
  - Selesai: daftar dibalik, terbuka di pesan terbaru.
- [x] **21. Baris baru di pesan dan umpan balik nilai hilang** · S · [test]
  - `htmlToReadableText` menyisipkan `\n`, lalu `Jsoup.text()` meratakannya jadi spasi.
  - Lokasi: `core/scraper/MoodleUrlSecurity.kt:46-55`. Perbaikan: pakai `wholeText()`.
  - Selesai: `htmlToReadableText` memakai `wholeText()`. Test `readableTextKeepsLineBreaks`.
- [x] **22. Pesan bisa muncul di percakapan yang salah** · S · [kode]
  - Bila pengguna pindah percakapan saat pengiriman berjalan, pesan ditambahkan ke percakapan yang sedang terbuka dan drafnya ikut terhapus. Teks yang diketik selama pengiriman juga hilang.
  - Lokasi: `feature/chat/ChatViewModel.kt:76-85`.
  - Selesai: hasil kirim mengikuti percakapannya, teks yang diketik belakangan tetap ada. Test `sentMessageStaysInItsOwnConversation`, `textTypedWhileSendingIsKept`.
- [x] **23. Percobaan ulang otomatis bisa mengirim pesan dua kali** · S · [kode]
  - Respons yang tidak terbaca memicu pengiriman ulang walau pesannya mungkin sudah masuk. Lokasi: `core/scraper/MoodleChatScraper.kt:88-93`.
  - Selesai: kirim tidak diulang bila jawabannya tidak terbaca. Test `unreadableAnswerIsNotSentAgain`, `rejectedSesskeyIsRetriedBecauseNothingWasSent`.
- [x] **24. Jam pesan dan nama pengirim di grup tidak tampil** · S · [kode]
  - Selesai: jam, pemisah hari, dan nama pengirim di grup. Test `ChatTimeTest`, `messagesCarryTheSenderName`.

### Layar lain

- [x] **25. Beranda selalu menulis paling banyak "4 tugas sudah terkumpul"** · S · [test]
  - Jumlah dihitung dari daftar yang sudah dipotong `take(4)`. Lokasi: `feature/dashboard/DashboardViewModel.kt:112` dan `:188`.
  - Selesai: jumlah dihitung dari seluruh daftar. Test `submittedCountIsNotCappedByThePreviewList`.
- [x] **26. Beranda tidak memperbarui diri selama terbuka** · S · [kode]
  - Tidak ada detak per menit seperti di Tugas dan Matkul, jadi tugas yang baru lewat tenggat tidak pindah ke Terlewat. Sinkron otomatis juga hanya terjadi saat ViewModel dibuat, bukan saat aplikasi dibuka lagi.
  - Lokasi: `feature/dashboard/DashboardViewModel.kt:167`, `:203`.
  - Selesai: Beranda berdetak tiap menit dan menyegarkan saat aplikasi dibuka lagi.
- [x] **27. Tombol kembali sistem di detail nilai menutup seluruh halaman Nilai** · S · [kode]
  - Panah di layar kembali ke daftar, tetapi gestur kembali tidak. Lokasi: `feature/grades/GradesScreen.kt`. Perbaikan: `BackHandler` atau rute sendiri.
  - Selesai: gestur kembali menutup rincian dulu.
- [x] **28. Gangguan SiAkad ditampilkan sebagai "NIM atau password salah"** · S · [kode]
  - Halaman pemeliharaan dengan HTTP 200 tidak bisa dibaca sebagai JSON, lalu dianggap password salah. Lokasi: `core/scraper/SiakadScraper.kt:48-60`.
  - Selesai: jawaban yang bukan JSON login dilaporkan sebagai gangguan SiAkad. Test `maintenancePageIsNotReportedAsWrongPassword`.
- [x] **29. Gagal memuat detail tugas atau nilai tanpa tombol "Coba lagi"** · S · [kode]
  - Detail tugas tanpa cache, detail matkul, Nilai, dan Pesan hanya menampilkan teks error. `SyncErrorCard` sudah tersedia untuk dipakai ulang.
  - Selesai: `SyncErrorCard` dengan tombol Coba lagi di semua layar itu.
- [x] **92. Form password Presensi bisa tertutup keyboard** · S · [kode]
  - Kolomnya tidak bisa digulir dan tidak memakai `imePadding`, jadi tombol "Lihat Presensi" bisa tidak terjangkau di layar kecil atau font besar. Lokasi: `feature/presensi/PresensiScreen.kt:456`.
  - Selesai: form bisa digulir dan menyesuaikan keyboard.
- [x] **93. Satu semester gagal membatalkan seluruh Presensi** · S · [kode]
  - Semua semester diambil bersamaan, dan satu kegagalan membuang hasil lainnya. Lokasi: `core/scraper/SiakadPresensiScraper.kt:113-117`. Perbaikan: tandai semester itu "Data tidak tersedia" (layar sudah mendukungnya) dan pakai data cache bila ada. Sesi berakhir tetap harus dilempar.
  - Selesai: semester yang gagal memakai data tersimpan atau ditandai tidak tersedia. Test `oneFailingSemesterDoesNotDiscardTheOthers`, `serverErrorInOneSemesterIsMarkedUnavailable`.
- [x] **94. Detail tugas, detail matkul, Nilai, dan Pesan tidak bisa disegarkan manual** · S · [kode]
  - Selama 2 menit data dianggap baru, jadi keluar lalu masuk lagi tidak memuat ulang. Setelah mengumpulkan lewat web, pengguna harus menunggu. Tambahkan tarik untuk menyegarkan. Isian yang belum disimpan tidak boleh hilang.
  - Selesai: tarik untuk menyegarkan di detail tugas, matkul, Nilai, dan daftar Pesan; tombol di percakapan.

---

## P2: peningkatan

### Pengumpulan tugas

- [x] **30. Berkas unggahan dimuat seluruhnya ke memori** · M · [kode]. Beberapa berkas 50 MB berisiko kehabisan memori. Alirkan dari `Uri` atau salinan di cache. Lokasi: `PendingFile`, `UploadFileInput`, `MultipartFilePart`, `ProgressRequestBody`.
  - Selesai: berkas disalin ke `cache/uploads` dan dialirkan saat unggah. Test `unreadableFileIsReportedAndReadableOnesAreKept`, `recoversWhenSesskeyExpiresMidUploadAndRestartsWithFreshDraftArea`.
- [x] **31. Error validasi Moodle bisa terlewat** · S · [test] untuk pembacanya, [cek] untuk halaman asli. Hanya elemen error pertama yang dibaca. Bila kosong, error di isian lain tidak terdeteksi dan layar menulis "tersimpan". Lokasi: `core/scraper/MoodleSubmitScraper.kt:302-309`.
  - Selesai: semua wadah error dibaca, bukan hanya yang pertama. Test `findsValidationErrorBehindAnEmptyPlaceholder`.
- [x] **32. Kirim final belum memulihkan sesi yang habis** · S · [kode]. Simpan draft sudah, `submitFinal` belum. Lokasi: `core/scraper/MoodleSubmitScraper.kt:223`.
  - Selesai: sesi yang habis dipulihkan sekali. Test `finalSubmissionRecoversFromExpiredSesskey`.
- [ ] **33. Unggahan berhenti bila aplikasi dimatikan sistem** · L. Pertimbangkan WorkManager dengan foreground service dan notifikasi progres.
- [x] **34. Peringatan sebelum meninggalkan isian yang belum disimpan** · S.
  - Selesai: dialog sebelum keluar bila ada isian yang belum disimpan.
- [x] **35. Tampilkan batas akhir (cut-off) dan tanggal buka tugas** · S · [cek]. Saat ini hanya batas waktu yang dibaca.
  - Selesai: batas akhir dan tanggal buka tampil di detail tugas. Test `readsCutoffAndOpeningDates`. Label di halaman kampus yang asli belum dicek.
- [x] **36. Isian teks tertutup keyboard** · S · [cek]. Layar detail tugas tidak memakai `imePadding`, sedangkan Login dan Pesan memakainya.
  - Selesai: `imePadding` di detail tugas.

### Performa dan penyimpanan

- [x] **37. Hitung mundur menggambar ulang terlalu banyak** · S · [kode]. Setiap `TaskRow` berdetak per detik dalam 48 jam terakhir walau hanya menampilkan menit. Di detail tugas, seluruh kolom ikut dihitung ulang. Pisahkan teks hitung mundur jadi composable sendiri. Lokasi: `core/ui/components/TaskCards.kt:73`, `:272`.
  - Selesai: daftar berdetak per menit; hanya `LiveCountdown` yang per detik. Test `rowsTickPerMinuteAndOnlyBigCountdownTicksPerSecond`.
- [x] **38. HTML diurai di main thread** · S · [kode]. `RichHtmlView` memanggil parser di dalam `remember`, bertentangan dengan aturan 10 di `AGENTS.md`. Lokasi: `core/ui/components/RichHtmlView.kt:64`.
  - Selesai: parsing di `Dispatchers.Default` dengan cache kecil.
- [x] **39. Semua pengingat dipasang ulang setiap sinkron** · M · [kode]. Setiap 15 menit semuanya dibatalkan lalu dibuat lagi. Bandingkan dengan yang sudah terpasang dan ubah yang berbeda saja. Kerjakan bersama nomor 4.
  - Selesai: hanya pengingat yang berubah yang dipasang ulang. Test `unchangedRemindersKeepTheirScheduledWork`.
- [x] **40. Cache tidak punya batas** · S · [kode]. `downloads/`, `inline_images/`, `page_cache`, `notification_logs`, dan `wrong_class_at_*` tumbuh terus sampai logout. Tambahkan batas ukuran atau umur, plus tombol "Hapus cache" di Pengaturan.
  - Selesai: `CacheJanitor`: 300 MB, 180 hari, tombol Hapus cache. Test `oldestFilesAreRemovedFirstAndUnsentAnswersSurvive`.
- [x] **41. Kerja berat di main thread saat mulai dan logout** · S · [kode]. Tema dan sesi didekripsi Keystore di `onCreate`, dan berkas akun dihapus di main thread. Tema tidak rahasia, jadi cukup di SharedPreferences biasa. Lokasi: `MainActivity.kt:28`, `feature/settings/SettingsViewModel.kt:68`.
  - Selesai: tema di SharedPreferences biasa, sesi dibaca di latar, berkas dihapus di luar main thread. Test `ThemeStoreTest`.
- [ ] **42. Ukur startup dan scroll** · M. `baseline-prof.txt` masih berupa wildcard. Buat modul Macrobenchmark dan hasilkan profil dari pemakaian nyata.

### Aksesibilitas dan tampilan

- [x] **43. Kontras di tema Terang di bawah 4,5:1** · S · dihitung dari `Color.kt`. Pil Terkumpul 4,36. Monogram matkul: emerald 3,80, slate 3,83, rose 3,93, blue 4,01, amber 4,08, teal 4,14. Teksnya kecil (11 sampai 13 sp).
  - Selesai: warna digelapkan sampai minimal 4,6:1, `DESIGN.md` disesuaikan. Test `smallTextIsReadableInEveryTheme`.
- [x] **44. Pesan status tidak dibacakan TalkBack** · S · [kode]. Tidak ada `liveRegion` di aplikasi. Prioritaskan hasil simpan dan kirim tugas serta error login.
  - Selesai: `liveRegion` di hasil simpan, error login, dan kartu error.
- [x] **45. Hasil simpan muncul di atas, tombolnya di bawah** · S · [kode]. Pada tugas dengan instruksi panjang, pesan gagal berada di luar layar. Gulir ke pesan atau pakai snackbar.
  - Selesai: layar bergulir ke pesan hasil simpan atau kirim.
- [x] **46. Baris pengingat terbaca sebagai dua kontrol** · S · [kode]. Baris dan `Checkbox` sama-sama bisa ditekan. Pakai `Modifier.toggleable`. Lokasi: `feature/settings/SettingsScreen.kt`.
  - Selesai: `Modifier.toggleable` di baris pengingat.
- [x] **47. Hitung mundur di detail tugas dibacakan mentah** · S · [kode]. `NextUpCard` sudah punya deskripsi untuk pembaca layar, layar detail belum.
  - Selesai: dibacakan sebagai kalimat "Sisa ...".
- [x] **48. Gambar di dalam daftar dan tabel instruksi hilang** · M · [kode]. Hanya teks alternatifnya yang tersisa, dan daftar bertingkat diratakan. Lokasi: `core/viewer/HtmlBlocks.kt:72`, `:111`, `:148`.
  - Selesai: daftar bertingkat dan gambar di daftar atau tabel tampil. Test `nestedListsKeepTheirLevelAndImagesInsideAreShown`, `imagesInsideTableCellsFollowTheTable`.
- [ ] **49. Dukungan tablet dan layar lebar** · M. Hanya Matkul yang menyesuaikan jumlah kolom. Batasi lebar konten dan pertimbangkan navigation rail.
- [x] **50. Tema bawaan mengikuti sistem** · S. Saat ini bawaannya Terang. Ini keputusan desain.
  - Selesai: pemasangan baru mengikuti sistem, pengguna lama tidak berubah. Test `freshInstallFollowsTheSystem`, `existingUserKeepsTheirThemeAndTheOldStoreIsReadOnce`.
- [x] **51. Ikon notifikasi sendiri** · S · [kode]. Masih memakai ikon bawaan Android, dan isi notifikasi menulis "Status: PENDING". Pakai ikon merek dan "Belum dikumpulkan". Lokasi: `core/notification/NotificationHelper.kt:67`, `:81`, `:99`, `:104`.
  - Selesai: ikon merek `ic_notification` dan status berbahasa Indonesia. Test `lateReminderSaysHowMuchTimeIsReallyLeft`.
- [x] **52. Status izin notifikasi di Pengaturan** · S. Izin hanya diminta sekali setelah login. Tampilkan statusnya dan sediakan tombol untuk mengaktifkan.
  - Selesai: status dan tombol "Aktifkan notifikasi" di Pengaturan.
- [x] **53. Pesan error jaringan masih teknis dan berbahasa Inggris** · S · [kode]. `e.message` ditampilkan apa adanya. Buat satu pemeta error untuk offline, timeout, sesi habis, dan server sibuk.
  - Selesai: pemeta error `UserErrors` dipakai semua layar. Test `UserErrorsTest`.

- [x] **96. Kalender tidak menyebut status tugas ke pembaca layar** · S · [kode]. TalkBack hanya membaca "3 tugas", sedangkan warna titik membedakan belum, terkumpul, dan terlewat. Lokasi: `core/ui/components/AcademicMonthCalendar.kt:172-177`.
  - Selesai: status tugas disebutkan. Test `screenReaderHearsWhatTheDotColorsMean`.
- [x] **98. Hasil pencarian tidak memakai daftar malas** · S · [kode]. Semua hasil digambar dalam satu item, jadi mencari satu huruf bisa menggambar ratusan baris sekaligus, masing-masing dengan detaknya sendiri. Lokasi: `feature/tasks/TasksScreen.kt:226`, `:267`.
  - Selesai: tiap hasil jadi item sendiri di `LazyColumn`.
- [x] **99. Beberapa animasi mengabaikan pengaturan tanpa animasi** · S · [kode]. Ikon segarkan (yang juga hanya berputar sekali walau sinkron masih berjalan), panah Terlewat, dan navbar bawah. Melanggar aturan 8 di `AGENTS.md`. Lokasi: `feature/dashboard/DashboardScreen.kt` (`CalendarHeader`, `OverdueHeader`), `feature/navigation/PolinemaNavHost.kt:221`.
  - Selesai: ikon berputar selama sinkron dan diam bila animasi dimatikan; panah dan navbar ikut aturan.
- [x] **100. Warna status dipakai sebagai hiasan di menu Lainnya** · S · [kode]. Nilai hijau, Presensi merah, dan Pengaturan amber. `DESIGN.md` melarangnya. Pakai warna netral. Lokasi: `feature/more/MoreMenuScreen.kt`.
  - Selesai: semua ikon menu memakai warna netral.
- [x] **101. Bahasa belum seragam** · S · [kode]. Campuran "Anda" dan "kamu", judul "About" dan "Developed by" di antara teks Indonesia, serta "ijin" dan "izin".
  - Selesai: sapaan "kamu", judul "Tentang", "Pengembang", ejaan "izin".
- [x] **107. Waktu "Diperbarui" di Presensi mengikuti zona waktu HP** · S · [kode]. Layar lain memakai WIB. Lokasi: `feature/presensi/PresensiScreen.kt:545`.
  - Selesai: waktu WIB. Test `fetchedAtLabelDoesNotDependOnThePhoneTimeZone`.
- [ ] **108. Kunci animasi kartu tugas bisa ganda** · S · [cek]. Beranda dan Tugas berada dalam satu pager dan sama-sama memakai `task-<cmid>`. Periksa apakah animasi membuka tugas melompat.
- [x] **109. Tombol keluar tanpa tanda proses** · S · [kode]. Tombol di dialog bisa ditekan berulang selama data dihapus. Lokasi: `feature/settings/SettingsViewModel.kt:162`. Kerjakan bersama nomor 2.
  - Selesai: dialog menampilkan proses dan tombolnya nonaktif; ketukan kedua diabaikan. Test `LogoutTest`.
- [ ] **110. Penomoran "Semester N" di Presensi** · S · [cek]. Nomor dihitung dari urutan daftar SiAkad. Semester antara atau cuti bisa menggeser angkanya. Lokasi: `feature/presensi/PresensiTable.kt:29`.

### Keamanan dan ketahanan

- [x] **106. Permintaan password tersimpan tidak dibatasi ke NIM yang sedang masuk** · S · [kode]. Bila password manager menyimpan beberapa akun, pengguna bisa memilih yang salah, lalu hasilnya dibuang tanpa penjelasan. Batasi dengan `allowedUserIds`. Lokasi: `core/security/SiakadCredentials.kt:50`.
  - Selesai: `allowedUserIds` diisi NIM yang sedang masuk.

- [x] **54. ID matkul di halaman nilai belum divalidasi** · S · [kode]. Melanggar aturan 9 di `AGENTS.md`. Lokasi: `core/scraper/MoodleGradesScraper.kt:23`, tambahkan `requireMoodleId`.
  - Selesai: `requireMoodleId` dipasang. Test `courseGradesRejectsNonNumericCourseId`.
- [x] **55. Kunci Keystore yang rusak bisa membuat aplikasi berhenti** · S · [cek]. `decrypt` aman, tetapi `encrypt` melempar exception. Hapus kunci lama, buat baru, lalu minta login ulang. Lokasi: `core/security/KeystoreCipher.kt:28`.
  - Selesai: kunci rusak diganti, data lama dianggap hilang. Test `brokenKeyIsReplacedInsteadOfCrashing`.
- [x] **56. Batas total untuk `.xlsx`** · S · [kode]. Batas 25 MB berlaku per bagian, bukan untuk seluruh berkas. Lokasi: `core/viewer/XlsxReader.kt:30`.
  - Selesai: batas 60 MB untuk seluruh isi. Test `rejectsWorkbookWhoseSheetsTogetherAreTooLarge`.
- [ ] **57. Hapus `security-crypto`** · S. Hanya untuk migrasi data lama. Tentukan versi terakhir yang mendukungnya, lalu buang.
- [ ] **58. Pastikan cadangan keystore rilis aman** · S. `polinema-release.jks` ada di folder proyek (sudah diabaikan git). Simpan salinannya di luar laptop, karena tanpa kunci ini pengguna tidak bisa memperbarui aplikasi.

---

## P2: kualitas proyek

- [x] **59. CI untuk setiap push dan pull request** · S. Saat ini test hanya berjalan saat rilis. Jalankan `testDebugUnitTest`, `lintDebug`, dan `assembleRelease`.
  - Selesai: `.github/workflows/ci.yml`: unit test, lint, dan `assembleRelease` di push ke main dan pull request. Belum pernah dijalankan di GitHub.
- [x] **60. Bereskan 5 error lint** · S. Empat `MissingPermission` di `NotificationHelper.kt:74`, `:89`, `:112`, `:136`. Satu `CredManMissingDal` di manifest: domainnya milik kampus, jadi kemungkinan perlu dikecualikan dengan alasan tertulis.
  - Selesai: semua notifikasi lewat `NotificationHelper.post` yang memeriksa izin; `CredManMissingDal` dikecualikan dengan alasan di manifest. `lintDebug`: 0 error.
- [x] **61. Tambah test untuk alur berisiko** · M. Belum ada test untuk kirim final dari ViewModel, logout saat sinkron berjalan, `NewTaskWorker`, `RescheduleReceiver`, dan `DeadlineNotifier`.
  - Selesai: test alur ViewModel, logout saat sinkron, worker, receiver, dan notifier: `AssignmentSubmissionFlowTest`, `LogoutTest`, `ReminderDeliveryTest`.
- [ ] **62. Test UI dan perangkat** · L. Belum ada folder `androidTest`. Mulai dari login, membuka tugas, dan mengumpulkan, plus satu uji pada build rilis dengan R8.
- [x] **63. Test migrasi Room** · S. Skema 1 sampai 3 sudah diekspor. Tambahkan `MigrationTestHelper`.
  - Selesai: migrasi v1, v2, v3 ke v4 diuji dari skema yang diekspor, tanpa `MigrationTestHelper` karena skema tidak ikut jadi aset test unit. Test `everyOldSchemaMigratesToTheCurrentVersion`.
- [x] **64. Perbarui dependensi bertahap** · M. Menurut lint: Room 2.8.5, Navigation 2.10.2, Core 1.20.0, Activity 1.13.1, Credentials 1.6.0, Robolectric 4.18.1, Kotlin 2.5.0, OkHttp 5.5.1. Kerjakan OkHttp dan Kotlin terpisah. Pasang Renovate atau Dependabot.
  - Selesai: semua versi yang disebut dinaikkan satu per satu (Kotlin 2.5.0, KSP 2.3.16, Room 2.8.5, dan lainnya) dan lolos test, lint, `assembleRelease`; `dependabot.yml` ditambahkan. OkHttp 5.5.1 menggagalkan `clearCookiesVisibleToRemovesDomainWideCookiesLeakedFromSiakad`, jadi tetap 4.12.0.
- [ ] **65. Naikkan `targetSdk` dari 36** · M. `compileSdk` sudah 37. Uji perilaku latar belakang dan edge-to-edge.
- [x] **66. Aktifkan build cache dan configuration cache Gradle** · S. Belum diatur di `gradle.properties`.
  - Selesai: build cache, configuration cache, dan build paralel aktif di `gradle.properties`.

- [x] **102. Lisensi pustaka belum ditampilkan** · S · [kode]. Halaman Tentang hanya memuat lisensi Nunito. Tambahkan OkHttp, Jsoup, AndroidX, dan Kotlin.
  - Selesai: daftar lisensi pihak ketiga dengan teks lengkapnya.
- [ ] **103. Repositori belum punya file `LICENSE`** · S. Tanpa itu orang lain tidak punya izin jelas untuk memakai kodenya. Pemilik proyek perlu memilih lisensinya.
- [x] **104. README tidak punya bagian "Membuat rilis"** · S. Pesan error di `.github/workflows/release.yml:43` merujuk ke bagian itu.
  - Selesai: bagian "Membuat rilis" ditambahkan.
- [x] **105. Berkas `mapping.txt` R8 tidak disimpan saat rilis** · S. Tanpa itu laporan crash dari versi rilis tidak bisa dibaca. Simpan sebagai artefak workflow.
  - Selesai: `mapping.txt` disimpan sebagai artefak 90 hari.

---

## P3: kerapian

- [ ] **67. Pecah berkas besar** · M. `AssignmentDetailScreen.kt` (605 baris), `PresensiScreen.kt` (546), `DashboardScreen.kt` (507), `TasksScreen.kt` (492).
- [x] **68. Satukan kode yang berulang** · S. Alur sinkron di tiga ViewModel, `openExternally`, bilah atas dengan tombol kembali, dan `formatSizeLimit` (salinan di `MoodleSubmitScraper` tanpa `Locale`).
  - Selesai: `RefreshController`, `openExternally`, `BackTopBar`, dan `formatSizeLimit` masing-masing tinggal satu.
- [x] **69. Hapus kode mati** · S. `plainTextToHtml` dan `NotificationLogDao.deleteByPrefix` tidak dipakai. `getBlocking` hanya dipakai test. `effectiveMaxBytes` dan `initialStatus` diisi tetapi tidak dibaca. Argumen `onOpenTasksWithFilter("ALL")` di Beranda diabaikan.
  - Selesai: kode mati dihapus, termasuk impor yang tidak terpakai.
- [x] **70. Ganti nama `PersistentCookieJar`** · S. Cookie-nya hanya di memori. Yang menyimpan adalah `SecureSessionStore`.
  - Selesai: menjadi `CampusCookieJar`.
- [x] **71. Jangan telan `CancellationException`** · S. `runCatching` di sekitar fungsi suspend ada di `ChatViewModel`, `CoursesViewModel`, `submitFinal`, dan `downloadToFile`.
  - Selesai: pembatalan diteruskan di semua tempat itu.
- [ ] **72. Pindahkan teks ke `strings.xml`** · L. Hanya nama aplikasi yang ada di sana. Berguna bila nanti ada bahasa Inggris.
- [x] **73. Perbarui `PRODUCT.md`** · S. Masih menyebut `EncryptedSharedPreferences`, padahal sudah diganti `KeystoreCipher`.
  - Selesai: menyebut `KeystoreCipher`.
- [ ] **74. Rapikan folder yang belum masuk git** · S. Putuskan apakah `.claude/` dan `docs/mockups/` ikut disimpan atau diabaikan.

---

## Ide fitur

- [ ] **75. Widget layar utama** untuk tugas terdekat · M
- [ ] **76. Notifikasi pesan baru dan nilai baru** · M
- [ ] **77. Bagikan berkas dari aplikasi lain langsung ke tugas** · M
- [x] **78. Ekspor deadline ke kalender HP** (`.ics`) · S
  - Selesai: tombol di layar Tugas membuat `.ics` berisi tenggat mendatang. Test `IcsExportTest`.
- [x] **79. Aksi di notifikasi**: buka di Moodle, ingatkan lagi 1 jam · S
  - Selesai: tombol "Buka di Moodle" dan "Ingatkan 1 jam lagi". Test `deadlineNotificationOffersMoodleAndSnooze`.
- [ ] **80. Unduh semua materi satu matkul** untuk dibaca offline · M
- [ ] **81. Foto ke PDF** untuk tugas tulisan tangan · M
- [ ] **82. Pratinjau `.docx` dan `.pptx`**, serta tanggal Excel yang terbaca · L
- [ ] **83. Laporan masalah dari aplikasi** berupa log tanpa data pribadi yang dibagikan pengguna sendiri · M
- [x] **84. Muat pesan lama** (sekarang hanya 50 pesan dan 40 percakapan terakhir) · S
  - Selesai: tombol muat pesan dan percakapan lama. Test `olderMessagesAreAddedInFrontWithoutDuplicates`.

---

## Tenggat yang harus diingat

- [ ] **85. Sebelum 21 Agustus 2027:** masukkan kalender akademik 2027/2028 ke `AcademicCalendar.OFFICIAL`, `LAST_OFFICIAL_DAY`, dan `NationalHolidays`. Setelah tanggal itu nomor minggu tidak tampil.
- [ ] **86. Sebelum 2 November 2027:** perbarui `res/raw/polinema_intermediates.pem`.

## Perlu dicek di HP atau akun nyata

Dibawa dari `ClaudeToDoList.md`:

- [ ] **87.** Batas konkurensi (awal 4, maksimal 6) terhadap server `lmsslc`.
- [ ] **88.** Teks tugas kelompok pada tugas kelompok sungguhan.
- [ ] **89.** Halaman pengaturan baterai di Xiaomi, Oppo, Samsung, Vivo, dan Huawei.

---

## Batas audit ini

- Lapisan `core`, semua ViewModel, dan hampir semua layar dibaca. Dialog lisensi dan sebagian test tidak dibaca rinci.
- Aplikasi tidak dijalankan di HP atau emulator, dan tidak ada permintaan ke server kampus.
- Kinerja belum diukur. Poin performa berasal dari membaca kode.

---

## Catatan pengerjaan

Dikerjakan 22 Desember 2026. Laporan lengkap dengan tangkapan layar: `Laporan.md`.

- **Selesai:** 85 poin, lihat baris "Selesai" di bawah tiap poin.
- **Dilewati:** 25 poin, sama dengan daftar "Lewati, perlu pemilik proyek".
- **Pemeriksaan terakhir:** 281 unit test lolos, lint 0 error dan 36 peringatan, `assembleDebug` dan `assembleRelease` berhasil.
- **Menyimpang dari rencana:** nomor 66 dikerjakan lebih awal supaya pemeriksaan lebih cepat. Nomor 63 memakai skema ekspor langsung, bukan `MigrationTestHelper`. OkHttp 5 (bagian nomor 64) gagal dan dikembalikan ke 4.12.0. Untuk sebagian poin, test ditulis setelah kodenya.
- **Perlu dicoba di HP:** daftarnya ada di `Laporan.md`.
