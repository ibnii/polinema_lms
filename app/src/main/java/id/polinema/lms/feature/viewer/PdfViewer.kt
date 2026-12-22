package id.polinema.lms.feature.viewer

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.splineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.theme.LocalReducedMotion
import id.polinema.lms.core.ui.theme.PolinemaTheme
import id.polinema.lms.core.viewer.PdfDocumentHolder
import id.polinema.lms.core.viewer.PdfLayout
import id.polinema.lms.core.viewer.PdfViewport
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** Lebar gambar halaman utuh; di atas ini ketajaman ditangani lapisan zoom. */
private const val MAX_BASE_WIDTH = 1_440
private const val DOUBLE_TAP_SCALE = 2.5f

/** Lapisan tajam dilebihkan sedikit dari layar agar geseran kecil tidak langsung merender ulang. */
private const val SHARP_MARGIN = 0.15f
private const val HANDLE_VISIBLE_MS = 1_500L

/** Potongan halaman pada resolusi zoom sebenarnya; [bounds] dalam koordinat dokumen. */
private class SharpTile(val bounds: Rect, val image: ImageBitmap)

private class SharpLayer(val layout: PdfLayout, val scale: Float, val area: Rect, val tiles: List<SharpTile>)

@Composable
internal fun PdfViewer(file: File) {
    val opened by produceState<Loadable<PdfDocumentHolder>>(Loadable.Loading, file) {
        val holder = PdfDocumentHolder.open(file)
        value = if (holder == null || holder.pageCount == 0) {
            Loadable.Failed("PDF tidak dapat dibuka (mungkin terkunci atau rusak).")
        } else {
            Loadable.Ready(holder)
        }
        awaitDispose { holder?.close() }
    }
    when (val current = opened) {
        Loadable.Loading -> LoadingBox()
        is Loadable.Failed -> Message(current.message)
        is Loadable.Ready -> PdfPages(current.value, file.path)
    }
}

