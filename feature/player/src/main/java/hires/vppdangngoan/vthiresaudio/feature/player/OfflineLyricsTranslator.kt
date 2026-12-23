package hires.vppdangngoan.vthiresaudio.feature.player

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume

/**
 * With [reuse] the ML Kit translator of each language pair is created and its model loaded once, and
 * kept until [close]; a bulk translation would otherwise load the model again for every song.
 * Without it (one song on screen) the translator is closed after each call.
 */
class OfflineLyricsTranslator(private val reuse: Boolean = false) : AutoCloseable {
    private val translators = HashMap<Pair<String, String>, com.google.mlkit.nl.translate.Translator>()
    private val lock = Mutex()

    suspend fun translateLrc(lrc: String, sourceLanguage: String, targetLanguage: String): Result<String> {
        var translator: com.google.mlkit.nl.translate.Translator? = null
        return try {
            val source = TranslateLanguage.fromLanguageTag(sourceLanguage.lowercase())
                ?: return Result.failure(IllegalArgumentException("Unsupported source language"))
            val target = TranslateLanguage.fromLanguageTag(targetLanguage.lowercase())
                ?: return Result.failure(IllegalArgumentException("Unsupported target language"))
            if (source == target) return Result.success(lrc)
            val activeTranslator = if (reuse) translatorFor(source, target) else Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build(),
            ).also {
                translator = it
                awaitTask(it.downloadModelIfNeeded(DownloadConditions.Builder().build()))
            }
            val output = translateLyricsText(lrc) { awaitTask(activeTranslator.translate(it)) }
            Result.success(output)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            // Some vendor head units ship incomplete Google/ML Kit components.  A
            // failure to create or load the translator must not terminate playback.
            Result.failure(error)
        } finally {
            runCatching { translator?.close() }
        }
    }

    private suspend fun translatorFor(source: String, target: String) = lock.withLock {
        translators[source to target] ?: Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build(),
        ).also { created ->
            try { awaitTask(created.downloadModelIfNeeded(DownloadConditions.Builder().build())) }
            catch (error: Throwable) { runCatching { created.close() }; throw error }
            translators[source to target] = created
        }
    }

    override fun close() {
        translators.values.forEach { runCatching { it.close() } }
        translators.clear()
    }

    companion object {
        /** Languages the translator can produce, as language codes. */
        fun supportedLanguages(): List<String> = TranslateLanguage.getAllLanguages()
    }

    private suspend fun <T> awaitTask(task: com.google.android.gms.tasks.Task<T>): T = suspendCancellableCoroutine { continuation ->
        task.addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
            .addOnFailureListener { if (continuation.isActive) continuation.resumeWith(Result.failure(it)) }
    }
}
