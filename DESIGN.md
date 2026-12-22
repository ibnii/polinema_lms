---
name: PolinemaLMS Android
description: Asisten kuliah yang hangat — satu tugas terdekat dipegang besar dan hidup, sisanya tenang.
colors:
  ground: "#FBF7F2"
  surface-card: "#FFFFFF"
  surface-subtle: "#F3ECE3"
  hairline: "#EADFD2"
  text-primary: "#1F1B16"
  text-secondary: "#6B6259"
  primary-blue: "#3D5AFE"
  on-primary-blue: "#FFFFFF"
  primary-soft-bg: "#E7EAFF"
  primary-soft-fg: "#2638C7"
  danger-fg: "#C0261C"
  danger-bg: "#FDE5E1"
  draft-amber-fg: "#A75A06"
  draft-amber-bg: "#FEF1CF"
  submitted-green-fg: "#147B3A"
  submitted-green-bg: "#DDF5E5"
  shadow-warm: "#5B3A1A"
  ground-dark: "#16120E"
  surface-card-dark: "#231E19"
  surface-subtle-dark: "#2E2822"
  hairline-dark: "#3B342C"
  text-primary-dark: "#F7F1E9"
  text-secondary-dark: "#B8AEA2"
  primary-blue-dark: "#93A3FF"
  on-primary-blue-dark: "#0E1446"
  primary-soft-bg-dark: "#283062"
  primary-soft-fg-dark: "#D9DEFF"
  danger-fg-dark: "#FF9C91"
  danger-bg-dark: "#42201B"
  draft-amber-fg-dark: "#FBC04B"
  draft-amber-bg-dark: "#3D2D10"
  submitted-green-fg-dark: "#7BE3A9"
  submitted-green-bg-dark: "#15372A"
  course-blue: "#2264D7"
  course-indigo: "#5B4BDB"
  course-violet: "#9333C9"
  course-emerald: "#0C7B55"
  course-teal: "#0A767D"
  course-amber: "#A65806"
  course-rose: "#C12E56"
  course-coral: "#B1471B"
  icon-now-amber: "#FFC24D"
typography:
  display:
    fontFamily: "Nunito"
    fontSize: "34sp"
    fontWeight: 800
    lineHeight: "40sp"
    letterSpacing: "-0.8sp"
    fontFeature: "tnum, lnum"
  headline-large:
    fontFamily: "Nunito"
    fontSize: "30sp"
    fontWeight: 800
    lineHeight: "36sp"
    letterSpacing: "-0.6sp"
  headline:
    fontFamily: "Nunito"
    fontSize: "26sp"
    fontWeight: 800
    lineHeight: "32sp"
    letterSpacing: "-0.5sp"
  headline-small:
    fontFamily: "Nunito"
    fontSize: "22sp"
    fontWeight: 700
    lineHeight: "28sp"
    letterSpacing: "-0.3sp"
  title-large:
    fontFamily: "Nunito"
    fontSize: "20sp"
    fontWeight: 700
    lineHeight: "26sp"
    letterSpacing: "-0.2sp"
  title:
    fontFamily: "Nunito"
    fontSize: "17sp"
    fontWeight: 700
    lineHeight: "23sp"
    letterSpacing: "-0.1sp"
  title-small:
    fontFamily: "Nunito"
    fontSize: "15sp"
    fontWeight: 700
    lineHeight: "20sp"
  body-large:
    fontFamily: "Nunito"
    fontSize: "16sp"
    fontWeight: 500
    lineHeight: "24sp"
  body:
    fontFamily: "Nunito"
    fontSize: "14sp"
    fontWeight: 500
    lineHeight: "21sp"
  body-small:
    fontFamily: "Nunito"
    fontSize: "13sp"
    fontWeight: 500
    lineHeight: "18sp"
  label-large:
    fontFamily: "Nunito"
    fontSize: "15sp"
    fontWeight: 800
    lineHeight: "20sp"
    letterSpacing: "0.1sp"
  label:
    fontFamily: "Nunito"
    fontSize: "13sp"
    fontWeight: 700
    lineHeight: "16sp"
    letterSpacing: "0.1sp"
  label-small:
    fontFamily: "Nunito"
    fontSize: "11sp"
    fontWeight: 800
    lineHeight: "14sp"
    letterSpacing: "0.3sp"
    fontFeature: "tnum, lnum"
