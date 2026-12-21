package id.polinema.lms.feature.courses

import id.polinema.lms.core.database.MeetingEntity
import id.polinema.lms.core.model.ActivityType
import id.polinema.lms.core.model.CourseActivity
import id.polinema.lms.core.model.CourseMeeting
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

    @Test
    fun refreshedMeetingsKeepSectionsTheUserOpened() {
        fun meeting(id: String) = CourseMeeting(id = id, index = 0, title = id)
        val first = CourseDetailUiState(courseId = "1").withMeetings("MK", listOf(meeting("a"), meeting("b")))
        assertEquals(setOf("b"), first.expandedIds)
        val reloaded = first.copy(expandedIds = setOf("a")).withMeetings("MK", listOf(meeting("a"), meeting("b"), meeting("c")))
        assertEquals(setOf("a"), reloaded.expandedIds)
    }

    @Test
    fun showsNoTasksNoteOnlyWhenFilterFindsNothing() {
        fun meeting(id: String, vararg types: ActivityType) = CourseMeeting(
            id = id, index = 1, title = id,
            activities = types.map { CourseActivity(id = "$id$it", cmid = "1", title = "x", type = it, url = "") },
        )
        val materialOnly = CourseDetailUiState(tasksOnly = true, meetings = listOf(meeting("a", ActivityType.RESOURCE), meeting("b")))
        assertEquals(true, materialOnly.showNoTasks)
        assertEquals(false, materialOnly.copy(tasksOnly = false).showNoTasks)
        assertEquals(false, materialOnly.copy(meetings = materialOnly.meetings + meeting("c", ActivityType.ASSIGN)).showNoTasks)
        // Belum ada pertemuan yang dimuat: jangan menyimpulkan apa pun.
        assertEquals(false, materialOnly.copy(meetings = emptyList()).showNoTasks)
    }
}