@Composable
private fun PdfPages(holder: PdfDocumentHolder, documentKey: String) {
    val colors = PolinemaTheme.colors
    val density = LocalDensity.current
    val reducedMotion = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val viewport = rememberSaveable(documentKey, saver = PdfViewport.Saver) { PdfViewport() }
    val pages = remember(holder) { mutableStateMapOf<Int, Bitmap>() }
    val failed = remember(holder) { mutableStateMapOf<Int, Boolean>() }
    var sharp by remember(holder) { mutableStateOf<SharpLayer?>(null) }
    var zooming by remember { mutableStateOf(false) }
    var motion by remember { mutableStateOf<Job?>(null) }
    val currentPage by remember(viewport) { derivedStateOf { viewport.currentPage } }

    LaunchedEffect(holder, viewport) {
        viewport.setPages(holder.estimatedRatios)
        viewport.setPages(holder.measurePages())
    }

    // Halaman terlihat dulu, lalu tetangganya. Saat digulir cepat, antrean lama dibatalkan.
    LaunchedEffect(holder, viewport) {
        snapshotFlow { viewport.visiblePages to viewport.width.roundToInt().coerceAtMost(MAX_BASE_WIDTH) }
            .collectLatest { (visible, width) ->
                if (visible.isEmpty()) return@collectLatest
                val wanted = (visible + (visible.last + 1..visible.last + 2) + (visible.first - 1))
                    .filter { it in 0 until holder.pageCount }
                pages.keys.toList().filterNot { it in wanted }.forEach { pages.remove(it) }
                wanted.forEach { i -> if (i !in pages) holder.cached(i)?.let { pages[i] = it } }
                for (i in wanted) {
                    val image = holder.render(i, width)
                    if (image != null) pages[i] = image else if (i !in pages) failed[i] = true
                }
            }
    }

    // Setelah jari berhenti mencubit, bagian yang terlihat dirender ulang setajam layar.
    LaunchedEffect(holder, viewport) {
        snapshotFlow { Triple(viewport.visible, viewport.layout, zooming) }.collect { (_, layout, busy) ->
            if (busy || layout == null) return@collect
            val scale = viewport.scale
            if (viewport.width * scale <= MAX_BASE_WIDTH.toFloat().coerceAtMost(viewport.width) * 1.05f) {
                sharp = null
                return@collect
            }
            val document = Rect(0f, 0f, layout.width, layout.totalHeight)
            val visible = viewport.visible.intersect(document)
            val existing = sharp
            if (existing != null && existing.layout === layout && existing.scale == scale && existing.area.covers(visible)) return@collect

            val area = Rect(
                visible.left - visible.width * SHARP_MARGIN,
                visible.top - visible.height * SHARP_MARGIN,
                visible.right + visible.width * SHARP_MARGIN,
                visible.bottom + visible.height * SHARP_MARGIN,
            ).intersect(document)
            val tiles = (layout.pageAt(area.top)..layout.pageAt(area.bottom)).mapNotNull { page ->
                holder.renderTile(page, Rect(0f, layout.top(page), layout.width, layout.top(page) + layout.height(page)), area, scale)
            }
            sharp = SharpLayer(layout, scale, area, tiles)
        }
    }

    val textMeasurer = rememberTextMeasurer()
    val failedStyle = MaterialTheme.typography.bodyMedium.copy(color = Color(0xFF6B6259))
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Canvas(
            Modifier
                .fillMaxSize()
                .onSizeChanged { viewport.resize(it.width.toFloat(), it.height.toFloat(), with(density) { 8.dp.toPx() }) }
                .semantics {
                    contentDescription = "Halaman ${currentPage + 1} dari ${holder.pageCount}"
                    verticalScrollAxisRange = ScrollAxisRange({ viewport.progress }, { 1f })
                    scrollBy { _, dy -> viewport.panBy(Offset(0f, -dy)) }
                }
                .pointerInput(viewport) {
                    awaitEachGesture {
                        val velocity = VelocityTracker()
                        var travelled = Offset.Zero
                        var moving = false
                        var fingers = 1
                        val down = awaitFirstDown(requireUnconsumed = false)
                        motion?.cancel()
                        velocity.addPointerInputChange(down)
                        try {
                            do {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isNotEmpty() && pressed.size != fingers) {
                                    fingers = pressed.size
                                    velocity.resetTracking()
                                }
                                val pan = event.calculatePan()
                                travelled += pan
                                if (fingers > 1 || travelled.getDistance() > viewConfiguration.touchSlop) moving = true
                                zooming = fingers > 1
                                if (moving) {
                                    val zoom = event.calculateZoom()
                                    if (zoom != 1f) {
                                        viewport.zoomTo(viewport.scale * zoom, event.calculateCentroid(useCurrent = false))
                                    }
                                    viewport.panBy(pan)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                                if (fingers == 1) event.changes.firstOrNull()?.let { velocity.addPointerInputChange(it) }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            zooming = false
                        }
                        if (moving) {
                            val v = velocity.calculateVelocity()
                            motion = scope.launch {
                                var last = Offset.Zero
                                AnimationState(Offset.VectorConverter, Offset.Zero, Offset(v.x, v.y))
                                    .animateDecay(splineBasedDecay(density)) {
                                        if (!viewport.panBy(value - last)) cancelAnimation()
                                        last = value
                                    }
                            }
                        }
                    }
                }
                .pointerInput(viewport, reducedMotion) {
                    detectTapGestures(onDoubleTap = { focus ->
                        val target = if (viewport.scale > 1.2f) PdfViewport.MIN_SCALE else DOUBLE_TAP_SCALE
                        motion?.cancel()
                        if (reducedMotion) {
                            viewport.zoomTo(target, focus)
                        } else {
                            motion = scope.launch {
                                zooming = true
                                try {
                                    animate(viewport.scale, target) { value, _ -> viewport.zoomTo(value, focus) }
                                } finally {
                                    zooming = false
                                }
                            }
                        }
                    })
                },
        ) {
            val layout = viewport.layout ?: return@Canvas
            for (page in viewport.visiblePages) {
                val bounds = Rect(0f, layout.top(page), layout.width, layout.top(page) + layout.height(page))
                val image = pages[page]
                if (image != null) {
                    drawOnPage(viewport, bounds, image.asImageBitmap())
                } else {
                    val topLeft = viewport.toScreen(bounds.topLeft)
                    val size = Size(bounds.width * viewport.scale, bounds.height * viewport.scale)
                    drawRect(Color.White, topLeft, size)
                    if (failed[page] == true) {
                        val text = textMeasurer.measure("Halaman ${page + 1} tidak bisa ditampilkan.", failedStyle)
                        drawText(text, topLeft = topLeft + Offset((size.width - text.size.width) / 2f, (size.height - text.size.height) / 2f))
                    }
                }
            }
            // Layar bisa diputar selama render; hasil untuk tata letak lama tidak digambar.
            sharp?.takeIf { it.layout === layout }?.tiles?.forEach { drawOnPage(viewport, it.bounds, it.image) }
        }

        val zoomPercent by remember(viewport) { derivedStateOf { (viewport.scale * 100).roundToInt() } }
        Text(
            text = "${currentPage + 1} / ${holder.pageCount}" + if (zoomPercent > 101) " · $zoomPercent%" else "",
            style = MaterialTheme.typography.labelMedium,
            color = colors.textPrimary,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
                .background(colors.surfaceCard.copy(alpha = 0.94f), MaterialTheme.shapes.small)
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .clearAndSetSemantics { }, // sudah dibacakan sebagai keterangan kanvas
        )
        ScrollHandle(viewport, onGrab = { motion?.cancel() }, Modifier.align(Alignment.TopEnd))
    }
}