rounded:
  skeleton: "6dp"
  sm: "12dp"
  xs: "14dp"
  md: "16dp"
  login-mark: "22dp"
  card: "24dp"
  sheet: "28dp"
  pill: "999dp"
spacing:
  hairline-gap: "3dp"
  xxs: "4dp"
  xs: "6dp"
  sm: "8dp"
  md: "12dp"
  card-x: "18dp"
  card-y: "16dp"
  screen-x: "16dp"
  header-x: "20dp"
  sheet-x: "22dp"
  section-bottom: "24dp"
  touch-min: "48dp"
  cta-min: "52dp"
components:
  button-primary:
    backgroundColor: "{colors.primary-blue}"
    textColor: "{colors.on-primary-blue}"
    typography: "{typography.label-large}"
    rounded: "{rounded.pill}"
    height: "52dp"
  button-outlined:
    backgroundColor: "{colors.surface-card}"
    textColor: "{colors.text-primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.pill}"
    height: "52dp"
  button-destructive-outlined:
    backgroundColor: "{colors.surface-card}"
    textColor: "{colors.danger-fg}"
    height: "50dp"
  card:
    backgroundColor: "{colors.surface-card}"
    rounded: "{rounded.card}"
    padding: "16dp 18dp"
  card-compact:
    backgroundColor: "{colors.surface-card}"
    rounded: "{rounded.card}"
    padding: "12dp 16dp"
  status-pill-submitted:
    backgroundColor: "{colors.submitted-green-bg}"
    textColor: "{colors.submitted-green-fg}"
    typography: "{typography.label-small}"
    rounded: "{rounded.pill}"
    padding: "4dp 10dp"
  status-pill-draft:
    backgroundColor: "{colors.draft-amber-bg}"
    textColor: "{colors.draft-amber-fg}"
    typography: "{typography.label-small}"
    rounded: "{rounded.pill}"
    padding: "4dp 10dp"
  status-pill-overdue:
    backgroundColor: "{colors.danger-bg}"
    textColor: "{colors.danger-fg}"
    typography: "{typography.label-small}"
    rounded: "{rounded.pill}"
    padding: "4dp 10dp"
  status-pill-new:
    backgroundColor: "{colors.primary-soft-bg}"
    textColor: "{colors.primary-soft-fg}"
    typography: "{typography.label-small}"
    rounded: "{rounded.pill}"
    padding: "4dp 10dp"
  status-pill-neutral:
    backgroundColor: "{colors.surface-subtle}"
    textColor: "{colors.text-secondary}"
    typography: "{typography.label-small}"
    rounded: "{rounded.pill}"
    padding: "4dp 10dp"
  search-field:
    backgroundColor: "{colors.surface-card}"
    textColor: "{colors.text-primary}"
    typography: "{typography.body-large}"
    rounded: "{rounded.pill}"
  bottom-nav:
    backgroundColor: "{colors.surface-card}"
    rounded: "{rounded.sheet}"
  bottom-nav-item-selected:
    backgroundColor: "{colors.primary-soft-bg}"
    textColor: "{colors.primary-blue}"
  bottom-nav-item:
    textColor: "{colors.text-secondary}"
  bottom-sheet:
    backgroundColor: "{colors.surface-card}"
    rounded: "{rounded.sheet}"
    padding: "0 22dp 16dp"
  course-monogram:
    rounded: "{rounded.xs}"
    typography: "{typography.label}"
    size: "44dp"
  avatar-initials:
    backgroundColor: "{colors.primary-soft-bg}"
    textColor: "{colors.primary-soft-fg}"
    typography: "{typography.label-large}"
    size: "44dp"
---

<!-- Direction: "Aplikasi Hangat" — world digital-design-canon-warm-consumer-app-surface, dipilih pengguna; FORM seed:64cc88b5de221c0b. Platform android, mode operate. Menggantikan dunia "Polytechnic Jobsheet Ledger" (seed:cda79165389dfcd4) yang sudah pensiun. -->

