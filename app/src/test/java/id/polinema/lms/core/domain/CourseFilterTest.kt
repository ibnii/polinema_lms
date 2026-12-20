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
}
