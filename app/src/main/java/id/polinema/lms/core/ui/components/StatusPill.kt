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
import id.polinema.lms.core.ui.theme.TABULAR

data class PillStyle(val bg: Color, val fg: Color, val label: String)

/** Satu sumber kebenaran untuk label & warna status (Draft amber, Terkumpul hijau, Terlewat merah). */
@Composable
fun statusPillStyle(status: TaskStatus, urgency: UrgencyLevel, relativeCountdown: String, isNew: Boolean = false): PillStyle {
    val colors = PolinemaTheme.colors
    return when {
        status == TaskStatus.SUBMITTED -> PillStyle(colors.submittedGreenBg, colors.submittedGreenFg, "Terkumpul")
        status == TaskStatus.DRAFT -> PillStyle(colors.draftAmberBg, colors.draftAmberFg, "Draft")
        urgency == UrgencyLevel.OVERDUE -> PillStyle(colors.dangerBg, colors.dangerFg, relativeCountdown)
        urgency == UrgencyLevel.CRITICAL -> PillStyle(colors.dangerBg, colors.dangerFg, relativeCountdown)
        urgency == UrgencyLevel.WARNING -> PillStyle(colors.draftAmberBg, colors.draftAmberFg, relativeCountdown)
        isNew -> PillStyle(colors.primarySoftBg, colors.primarySoftFg, "Baru")
        else -> PillStyle(colors.surfaceSubtle, colors.textSecondary, relativeCountdown)
    }
}

@Composable
fun StatusPill(
    status: TaskStatus,
    urgency: UrgencyLevel,
    relativeCountdown: String,
    isNew: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val s = statusPillStyle(status, urgency, relativeCountdown, isNew)
    StatusBadgeRaw(text = s.label, bg = s.bg, fg = s.fg, modifier = modifier)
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
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR),
            color = fg,
            maxLines = 1,
        )
    }
}