# Design System: PolinemaLMS Android

## Overview

**Creative North Star: "Asisten Kuliah yang Hangat"**

PolinemaLMS terasa seperti aplikasi konsumen yang ramah, bukan portal kampus. Dasarnya krem hangat, kartu putih membulat besar yang melayang dengan bayangan cokelat lembut, dan tipografi Nunito yang bulat dan tebal. Setiap layar punya satu hal yang dipegang besar — di Beranda itu **kalender akademik** dengan titik tenggat — sementara sisanya duduk tenang dalam kartu "satu ide per kartu". Dunia ini menolak daftar kartu bergaris seragam (ledger lama) dan dasbor angka KPI.

Warna bekerja hemat dan bermakna. Biru aksi hanya menempel pada yang bisa ditekan; amber, hijau, dan merah hanya muncul ketika membawa status (Draft, Terkumpul, Terlewat/kritis); warna identitas mata kuliah dikecilkan menjadi titik dan monogram, kecuali di halaman Matkul yang memakainya sebagai isi petak. Kepadatan sedang: jarak antar kartu 12dp, padding kartu 16–18dp, target sentuh minimal 48dp.

Gerak bersifat responsif, bukan pertunjukan: ease-out eksponensial, durasi 160/240/360ms, daftar muncul bertahap sekali saja, dan semuanya mati bila pengguna mematikan animasi sistem. Interaksi terasa fisik lewat haptik yang dipetakan konsisten dan tekan-tahan pada baris tugas.

**Key Characteristics:**
- Dasar krem hangat (siang) / cokelat gelap (malam), tidak pernah abu netral.
- Kartu 24dp tanpa garis tepi; kedalaman dari satu bayangan lembut ber-offset (siang saja).
- Satu warna aksi biru, hanya pada elemen yang bisa ditekan.
- Status sebagai pil penuh (999dp): amber Draft, hijau Terkumpul, merah Terlewat.
- Nunito 500–800, angka tabular untuk jam, countdown, minggu, dan nilai.
- Signature: countdown hidup pada kartu Paling dekat, dengan haptik ambang.

## Colors

Palet hangat bertumpu pada krem dan cokelat, dengan satu biru elektrik sebagai suara aksi dan tiga warna status yang hanya bicara saat perlu.

### Primary
- **Biru Aksi Elektrik** (`primary-blue`; malam `primary-blue-dark`): tombol utama terisi, ikon/teks tab terpilih, tautan aksi di `SectionHeader`, tanggal hari ini di kalender, kursor field, nada awal countdown. Teks di atasnya memakai `on-primary-blue`.
- **Biru Lembut** (`primary-soft-bg` / `primary-soft-fg`): indikator tab terpilih, avatar inisial, pil "Baru", tanggal terpilih di kalender.

### Secondary (status — hanya di tempat yang bermakna)
- **Amber Draft** (`draft-amber-fg` / `draft-amber-bg`): status `DRAFT` dan tenggat < 24 jam (WARNING). Draft tetap menyimpan pengingat deadline.
- **Hijau Terkumpul** (`submitted-green-fg` / `submitted-green-bg`): status `SUBMITTED` dan kartu "Tidak ada tenggat mendatang".
- **Merah Bahaya** (`danger-fg` / `danger-bg`): terlewat, tenggat < 3 jam (CRITICAL), banner galat, tombol "Keluar dari Akun".

### Tertiary (identitas mata kuliah)
Delapan token MK (`course-blue`, `course-indigo`, `course-violet`, `course-emerald`, `course-teal`, `course-amber`, `course-rose`, `course-coral`; token warisan `slate` dipetakan ke koral) masing-masing punya pasangan `soft` (siang mis. `#E3EDFF` untuk biru, malam mis. `#1F2C45`) dan varian malam yang lebih terang (mis. biru `#8FB4FF`). Semua pasangan `accent` di atas `soft` minimal 4,5:1 (dijaga `ContrastTest`). Dipakai **hanya** sebagai titik 8dp di `CourseTag` dan sebagai teks + latar lembut di `CourseMonogram` dan petak mata kuliah di halaman Matkul.

