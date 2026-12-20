package id.polinema.lms.feature.courses

import id.polinema.lms.core.database.MeetingEntity
import id.polinema.lms.core.model.ActivityType
import id.polinema.lms.core.model.CourseActivity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class CoursesViewModelTest {

    @Test
    fun decodesCachedMeetingsAndActivitiesFromRoomEntity() {
        val activities = listOf(
            CourseActivity(
                id = "cm_120",
                cmid = "120",
                title = "Jobsheet 1",
                type = ActivityType.ASSIGN,
                url = "https://lmsslc.polinema.ac.id/mod/assign/view.php?id=120",
            ),
        )
        val entities = listOf(
            MeetingEntity(
                id = "10_section-1",
                courseId = "10",
                index = 1,
                title = "Pertemuan 1",
                topic = "Kotlin Dasar",
                summaryHtml = "",
                activitiesJson = Json.encodeToString(activities),
                updatedAt = 100L,
            ),
        )

        val decoded = CourseMeetingMapper.fromEntities(entities)
        assertEquals(1, decoded.size)
        assertEquals("Pertemuan 1", decoded.single().title)
        assertEquals("Jobsheet 1", decoded.single().activities.single().title)
    }
}
