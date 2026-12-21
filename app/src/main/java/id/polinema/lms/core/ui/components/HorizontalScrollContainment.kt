package id.polinema.lms.core.ui.components

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * Menahan sisa geseran horizontal sebuah baris geser (LazyRow) agar tidak diteruskan ke
 * `HorizontalPager` tab utama. Tanpa ini, menggeser baris yang sudah mentok di ujung ikut
 * memindahkan halaman ke tab sebelah.
 *
 * Hanya aktif bila isi baris memang lebih lebar dari layar; baris yang muat tetap meneruskan geseran
 * sehingga tab masih bisa dipindah dari atasnya.
 */
@Composable
fun Modifier.containHorizontalScroll(state: ScrollableState): Modifier {
    val connection = remember(state) {
        object : NestedScrollConnection {
            private val scrollable get() = state.canScrollForward || state.canScrollBackward

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (scrollable) Offset(available.x, 0f) else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (scrollable) Velocity(available.x, 0f) else Velocity.Zero
        }
    }
    return nestedScroll(connection)
}