### Neutral
- **Krem Pagi** (`ground`; malam `ground-dark`): latar layar, jendela, dan splash (`@color/ground`) sehingga tidak ada kilatan putih saat start.
- **Kertas Putih** (`surface-card`; malam `surface-card-dark`): kartu, bottom bar, sheet, field pencarian.
- **Pasir** (`surface-subtle`): skeleton, trek bar sisa waktu, latar ikon empty state, pil netral.
- **Garis Pasir** (`hairline`): dipetakan ke `outline` Material; hanya untuk outline komponen bawaan dan konten HTML (tabel), bukan tepi kartu.
- **Cokelat Tinta** (`text-primary`) dan **Cokelat Abu** (`text-secondary`): teks utama dan metadata (kode MK, jam, sinkron).
- **Bayangan Hangat** (`shadow-warm`): warna bayangan kartu; di malam hari bayangan tidak dirender.

### Varian GitHub Dark

Pilihan tema ketiga di Pengaturan (`ThemeMode.GITHUB_DARK`, `GithubDarkPolinemaColors`). Memakai palet Primer "dark default" GitHub: `ground` `#0D1117` (canvas.default), kartu `#161B22`, subtle `#21262D`, hairline `#30363D`, teks `#E6EDF3` / `#9198A1`, aksi biru `#4493F8` (teks di atasnya `#0D1117`), soft biru `#172A45`/`#79C0FF`, status merah `#F85149`, amber `#D29922`, hijau `#3FB950` dengan latar *subtle* yang dipadatkan di atas kartu. Ini satu-satunya pengecualian dari aturan "tidak pernah abu netral": dinginnya disengaja karena pengguna memilihnya. Aturan lain tetap berlaku: kartu tanpa garis tepi, tanpa bayangan (Night Is Flat), biru hanya untuk elemen yang bisa ditekan, warna MK memakai palet MK gelap.

### Named Rules
**The Blue-Means-Press Rule.** Biru aksi hanya untuk yang bisa ditekan. Teks informatif, judul, dan dekorasi tidak pernah biru.

**The Dot-Not-Text Rule.** Warna identitas MK hanya di titik `CourseTag`, monogram, dan petak Matkul (latar `soft`, kode MK `accent`). Teks kode MK di samping pil status selalu `text-secondary`, agar tidak terbaca sebagai status.

**The Honest Status Rule.** Amber, hijau, dan merah hanya muncul ketika membawa status atau urgensi nyata. Draft = amber (pengingat tetap jalan), Terkumpul = hijau.

## Typography

**Display Font:** Nunito variable (`res/font/nunito.ttf`, SIL OFL — `assets/licenses/nunito-OFL.txt`), sumbu `wght` diatur per bobot
**Body Font:** Nunito (sama)
**Label/Mono Font:** Nunito dengan fitur `tnum, lnum` (konstanta `TABULAR`) untuk angka

**Character:** Satu keluarga sans bulat dan ramah, dibawa dengan bobot tebal (700–800) untuk judul dan label sehingga terasa percaya diri tanpa kaku; body di 500 agar tetap hangat di layar kecil.

### Hierarchy
- **Display** (800, 34/40sp, -0.8sp, tabular): digit countdown hidup di kartu Paling dekat dan detail tugas.
- **Headline** (800, 26/32sp, -0.5sp): judul layar (`ScreenHeader`) dan "N tugas menunggumu". Headline-large (30/36sp) dan headline-small (700, 22/28sp, judul sheet pratinjau) tersedia.
- **Title** (700, 17/23sp): judul seksi. Title-large (20/26sp) untuk judul di kartu Paling dekat; title-small (15/20sp) untuk judul baris tugas serta nama MK di kartu dan petak MK.
- **Body** (500, 14/21sp): teks umum, "Tutup <hari, jam>", baris pratinjau. Body-large 16/24sp untuk sapaan dan field; body-small 13/18sp untuk metadata dan "Sinkron …".
- **Label** (700, 13/16sp, +0.1sp): kode MK, jumlah tugas terkumpul. Label-large (800, 15/20sp) untuk teks tombol; label-small (800, 11/14sp, +0.3sp, tabular) khusus pil status.

