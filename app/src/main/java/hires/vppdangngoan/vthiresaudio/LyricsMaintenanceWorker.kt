package hires.vppdangngoan.vthiresaudio

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity
import hires.vppdangngoan.vthiresaudio.core.database.LyricsTranslationEntity
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.feature.player.OfflineLyricsTranslator
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsProviders
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsRequest
import hires.vppdangngoan.vthiresaudio.feature.settings.TaskControl
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class LyricsMaintenanceWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.write { runWork() }

    private suspend fun runWork(): Result {
        val mode = inputData.getString(KEY_MODE) ?: return Result.failure()
        hires.vppdangngoan.vthiresaudio.core.common.promoteToForeground(this, if (mode == MODE_DOWNLOAD) 2406 else 2407,
            if (mode == MODE_DOWNLOAD) "Đang tải lời bài hát" else "Đang dịch lời bài hát")
        return runCatching {
            when (mode) {
                MODE_DOWNLOAD -> downloadMissingLyrics()
                MODE_TRANSLATE -> translateMissingLyrics(inputData.getString(KEY_LANGUAGE) ?: "vi", inputData.getBoolean(KEY_FORCE, false))
                else -> error("Unknown lyrics maintenance mode")
            }
        }.fold(
            onSuccess = { Result.success(it) },
            onFailure = { if (it is kotlinx.coroutines.CancellationException) throw it; Result.failure(workDataOf(KEY_ERROR to (it.message ?: "Unknown error"))) }
        )
    }

    private suspend fun downloadMissingLyrics(): Data {
        val misses = LyricsMissCache(applicationContext)
        val chain = LyricsProviders.chain(applicationContext)
        val providers = LyricsProviders.settings(applicationContext).filter { it.second }.map { it.first }
        try {
            return processLibrary(false, "download") { track ->
                val db = MusicDatabaseProvider.get(applicationContext)
                val artist = track.artistName ?: track.albumArtist
                val seconds = track.durationMs?.div(1000L)?.toInt()
                val query = LyricsMissCache.query(track.title, artist, seconds, providers)
                if (misses.recentlyMissed(track.uri, query)) return@processLibrary false
                val answer = chain.findChecked(LyricsRequest(track.uri, track.title, artist, seconds))
                val result = answer.lookup?.result
                val content = result?.syncedLyrics ?: result?.plainLyrics
                // Remember only a real "no lyrics", never a lookup that could not be made.
                if (content.isNullOrBlank()) { if (answer.complete) misses.remember(track.uri, query); false } else {
                    val lyricId = db.lyricsDao().upsert(LyricsEntity(uri = track.uri, content = content, updatedAt = System.currentTimeMillis()))
                    db.trackDao().setLyricsId(track.id, lyricId)
                    misses.forget(track.uri)
                    true
                }
            }
        } finally { misses.save() }
    }

    private suspend fun translateMissingLyrics(preferredLanguage: String, force: Boolean): Data =
        OfflineLyricsTranslator(reuse = true).use { translator -> translateWith(translator, preferredLanguage, force) }

    private suspend fun translateWith(translator: OfflineLyricsTranslator, preferredLanguage: String, force: Boolean): Data = processLibrary(true, "translate") { track ->
        val db = MusicDatabaseProvider.get(applicationContext)
        val lyrics = track.lyricsId?.let { db.lyricsDao().findById(it)?.content }
        if (lyrics.isNullOrBlank()) false else {
            val source = detectLanguage(lyrics)
            val target = if (source == "vi") "en" else preferredLanguage.trim().lowercase().ifBlank { "vi" }
            val existing = db.lyricsTranslationDao().findByTrackIdAndLanguage(track.id, target)
            if (!force && !existing?.content.isNullOrBlank()) true else {
                db.lyricsTranslationDao().replaceAfterSuccess(track.id, target) {
                    translator.translateLrc(lyrics, source, target).getOrThrow()
                }
                true
            }
        }
    }

    private suspend fun processLibrary(withLyrics: Boolean, mode: String,
        process: suspend (hires.vppdangngoan.vthiresaudio.core.database.TrackEntity) -> Boolean): Data {
        val dao = MusicDatabaseProvider.get(applicationContext).trackDao()
        val total = dao.lyricsWorkCount(withLyrics)
        val completed = AtomicInteger(0)
        val found = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val lastProgressAt = AtomicLong(0)
        val turbo = applicationContext.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).getString("scan_performance", "slow") == "turbo"
        val parallelism = if (!turbo) 1 else if (withLyrics) 2 else 4
        val control = if (withLyrics) TaskControl.LYRICS_TRANSLATE else TaskControl.LYRICS_DOWNLOAD
        var afterId = 0L
        while (true) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val page = dao.lyricsWorkPage(afterId, withLyrics, 64)
            if (page.isEmpty()) break
            afterId = page.last().id
            // Bound both the retained rows and the number of coroutine instances.
            page.chunked(parallelism).forEach { batch -> coroutineScope {
                batch.map { track -> async(Dispatchers.IO) {
                    TaskControl.awaitIfPaused(applicationContext, control)
                    try { if (process(track)) found.incrementAndGet() else failed.incrementAndGet() }
                    catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                    catch (error: Exception) {
                        failed.incrementAndGet()
                        hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(applicationContext, "lyrics-maintenance", error)
                    }
                    val done = completed.incrementAndGet()
                    val now = android.os.SystemClock.elapsedRealtime()
                    val before = lastProgressAt.get()
                    if (now - before >= 350 && lastProgressAt.compareAndSet(before, now)) {
                        setProgress(progress(done, total, track.title, found.get(), failed.get(), mode))
                    }
                } }.awaitAll()
            } }
        }
        setProgress(progress(completed.get(), total, "", found.get(), failed.get(), mode))
        return summary(completed.get(), found.get(), failed.get(), total)
    }

    private fun progress(done: Int, total: Int, title: String, success: Int, failed: Int, mode: String) = workDataOf(
        KEY_DONE to done, KEY_TOTAL to total, KEY_TITLE to title, KEY_SUCCESS to success, KEY_FAILED to failed, KEY_MODE to mode
    )

    private fun summary(done: Int, success: Int, failed: Int, total: Int) = workDataOf(
        KEY_DONE to done, KEY_TOTAL to total, KEY_SUCCESS to success, KEY_FAILED to failed
    )

    private fun detectLanguage(text: String): String {
        val vietnameseMarks = Regex("[ăâđêôơưáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ]", RegexOption.IGNORE_CASE)
        return if (vietnameseMarks.containsMatchIn(text)) "vi" else "en"
    }

    companion object {
        const val UNIQUE_DOWNLOAD = "lyrics-download-missing"
        const val UNIQUE_TRANSLATE = "lyrics-translate-missing"
        const val MODE_DOWNLOAD = "download"
        const val MODE_TRANSLATE = "translate"
        const val KEY_MODE = "mode"
        const val KEY_LANGUAGE = "language"
        const val KEY_FORCE = "force"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_TITLE = "title"
        const val KEY_SUCCESS = "success"
        const val KEY_FAILED = "failed"
        const val KEY_ERROR = "error"
    }
}
