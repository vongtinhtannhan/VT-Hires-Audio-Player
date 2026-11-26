package hires.vppdangngoan.vthiresaudio.core.database

import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Artwork id → image model ([ArtworkFileStore.displayModel]) for list rows. Without it every row that
 * scrolls into view queried the database and checked the file on the main thread, and drew a
 * placeholder first and the cover one frame later. Only found covers are kept, so a cover repaired
 * later still shows up.
 */
object ArtworkModels {
    private val cache = LruCache<Long, Any>(4_000)

    /** What is already known, for the first frame of a row. */
    fun cached(id: Long?): Any? = id?.let { cache.get(it) }

    suspend fun load(dao: ArtworkDao, id: Long?): Any? {
        if (id == null) return null
        cache.get(id)?.let { return it }
        return withContext(Dispatchers.IO) { ArtworkFileStore.displayModel(dao.findById(id)) }?.also { cache.put(id, it) }
    }

    fun clear() = cache.evictAll()
}
