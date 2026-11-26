package hires.vppdangngoan.vthiresaudio.core.database

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Emits the first value at once, then at most one value per [periodMs], always the latest.
 * Room re-runs a query after every write to its tables; during a library scan that would redraw
 * the home and library screens for every batch.
 */
/**
 * Re-runs [query] when [tables] change, at most once per [periodMs]. Unlike a Room Flow followed by
 * [throttleLatest], which still runs its query after every write and only drops the results, the
 * query itself is skipped, so a scan writing album after album does not keep the database busy.
 */
fun <T> androidx.room.RoomDatabase.observeThrottled(periodMs: Long, vararg tables: String, query: suspend () -> T): Flow<T> =
    invalidationTracker.createFlow(*tables).throttleLatest(periodMs).map { query() }

fun <T> Flow<T>.throttleLatest(periodMs: Long): Flow<T> = flow {
    conflate().collect { value ->
        emit(value)
        delay(periodMs)
    }
}
