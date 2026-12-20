package id.polinema.lms.core.scraper

import id.polinema.lms.core.model.ActivityType
import org.junit.Assert.assertEquals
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
}
