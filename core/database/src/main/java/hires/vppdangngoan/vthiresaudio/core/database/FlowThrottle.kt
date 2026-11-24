package hires.vppdangngoan.vthiresaudio.core.database

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow

/**
 * Emits the first value at once, then at most one value per [periodMs], always the latest.
 * Room re-runs a query after every write to its tables; during a library scan that would redraw
 * the home and library screens for every batch.
 */
fun <T> Flow<T>.throttleLatest(periodMs: Long): Flow<T> = flow {
    conflate().collect { value ->
        emit(value)
        delay(periodMs)
    }
}