/** Pegangan gulir cepat; muncul saat dokumen panjang sedang digulir. */
@Composable
private fun ScrollHandle(viewport: PdfViewport, onGrab: () -> Unit, modifier: Modifier) {
    val colors = PolinemaTheme.colors
    val reducedMotion = LocalReducedMotion.current
    val handleHeight = 56.dp
    val handlePx = with(LocalDensity.current) { handleHeight.toPx() }
    val isLong by remember(viewport) {
        derivedStateOf { (viewport.layout?.totalHeight ?: 0f) > viewport.height * 3 }
    }
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(viewport) {
        snapshotFlow { viewport.y to dragging }.collectLatest { (_, held) ->
            shown = true
            if (!held) {
                delay(HANDLE_VISIBLE_MS)
                shown = false
            }
        }
    }
    AnimatedVisibility(
        visible = shown && isLong,
        enter = if (reducedMotion) EnterTransition.None else fadeIn(),
        exit = if (reducedMotion) ExitTransition.None else fadeOut(),
        modifier = modifier.offset {
            IntOffset(0, (viewport.progress * (viewport.height - handlePx).coerceAtLeast(0f)).roundToInt())
        },
    ) {
        Box(
            Modifier
                .size(width = 48.dp, height = handleHeight)
                .systemGestureExclusion()
                .draggable(
                    state = rememberDraggableState { delta ->
                        val track = (viewport.height - handlePx).coerceAtLeast(1f)
                        viewport.scrollToProgress(viewport.progress + delta / track)
                    },
                    orientation = Orientation.Vertical,
                    onDragStarted = { onGrab(); dragging = true },
                    onDragStopped = { dragging = false },
                )
                .clearAndSetSemantics { }, // pembaca layar menggulir lewat kanvas
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .size(width = 32.dp, height = 48.dp)
                    .background(colors.primaryBlue, RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.UnfoldMore, contentDescription = null, tint = colors.onPrimaryBlue)
            }
        }
    }
}

private fun PdfViewport.toScreen(point: Offset): Offset = Offset((point.x - x) * scale, (point.y - y) * scale)

private fun Rect.covers(other: Rect): Boolean =
    left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

/** Tepi dibulatkan dari koordinat layar agar potongan dan halaman dasarnya tidak bergeser satu piksel. */
private fun DrawScope.drawOnPage(viewport: PdfViewport, bounds: Rect, image: ImageBitmap) {
    val start = viewport.toScreen(bounds.topLeft)
    val end = viewport.toScreen(bounds.bottomRight)
    val left = start.x.roundToInt()
    val top = start.y.roundToInt()
    drawImage(
        image = image,
        dstOffset = IntOffset(left, top),
        dstSize = IntSize((end.x.roundToInt() - left).coerceAtLeast(1), (end.y.roundToInt() - top).coerceAtLeast(1)),
        filterQuality = FilterQuality.Medium,
    )
}

/** Merender irisan [area] dengan halaman di [page] (koordinat dokumen) sebesar [scale]. */
private suspend fun PdfDocumentHolder.renderTile(index: Int, page: Rect, area: Rect, scale: Float): SharpTile? {
    val part = page.intersect(area)
    if (part.width <= 0f || part.height <= 0f) return null
    val region = android.graphics.Rect(
        floor((part.left - page.left) * scale).toInt(),
        floor((part.top - page.top) * scale).toInt(),
        ceil((part.right - page.left) * scale).toInt(),
        ceil((part.bottom - page.top) * scale).toInt(),
    )
    val image = renderRegion(index, page.width * scale, page.height * scale, region) ?: return null
    val bounds = Rect(
        page.left + region.left / scale,
        page.top + region.top / scale,
        page.left + region.right / scale,
        page.top + region.bottom / scale,
    )
    return SharpTile(bounds, image.asImageBitmap())
}
