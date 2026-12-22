package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.ActivityType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodleCourseAndGradesTest {

    @Test
    fun parsesCourseSectionsAndStripsAccesshideFromActivityTitle() {
        val html = """
            <html><body>
              <div id="page-header"><h1>Pemrograman Mobile : Diploma IV Teknik Informatika - TI 2G</h1></div>
              <ul>
                <li id="section-0" class="section main"><h3 class="sectionname">General</h3></li>
                <li id="section-1" class="section main">
                  <h3 class="sectionname">Pertemuan 1</h3>
                  <div class="summary"><table><tr><td>Topik</td><td>Pengenalan Kotlin</td></tr></table></div>
                  <ul>
                    <li id="module-120" class="activity assign modtype_assign">
                      <a href="https://lmsslc.polinema.ac.id/mod/assign/view.php?id=120">
                        <span class="instancename">Jobsheet 1<span class="accesshide"> Assignment</span></span>
                      </a>
                    </li>
                  </ul>
                </li>
              </ul>
            </body></html>
        """.trimIndent()

        val detail = MoodleCourseScraper.parseCoursePage(html, "10")
        assertEquals("Pemrograman Mobile - TI 2G", detail.title)
        assertEquals(2, detail.meetings.size)
        assertEquals("Pengenalan Kotlin", detail.meetings[1].topic)
        assertEquals("Jobsheet 1", detail.meetings[1].activities.single().title)
        assertEquals(ActivityType.ASSIGN, detail.meetings[1].activities.single().type)
    }

    @Test
    fun parsesGradesUserReportTableIncludingCourseTotal() {
        val html = """
            <html><body>
              <div role="main"><h1>Pemrograman Mobile: View: User report</h1></div>
              <table class="user-grade">
                <tbody>
                  <tr>
                    <th><a href="https://lmsslc.polinema.ac.id/mod/assign/view.php?id=120">Jobsheet 1</a></th>
                    <td class="column-weight">20 %</td>
                    <td class="column-grade">90,00</td>
                    <td class="column-range">0–100</td>
                    <td class="column-percentage">90,00 %</td>
                    <td class="column-feedback">Bagus</td>
                    <td class="column-contributiontocoursetotal">18,00 %</td>
                  </tr>
                  <tr>
                    <th class="baggt">Course total</th>
                    <td class="column-weight">-</td>
                    <td class="column-grade">90,00</td>
                    <td class="column-range">0–100</td>
                    <td class="column-percentage">90,00 %</td>
                    <td class="column-feedback"></td>
                    <td class="column-contributiontocoursetotal">-</td>
                  </tr>
                </tbody>
              </table>
            </body></html>
        """.trimIndent()

        val report = MoodleGradesScraper.parseUserGradeReport(html, "10")
        assertEquals("90,00", report.totalGrade)
        assertEquals(1, report.items.size)
        assertEquals("120", report.items.single().cmid)
    }

    /** Poin 54 */
    @Test
    fun courseGradesRejectsNonNumericCourseId() = kotlinx.coroutines.runBlocking {
        val jar = id.polinema.lms.core.network.CampusCookieJar()
        val client = id.polinema.lms.core.network.PolinemaHttpClient(jar)
        val coordinator = id.polinema.lms.core.network.SessionCoordinator(
            id.polinema.lms.core.security.InMemorySessionStore(), client, jar, null, SpadaScraper(client),
        )
        val thrown = runCatching { MoodleGradesScraper(coordinator).fetchCourseGrades("1&userid=2") }.exceptionOrNull()
        assertTrue("$thrown", thrown is IllegalArgumentException)
    }

    /** Poin 14: halaman perantara mod/resource. */
    @Test
    fun findsTheFileBehindAnIntermediateResourcePage() {
        val page = "https://lmsslc.polinema.ac.id/mod/resource/view.php?id=5"
        val target = "https://lmsslc.polinema.ac.id/pluginfile.php/9/mod_resource/content/1/Modul.pdf"
        assertEquals(target, MoodleCourseScraper.findResourceFile("""<div class="resourceworkaround">Klik <a href="$target">Modul</a></div>""", page))
        assertEquals(target, MoodleCourseScraper.findResourceFile("""<object data="/pluginfile.php/9/mod_resource/content/1/Modul.pdf"></object>""", page))
        assertEquals(null, MoodleCourseScraper.findResourceFile("""<div role="main"><a href="https://jahat.example/pluginfile.php/1/x.pdf">x</a><a href="/course/view.php?id=1">y</a></div>""", page))
    }

    /** Poin 15 */
    @Test
    fun lecturerLabelsAreTextAndEmptySummariesTakeNoSpace() {
        val html = """<li class="section main" id="section-1"><h3 class="sectionname">Pertemuan 1</h3><div class="summary"><p>&nbsp;</p></div>
            <ul><li class="activity modtype_label" id="module-4"><div class="contentwithoutlink"><p>Baca bab 2 dulu</p></div></li>
            <li class="activity modtype_resource" id="module-5"><a href="/mod/resource/view.php?id=5"><span class="instancename">Modul</span></a></li></ul></li>"""
        val meeting = MoodleCourseScraper.parseCoursePage(html, "1").meetings.single()
        assertEquals(listOf(true, false), meeting.activities.map { it.isLabel })
        assertTrue(meeting.activities.first().descriptionHtml!!.contains("Baca bab 2 dulu"))
        assertEquals(false, meeting.hasVisibleSummary)
        assertEquals(true, meeting.copy(summaryHtml = "<p>Topik</p>").hasVisibleSummary)
    }
}
