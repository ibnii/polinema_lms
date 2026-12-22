package id.polinema.lms.core.domain

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Berdetak sekarang lalu tiap menit, untuk layar yang isinya bergantung pada jam. */
fun minuteTicks(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(60_000L)
    }
}
