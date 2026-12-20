package id.polinema.lms.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.model.TaskStatus
import id.polinema.lms.core.model.UrgencyLevel
import id.polinema.lms.core.ui.theme.PolinemaTheme

@Composable
fun StatusPill(
    status: TaskStatus,
    urgency: UrgencyLevel,
    relativeCountdown: String,
    isNew: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    val (bg, fg, label) = when {
        status == TaskStatus.SUBMITTED -> Triple(colors.submittedGreenBg, colors.submittedGreenFg, "Terkirim")
        status == TaskStatus.DRAFT -> Triple(colors.draftAmberBg, colors.draftAmberFg, "Draft")
        urgency == UrgencyLevel.OVERDUE || urgency == UrgencyLevel.CRITICAL ->
            Triple(colors.dangerBg, colors.dangerFg, relativeCountdown)
        urgency == UrgencyLevel.WARNING ->
            Triple(colors.draftAmberBg, colors.draftAmberFg, relativeCountdown)
        isNew -> Triple(colors.primarySoftBg, colors.primarySoftFg, "Baru")
        else -> Triple(colors.surfaceSubtle, colors.textSecondary, relativeCountdown)
    }

    StatusBadgeRaw(text = label, bg = bg, fg = fg, modifier = modifier)
}

@Composable
fun StatusBadgeRaw(
    text: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = fg,
            maxLines = 1,
        )
    }
}
