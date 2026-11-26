package hires.vppdangngoan.vthiresaudio.core.database

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Concurrent scans may run together; destructive maintenance waits for their cancellation. */
object LibraryMutationGate {
    private val state = Mutex()
    private val maintenance = Mutex()
    private val scans = Mutex()

    /** Own temporary artist/album rows through the final orphan cleanup. */
    suspend fun <T> scan(block: suspend () -> T): T = write { scans.withLock { block() } }
    private var writers = 0
    private val jobs = mutableMapOf<Job, Int>()
    private var blocked = false
    private var drained = CompletableDeferred<Unit>().apply { complete(Unit) }
    private val idleActions = mutableListOf<suspend () -> Unit>()

    /** Cleanup cannot see temporary rows from a scan, artwork repair or editor. */
    suspend fun afterWrites(action: suspend () -> Unit) = state.withLock {
        if (writers == 0) action() else { idleActions += action; Unit }
    }

    suspend fun <T> write(block: suspend () -> T): T {
        val job = currentCoroutineContext().job
        state.withLock {
            if (blocked) throw CancellationException("Library maintenance is in progress")
            if (writers++ == 0) drained = CompletableDeferred()
            jobs[job] = (jobs[job] ?: 0) + 1
        }
        try { currentCoroutineContext().ensureActive(); return block() }
        finally { withContext(NonCancellable) { state.withLock {
            val count = (jobs[job] ?: 1) - 1
            if (count == 0) jobs.remove(job) else jobs[job] = count
            if (--writers == 0) {
                val actions = idleActions.toList()
                idleActions.clear()
                try { actions.forEach { it() } }
                finally { drained.complete(Unit) }
            }
        } } }
    }

    /**
     * [write] for short database writes made from the UI: while maintenance (restore, source removal)
     * runs, the write is skipped and null returned, instead of silently ending the caller's coroutine.
     * Keep network calls and translation outside, so they never hold the gate.
     */
    suspend fun <T> writeUnlessMaintaining(block: suspend () -> T): T? = try {
        write(block)
    } catch (cancelled: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    }

    suspend fun <T> maintain(block: suspend () -> T): T = maintenance.withLock {
        val current = currentCoroutineContext().job
        val (wait, active) = state.withLock {
            check(current !in jobs) { "Maintenance cannot run inside a library writer" }
            blocked = true; drained to jobs.keys.toList()
        }
        try {
            active.forEach { it.cancel(CancellationException("Library maintenance requested")) }
            wait.await(); block()
        }
        finally { withContext(NonCancellable) { state.withLock { blocked = false } } }
    }
}

fun CoroutineScope.launchLibraryMutation(block: suspend CoroutineScope.() -> Unit): Job = launch {
    LibraryMutationGate.write { block() }
}