### Named Rules
**The Tabular Clock Rule.** Setiap angka yang berubah atau dibandingkan — jam cutoff WIB, countdown, "Minggu N dari 16", jumlah tugas, nilai, label sinkron — memakai `fontFeatureSettings = TABULAR` agar digit tidak bergoyang.

**The Sentence-Case Rule.** Semua label ditulis kalimat biasa; tidak ada teks huruf kapital berjarak lebar sebagai label pengantar.

## Layout

Satu kolom, edge-to-edge (status bar dan navigation bar transparan). Daftar memakai `LazyColumn` dengan padding 16dp kiri-kanan, 8dp atas, 24dp bawah, dan jarak antar item 12dp. Header layar (`ScreenHeader`) berpadding 20dp kiri, 12dp kanan, 12dp atas, 8dp bawah. Baris chip bergulir horizontal dengan jarak 8dp.

Urutan Beranda: nama bulan + segarkan + avatar inisial, minggu ke-N dan panah bulan → kalender selebar layar dengan titik tenggat → panel `surface-card` bersudut atas 28dp berisi tugas tanggal terpilih, "Berikutnya", seksi Terlewat yang bisa dilipat, dan label sinkron. Tugas: judul dengan jumlah yang belum beres, field pencarian pil, satu kartu per mata kuliah (tenggat terdekat dulu) dengan pull-to-refresh, lalu baris tugas kelas lain. Saat mencari, kartu diganti satu daftar hasil. Matkul: judul dengan jumlah MK dan label sinkron, lalu petak dua kolom berjarak 8dp urut abjad (layar lebar menambah kolom). Snackbar muncul di bawah tengah dengan padding 12dp. Hasil cari tetap satu kartu utuh, walau tiap barisnya item sendiri di daftar malas.

Target sentuh minimal 48dp (tombol ikon, header lipat, baris aksi); CTA utama minimal 52dp; baris toggle Pengaturan minimal 56dp.

## Elevation & Depth

Satu deklarasi elevasi: **bayangan lembut ber-offset berwarna hangat** pada mode siang, **tanpa bayangan** pada mode malam (kartu naik lewat warna `surface-card-dark` di atas `ground-dark`). Tidak ada garis tepi pada kartu dan tidak ada tonal elevation Material (`tonalElevation = 0dp`).

### Shadow Vocabulary
- **Warm card** (`dropShadow radius 18dp, offset 0×6dp, color #5B3A1A, alpha 0.08`): kartu (`WarmCard`), kartu header detail tugas, kartu login.
- **Warm bar** (sama, `strength 0.8` → alpha 0.064): bottom bar membulat.
- **Warm control** (`strength 0.7` → alpha 0.056): field pencarian.

### Named Rules
**The One Lift Rule.** Kedalaman hanya dari `warmShadow`. Jangan tumpuk bayangan, jangan tambah border 1dp sebagai pengganti, jangan pakai tonal elevation.

**The Night Is Flat Rule.** Di mode gelap `warmShadow` mengembalikan modifier tanpa efek; hierarki dibawa oleh lapisan warna.

## Shapes

Bahasa bentuk lunak dan besar. Kartu 24dp (`CardShape`, `Shapes.large`), sheet dan bottom bar 28dp di sudut atas (`Shapes.extraLarge`), tombol/pil/field pencarian/bar progres penuh (999dp/99dp). Monogram MK dan ikon "semua beres" memakai kotak 14dp; banner peringatan dan header lipat 16dp; baris toggle 12dp; skeleton 6dp; tanda di layar login 72dp dengan radius 22dp. Lingkaran penuh hanya untuk avatar inisial, titik MK 8dp, dan latar ikon empty state 64dp.

## Components

