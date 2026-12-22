package id.polinema.lms.core.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** Membuka gambar dengan ukuran yang aman untuk memori, termasuk tangkapan layar yang sangat panjang. */
object BitmapDecoder {
    /** Di atas ini Android menolak menggambar bitmap (batas 100 MB per bitmap). */
    private const val MAX_PIXELS = 12_000_000L

    /** Kelipatan dua terkecil sehingga lebar mendekati [maxWidth] dan jumlah piksel aman. */
    fun sampleSize(width: Int, height: Int, maxWidth: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= maxWidth || (width.toLong() / sample) * (height.toLong() / sample) > MAX_PIXELS) sample *= 2
        return sample
    }

    /** @return null bila berkasnya bukan gambar atau rusak. */
    fun decode(file: File, maxWidth: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxWidth) }
        return try {
            BitmapFactory.decodeFile(file.path, options)
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}
