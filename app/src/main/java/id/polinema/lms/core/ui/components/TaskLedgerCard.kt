package id.polinema.lms.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.database.TaskEntity
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.domain.DateUtils
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UrgencyLevel
import id.polinema.lms.core.ui.theme.PolinemaTheme

@Composable
fun TaskLedgerCard(
    task: TaskEntity,
    nowMs: Long = System.currentTimeMillis(),
    isNew: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    val countdown = DateUtils.formatCountdownLabel(task.deadlineEpochMs, nowMs)
    val dayClock = DateUtils.formatDeadlineDayAndClock(task.deadlineEpochMs, nowMs)
    val courseMeta = buildString {
        append(CourseFilter.shortCourseCode(task.courseTitle))
        if (task.meetingTitle.isNotBlank()) {
            append(" · ")
            append(task.meetingTitle)
        }
    }

    val deadlineColor = when {
        task.status == TaskStatus.SUBMITTED -> colors.textSecondary
        countdown.urgency == UrgencyLevel.OVERDUE || countdown.urgency == UrgencyLevel.CRITICAL -> colors.dangerFg
        task.status == TaskStatus.DRAFT || countdown.urgency == UrgencyLevel.WARNING -> colors.draftAmberFg
        else -> colors.textSecondary
    }

    val actionText = when (task.status) {
        TaskStatus.SUBMITTED -> "Lihat"
        TaskStatus.DRAFT -> "Kirim Final →"
        TaskStatus.PENDING -> "Buka →"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceCard,
        border = BorderStroke(1.dp, colors.hairline),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = courseMeta.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                StatusPill(
                    status = task.status,
                    urgency = countdown.urgency,
                    relativeCountdown = countdown.relativeLabel,
                    isNew = isNew,
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = task.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(2.dp))

            Text(
                text = task.courseTitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.surfaceSubtle)
            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = dayClock,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = if (task.status != TaskStatus.SUBMITTED && countdown.urgency != UrgencyLevel.NORMAL) FontWeight.SemiBold else FontWeight.Normal,
                    color = deadlineColor,
                )
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (task.status == TaskStatus.SUBMITTED) colors.textSecondary else colors.primaryBlue,
                )
            }
        }
    }
}