### Tabel Presensi
- Dua `WarmCard`: "Jam tidak hadir" (satu baris per semester, baris "Semua" di bawah) dan "Rincian" (satu baris per ketidakhadiran, dikelompokkan per semester). Keduanya urut dari Semester 1.
- **Pemisah:** garis `hairline` antar baris, garis 2dp `text-primary` di atas baris "Semua" dan antar semester di Rincian. Semua garis dan isi berjarak 22dp dari tepi kartu, tidak ada yang menyentuh pinggir. Baris tidak diberi latar sendiri, karena `surface-subtle` di dalam kartu terbaca seperti latar layar.
- **Warna:** Alpha merah, Sakit amber, Izin netral (`text-secondary` di atas `surface-subtle`), nol ditulis "–". Judul kolom ditulis lengkap, bukan singkatan A, I, S, AIS.
- **Jam:** "4" atau "2:30", tabular dan rata kanan. Pembaca layar membaca tiap baris sebagai satu kalimat.

### Buttons
- **Shape:** pil penuh (999dp), tinggi minimal 52dp (aksi berpasangan di detail tugas 48dp).
- **Primary:** `primary-blue` terisi, teks `on-primary-blue` label-large. Contoh: "Kumpulkan sekarang" / "Kirim final" / "Lihat pengumpulan" di kartu Paling dekat, "Buka detail tugas" di sheet.
- **Outlined:** permukaan kartu dengan teks `text-primary` ("Buka di Moodle").
- **Destructive:** outlined dengan teks dan garis 1dp `danger-fg`, tinggi 50dp — hanya "Keluar dari Akun".
- **Text button:** label `primary-blue`, tinggi minimal 48dp, untuk aksi seksi dan empty state.
- **Press:** `pressScale` 0.97 dengan pegas tanpa pantulan (StiffnessMediumLow) + ripple; dimatikan saat reduced motion.

### Chips
- **Status pill:** label-small tabular, padding 4×10dp, satu sumber kebenaran `statusPillStyle`: Terkumpul (hijau) → Draft (amber) → Terlewat/kritis (merah, label countdown) → < 24 jam (amber, label countdown) → Baru (biru lembut) → netral (`surface-subtle`).

### Cards / Containers
- **Corner Style:** 24dp.
- **Background:** `surface-card`.
- **Shadow Strategy:** Warm card (lihat Elevation & Depth).
- **Border:** tidak ada.
- **Internal Padding:** default 18dp horizontal × 16dp vertikal; compact 16×12dp; petak MK 14×12dp.
- **Kartu mata kuliah (Tugas):** monogram 44dp, nama MK, tenggat terdekat berwarna urgensi + "N terlewat" merah, lalu satu batang 6dp per tugas (hijau terkumpul, merah terlewat, amber draft, `hairline` belum) dengan "N dari M terkumpul". Diketuk = membuka `TaskRow` di dalam kartu yang sama; tugas terkumpul dilipat di bawahnya. Kartu pertama terbuka saat layar pertama kali dimuat. Batang bukan satu-satunya pembawa arti: jumlahnya selalu ada sebagai teks.
- **Petak mata kuliah (Matkul):** sudut 24dp, tanpa bayangan, latar `soft` MK, tinggi minimal 116dp dan sama tinggi dalam satu baris. Isinya kode MK (headline-small 800, `accent`), nama MK (title-small, maks 3 baris), lalu satu baris keadaan tugas di dasar petak: "Tugas hari ini" / "Tugas besok" (800), "N tugas terlewat", "Tugas Jum 4 Des", atau "Tidak ada tugas". Baris ini tidak memakai warna status karena latarnya sudah berwarna.

### Inputs / Fields
- **Search:** `TextField` pil 999dp, latar `surface-card`, tanpa garis indikator (transparan), bayangan hangat 0.7, ikon cari dan tombol hapus `text-secondary`, kursor `primary-blue`.
- **Form (detail tugas, login):** `OutlinedTextField` Material dengan outline `hairline`; banner info/galat di kotak 16dp `danger-bg`.

### Navigation
- **Bottom bar:** 4 tab (Beranda, Tugas, Matkul, Lainnya), `surface-card`, sudut atas 28dp, bayangan hangat 0.8, tonal elevation 0. Tab terpilih: ikon **filled** + teks `primary-blue` di atas indikator `primary-soft-bg`; tak terpilih: ikon outlined `text-secondary`. Bar masuk geser vertikal 240ms EaseOut + fade, keluar 160ms.
- **Transisi layar:** fade in 240ms EaseOut / fade out 160ms, tanpa slide. Baris tugas → detail tugas memakai shared bounds `task-<cmid>` 360ms EaseOut (`SharedTransitionLayout`).
- **Header:** `ScreenHeader` headline + subtitle tabular, tombol kembali/aksi 48dp.

