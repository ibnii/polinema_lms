package id.polinema.lms.core.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalFileWiperTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun wipesDownloadsAndInlineImagesButKeepsOtherCache() {
        val cache = tmp.newFolder("cache")
        File(cache, "downloads").apply { mkdirs() }.resolve("materi.pdf").writeText("x")
        File(cache, "inline_images").apply { mkdirs() }.resolve("abc").writeText("x")
        val other = File(cache, "other.txt").apply { writeText("keep") }

        assertTrue(LocalFileWiper.wipeAccountFiles(cache))

        assertFalse(File(cache, "downloads").exists())
        assertFalse(File(cache, "inline_images").exists())
        assertTrue(other.exists())
    }

    @Test
    fun missingFoldersAreFine() {
        assertTrue(LocalFileWiper.wipeAccountFiles(tmp.newFolder("empty")))
    }
}
