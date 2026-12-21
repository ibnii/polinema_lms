# Aturan R8 tambahan. Room, WorkManager, OkHttp, kotlinx.serialization, dan Compose sudah membawa
# consumer rules sendiri; di sini hanya yang tidak tercakup.

# Jsoup merujuk kelas opsional (re2j) yang tidak dipakai.
-dontwarn com.google.re2j.**

# OkHttp: platform TLS opsional yang tidak ada di Android.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Tink (dipakai security-crypto untuk migrasi sesi lama) merujuk anotasi saat kompilasi saja.
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# Pertahankan nomor baris untuk stack trace yang bisa dibaca.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Credential Manager: penyedia Play Services dimuat lewat refleksi.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