### Countdown Paling Dekat (signature)
Kartu `NextUpCard` adalah satu-satunya elemen yang "hidup" (tersedia sebagai komponen, saat ini tidak dipasang di Beranda):
- **Detak:** hanya hitung mundur besar (`LiveCountdown`, `NextUpCard`) yang berdetak tiap detik bila tenggat < 48 jam. Baris tugas berdetak tepat saat sisa menitnya berganti.
- **Format:** < 48 jam → `hh:mm:ss` tabular display diikuti "lagi" (body, `text-secondary`); ≥ 48 jam → "N hari M jam". Di bawahnya selalu jam cutoff eksplisit "Tutup <hari, jam WIB>".
- **Bar sisa waktu:** tinggi 8dp, trek `surface-subtle`, isi = sisa waktu / jendela 7 hari (minimal 2%), beranimasi 360ms.
- **Nada:** `primary-blue` → `draft-amber-fg` (< 24 jam) → `danger-fg` (< 3 jam / terlewat), transisi warna 360ms; digit dan bar berbagi nada.
- **Haptik:** `threshold` saat level urgensi berganti selama kartu terlihat; `confirm` saat tombol utama ditekan.
- **Aksesibilitas:** pembaca layar membaca kalimat ("<label relatif>, tutup <hari, jam>"), bukan detik yang terus berubah.
- Pil Draft ikut tampil di kartu ini bila statusnya DRAFT. Bila tidak ada tugas, diganti `AllClearNote` (ikon cek hijau dalam kotak 14dp, nada tenang).

### Interaksi Baris Tugas
- **Tanpa geser:** gestur geser dipakai untuk pindah tab.
- **Tombol mata:** di tugas terlewat dan tugas yang sudah disembunyikan. Tugas tersembunyi diredupkan (0.45) dan turun ke akhir kelompoknya; snackbar "\"<judul>\" disembunyikan" dengan aksi "Urungkan".
- **Tekan-tahan:** `TaskPreviewSheet` — bottom sheet 28dp, padding 22dp, baris Batas waktu / Sisa waktu (live) / Status / Berkas, lalu tombol primer + outlined 52dp. Di Tugas ada juga "Sembunyikan".
- **Aksesibilitas:** "Buka di Moodle" dan "Pratinjau cepat" juga tersedia sebagai custom accessibility action.

### Haptik
Dipusatkan di `Haptics`/`rememberHaptics`:
- `confirm` — tombol utama kartu Paling dekat, sembunyikan atau tampilkan tugas, simpan/kirim tugas berhasil.
- `reject` — simpan/kirim tugas gagal.
- `threshold` — level urgensi countdown berganti.
- `tick` — ganti tab bottom bar, pull-to-refresh, buka/tutup kartu mata kuliah dan seksi Terlewat.
- `longPress` — membuka pratinjau cepat.

### Gerak
- **Easing:** `EaseOut` = `cubic-bezier(0.16, 1, 0.3, 1)`.
- **Durasi:** SHORT 160ms (keluar, ganti warna pil), MEDIUM 240ms (masuk, putar chevron), LONG 360ms (shared bounds, nada & bar countdown).
- **Masuk bertahap:** `staggeredEntrance` geser 12dp + fade 240ms, jeda 35ms per indeks, maksimal 8 indeks; hanya sekali per kunci, tidak berulang saat scroll. Item daftar juga memakai `animateItem()`.
- **Skeleton:** `SkeletonCard` berdenyut alpha 0.45↔0.95 (900ms); statis 0.7 saat reduced motion.
- **Reduced motion:** `LocalReducedMotion` = `ANIMATOR_DURATION_SCALE == 0`; mematikan pressScale, stagger, shared bounds, transisi navigasi, dan animasi countdown (durasi 0).

