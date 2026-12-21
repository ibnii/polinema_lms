package id.polinema.lms.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR

/** Ritme 16 minggu sebagai 16 segmen: lewat = biru lembut, sekarang = biru penuh & lebih tinggi. */
@Composable
fun SemesterRibbon(
    currentWeek: Int,
    totalWeeks: Int = 16,
    /** Semester & tahun ajaran, mis. "Ganjil 2026/2027", tampil di kanan baris judul. */
    semesterLabel: String = "",
    modifier: Modifier = Modifier,
) {
    val colors = PolinemaTheme.colors
    val safeWeek = currentWeek.coerceIn(1, totalWeeks)
    Column(modifier = modifier.semantics { contentDescription = listOf("Minggu $safeWeek dari $totalWeeks", semesterLabel).filter(String::isNotBlank).joinToString(", ") }) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Minggu $safeWeek", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
            Text(
                " dari $totalWeeks",
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR),
                color = colors.textSecondary,
            )
            if (semesterLabel.isNotBlank()) {
                Spacer(Modifier.weight(1f))
                Text(
                    semesterLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().height(10.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for (w in 1..totalWeeks) {
                val color by animateColorAsState(
                    when {
                        w == safeWeek -> colors.primaryBlue
                        w < safeWeek -> colors.primarySoftBg
                        else -> colors.surfaceSubtle
                    },
                    label = "week$w",
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(if (w == safeWeek) 10.dp else 6.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(color),
                )
            }
        }
    }
}
