package id.polinema.lms.core.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.domain.CourseFilter
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.ui.theme.TABULAR
import id.polinema.lms.core.ui.theme.courseColorFor

val CardShape = RoundedCornerShape(24.dp)

/** Bayangan lembut ber-offset (satu deklarasi elevasi; tanpa garis tepi). Di mode gelap kartu naik lewat warna. */
@Composable
fun Modifier.warmShadow(shape: Shape = CardShape, strength: Float = 1f): Modifier {
    val colors = PolinemaTheme.colors
    if (colors.isDark) return this
    return this.dropShadow(
        shape = shape,
        shadow = Shadow(
            radius = 18.dp,
            offset = DpOffset(0.dp, 6.dp),
            color = colors.shadow,
            alpha = 0.08f * strength,
        ),
    )
}

/** Pegas halus saat ditekan (tanpa pantulan saat muncul). */
@Composable
fun Modifier.pressScale(interaction: MutableInteractionSource, pressed: Float = 0.97f): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val reduced = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (isPressed && !reduced) pressed else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WarmCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    color: Color = PolinemaTheme.colors.surfaceCard,
    shape: Shape = CardShape,
    contentPadding: Dp4 = Dp4.Default,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val clickable = onClick != null || onLongClick != null
    Column(
        modifier = modifier
            .then(if (clickable) Modifier.pressScale(interaction) else Modifier)
            .warmShadow(shape)
            .clip(shape)
            .background(color)
            .then(
                if (clickable) {
                    Modifier.combinedClickable(
                        interactionSource = interaction,
                        indication = androidx.compose.material3.ripple(),
                        onClick = { onClick?.invoke() },
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = contentPadding.horizontal, vertical = contentPadding.vertical),
        content = content,
    )
}

/** Padding kartu ringkas: hindari tipe Dp yang mengambang di banyak parameter. */
data class Dp4(val horizontal: androidx.compose.ui.unit.Dp, val vertical: androidx.compose.ui.unit.Dp) {
    companion object {
        val Default = Dp4(18.dp, 16.dp)
        val Compact = Dp4(16.dp, 12.dp)
        val None = Dp4(0.dp, 0.dp)
    }
}

@Composable
fun ScreenHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = PolinemaTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = TABULAR),
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = PolinemaTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium, color = colors.primaryBlue)
            }
        }
    }
}

/** Titik warna + kode mata kuliah (warna identitas MK dari colorToken). */
@Composable
fun CourseTag(courseTitle: String, modifier: Modifier = Modifier, showName: Boolean = false) {
    val colors = PolinemaTheme.colors
    val cc = courseColorFor(CourseFilter.courseColorToken(CourseFilter.cleanCourseName(courseTitle)), colors.isDark)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(cc.accent))
        Spacer(Modifier.width(6.dp))
        Text(
            text = if (showName) CourseFilter.cleanCourseName(courseTitle) else CourseFilter.shortCourseCode(courseTitle),
            style = MaterialTheme.typography.labelMedium,
            // Warna identitas MK hanya di titik; teks tetap netral agar tidak terbaca sebagai status.
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Monogram MK dalam lingkaran lembut berwarna identitas. */
@Composable
fun CourseMonogram(courseTitle: String, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 44.dp) {
    val colors = PolinemaTheme.colors
    val cc = courseColorFor(CourseFilter.courseColorToken(CourseFilter.cleanCourseName(courseTitle)), colors.isDark)
    Box(
        modifier = modifier.size(size).clip(RoundedCornerShape(14.dp)).background(cc.soft),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = CourseFilter.shortCourseCode(courseTitle).take(4),
            style = MaterialTheme.typography.labelMedium,
            color = cc.accent,
            maxLines = 1,
        )
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = PolinemaTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(colors.surfaceSubtle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
        Spacer(Modifier.height(4.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onAction, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge, color = colors.primaryBlue)
            }
        }
    }
}

/** Placeholder kartu saat memuat (shimmer berhenti bila animasi sistem dimatikan). */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier, lines: Int = 3) {
    val colors = PolinemaTheme.colors
    val reduced = LocalReducedMotion.current
    val alpha = if (reduced) {
        0.7f
    } else {
        val t = rememberInfiniteTransition(label = "skeleton")
        t.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "skeletonAlpha",
        ).value
    }
    WarmCard(modifier = modifier.fillMaxWidth()) {
        repeat(lines) { i ->
            Box(
                Modifier
                    .fillMaxWidth(if (i == 0) 0.35f else if (i == lines - 1) 0.55f else 0.85f)
                    .height(if (i == 1) 18.dp else 12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .graphicsLayer { this.alpha = alpha }
                    .background(colors.surfaceSubtle),
            )
            if (i < lines - 1) Spacer(Modifier.height(10.dp))
        }
    }
}

/**
 * Muncul bertahap saat pertama kali tampil: geser 12dp + fade, jeda 35ms per indeks (maks 8).
 * Tidak berulang saat scroll dan dilewati bila animasi sistem dimatikan.
 */
@Composable
fun Modifier.staggeredEntrance(index: Int, key: Any? = Unit): Modifier {
    val reduced = LocalReducedMotion.current
    if (reduced) return this
    val progress = remember(key) { Animatable(0f) }
    val shiftPx = with(LocalDensity.current) { 12.dp.toPx() }
    LaunchedEffect(key) {
        kotlinx.coroutines.delay(index.coerceAtMost(8) * 35L)
        progress.animateTo(1f, tween(PolinemaMotion.MEDIUM, easing = PolinemaMotion.EaseOut))
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * shiftPx
    }
}

/** Haptik yang konsisten di seluruh aplikasi. */
class Haptics(private val perform: (HapticFeedbackType) -> Unit) {
    fun confirm() = perform(HapticFeedbackType.Confirm)
    fun reject() = perform(HapticFeedbackType.Reject)
    fun threshold() = perform(HapticFeedbackType.GestureThresholdActivate)
    fun tick() = perform(HapticFeedbackType.SegmentTick)
    fun longPress() = perform(HapticFeedbackType.LongPress)
}

@Composable
fun rememberHaptics(): Haptics {
    val haptic = LocalHapticFeedback.current
    return remember(haptic) { Haptics { haptic.performHapticFeedback(it) } }
}