### Kalender Beranda
- **`AcademicMonthCalendar`:** baris Minggu-Sabtu dengan kolom "Ke" (nomor minggu kalender resmi), sel setinggi 48dp, angka dalam lingkaran 32dp. Hari ini terisi `primary-blue`; tanggal terpilih `primary-soft-bg` (libur: `danger-bg`).
- **Titik 5dp di bawah angka (maks. 3 tugas):** `text-primary` = belum dikumpulkan, `submitted-green-fg` = terkumpul, `danger-fg` = terlewat atau libur nasional.
- **Pegangan panel:** ketuk untuk melipat kalender jadi satu minggu; pilihannya diingat. Saat terlipat, panah berpindah per minggu.
- **`TaskRow`:** baris tugas tanpa kartu di dalam panel: monogram MK 44dp, judul (maks. 2 baris) dan nama MK, lalu hari, jam WIB, dan pil di kanan. Pil hanya tampil untuk status, tugas baru, atau tenggat < 24 jam. Di dalam kartu MK (`showCourse = false`) monogram dikosongkan dan nama MK diganti judul pertemuan.

### Logo & Ikon Aplikasi
- **Tanda:** huruf P yang mangkuknya adalah **cincin hitung mundur terbuka** (stroke putih 9dp, ujung bulat; batang `M42,36 L42,74`, mangkuk busur r=13 dari (55,34) ke (55,60)) dengan **titik "sekarang"** amber `icon-now-amber` r=4.2 di pusat cincin (55,47).
- **Latar:** `primary-blue` rata tanpa gradasi (`ic_launcher_background`).
- **Adaptive icon:** kanvas 108dp, seluruh tanda di dalam zona aman 66dp; berlaku untuk `ic_launcher` dan `ic_launcher_round`.
- **Monochrome (themed icon Android 13+):** bentuk sama, semua path satu warna.
- **Splash (API 31+):** latar `ground`, ikon `ic_launcher_splash` (tanda yang sama) di atas latar ikon `brand_blue` `#3D5AFE`. Mode malam: `ground` = `#16120E`.
- Di layar login tanda tampil dalam kotak 72dp radius 22dp dengan bayangan hangat.

## Do's and Don'ts

### Do:
- **Do** pakai `WarmCard` (24dp, `surface-card`, `warmShadow`) untuk setiap kartu; satu ide per kartu.
- **Do** batasi `primary-blue` pada elemen yang bisa ditekan: tombol terisi, tab terpilih, tautan aksi, tanggal hari ini.
- **Do** tampilkan jam cutoff eksplisit WIB di samping setiap countdown, presisi menit < 1 jam, dan label "Sinkron …" yang terlihat.
- **Do** render Draft dengan pil amber (pengingat tetap aktif) dan Terkumpul dengan pil hijau, lewat `statusPillStyle`.
- **Do** beri `fontFeatureSettings = TABULAR` pada setiap angka jam, countdown, minggu, jumlah, dan nilai.
- **Do** pakai `PolinemaMotion` (EaseOut, 160/240/360ms) dan hormati `LocalReducedMotion` di setiap animasi baru.
- **Do** sediakan custom accessibility action untuk setiap gestur tahan, dan target sentuh minimal 48dp.
- **Do** panggil haptik lewat `rememberHaptics()` sesuai peta (confirm/reject/threshold/tick/longPress).

### Don't:
- **Don't** tambahkan garis tepi 1dp pada kartu atau tumpuk bayangan; kedalaman hanya dari `warmShadow`, dan tidak ada bayangan di mode gelap.
- **Don't** pakai kicker/eyebrow (label kecil kapital di atas judul); judul berdiri sendiri.
- **Don't** warnai teks kode/nama MK dengan warna identitas MK; warna MK hanya di titik, monogram, dan petak Matkul.
- **Don't** pakai amber, hijau, atau merah sebagai dekorasi; status hanya di tempat yang bermakna.
- **Don't** buat pemuatan halaman yang diorkestrasi atau animasi pantulan saat muncul; masuk bertahap hanya sekali, maksimal 8 item.
- **Don't** kembali ke dasbor angka KPI atau daftar kartu bergaris seragam ala ledger lama.
- **Don't** pakai abu netral atau putih murni sebagai latar layar; dasar selalu `ground` krem (malam `ground-dark`).
