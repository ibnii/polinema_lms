package id.polinema.lms.feature.assignment

import id.polinema.lms.core.model.AssignmentEditConfig
import id.polinema.lms.core.model.AssignmentFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AssignmentViewModelTest {

    @Test
    fun rejectsEmptySubmissionWhenNoTextAndNoFilesExist() {
        val cfg = AssignmentEditConfig(
            canEdit = true,
            allowOnlineText = true,
            allowFileUpload = true,
            maxBytes = 2_000_000L,
            effectiveMaxBytes = 2_000_000L,
            maxFiles = 2,
            existingOnlineTextHtml = "",
            existingFiles = emptyList(),
        )
        val err = SubmissionValidator.validate(
            config = cfg,
            onlineTextPlain = "   ",
            newFiles = emptyList(),
            removedFileNames = emptySet(),
        )
        assertNotNull(err)
    }

    @Test
    fun rejectsDuplicatePendingFileSelection() {
        val pending = listOf(PendingFile("tugas.pdf", "application/pdf", ByteArray(10)))
        val duplicateErr = SubmissionValidator.checkDuplicateFile(
            candidateName = "tugas.pdf",
            pendingFiles = pending,
            existingFiles = listOf(AssignmentFile("lama.pdf", "https://lmsslc.polinema.ac.id/lama.pdf")),
            removedNames = emptySet(),
        )
        assertNotNull(duplicateErr)

        val uniqueErr = SubmissionValidator.checkDuplicateFile(
            candidateName = "baru.pdf",
            pendingFiles = pending,
            existingFiles = emptyList(),
            removedNames = emptySet(),
        )
        assertNull(uniqueErr)
    }

    @Test
    fun rejectsOversizedFileBeforeReadingBytesIntoMemory() {
        val err = SubmissionValidator.validateSizeBeforeRead(
            fileName = "video.mp4",
            reportedSize = 5_000_000L,
            maxBytes = 2_000_000L,
        )
        assertNotNull(err)
    }
}
