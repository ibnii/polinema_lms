package id.polinema.lms.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CourseFilterTest {

    @Test
    fun cleansDiplomaPrefixFromCourseName() {
        val cleaned = CourseFilter.cleanCourseName("Pemrograman Mobile : Diploma IV Teknik Informatika - TI 2G")
        assertEquals("Pemrograman Mobile - TI 2G", cleaned)
    }

    @Test
    fun detectsWrongClassAndIgnores3dToken() {
        assertTrue(CourseFilter.isTaskWrongClass("Jobsheet 5 - TI 2A", "Pertemuan 5", "TI 2G"))
        assertFalse(CourseFilter.isTaskWrongClass("Jobsheet 5 - TI 2G", "Pertemuan 5", "TI 2G"))
        assertFalse(CourseFilter.isTaskWrongClass("Animasi 3D Dasar", "Pertemuan 5", "TI 2G"))
    }

    @Test
    fun checksMoodleClassRestrictionAgainstUserClass() {
        assertFalse(CourseFilter.isClassAllowed("You belong to TI-2A", "TI 2G", isBlocked = false))
        assertTrue(CourseFilter.isClassAllowed("You belong to TI-2G", "TI 2G", isBlocked = false))
    }

    @Test
    fun shortCourseCodeSkipsConjunctions() {
        assertEquals("DPW", CourseFilter.shortCourseCode("Desain dan Pemrograman Web"))
        assertEquals("BDL", CourseFilter.shortCourseCode("Basis Data Lanjut"))
        assertEquals("BI2", CourseFilter.shortCourseCode("Bahasa Inggris 2"))
        assertEquals("PPBO", CourseFilter.shortCourseCode("Praktikum Pemrograman Berbasis Objek"))
    }

    /** Poin 5: "2D" didahului kode prodi adalah kelas, bukan "gambar 2D". */
    @Test
    fun classNamesThatLookLikeDimensionsAreStillClasses() {
        assertFalse(CourseFilter.isTaskWrongClass("Tugas TI-2D dan TI-2E", "Pertemuan 5", "TI 2D"))
        assertFalse(CourseFilter.isTaskWrongClass("Jobsheet 5 - 3D", "Pertemuan 5", "TI 3D"))
        assertTrue(CourseFilter.isTaskWrongClass("Tugas TI-2D", "Pertemuan 5", "TI 2A"))
        assertFalse(CourseFilter.isTaskWrongClass("Modeling - 3D", "Pertemuan 5", "TI 2A"))
        assertTrue(CourseFilter.isClassAllowed("You belong to TI-2A, TI-2D", "TI 2D", isBlocked = false))
        assertFalse(CourseFilter.isClassAllowed("You belong to TI-2D", "TI 2A", isBlocked = false))
    }
}
