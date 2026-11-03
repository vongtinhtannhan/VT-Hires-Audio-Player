package hires.vppdangngoan.vthiresaudio.feature.player

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CancellationException
import kotlin.coroutines.resume

class OfflineLyricsTranslator {
    suspend fun translateLrc(lrc: String, sourceLanguage: String, targetLanguage: String): Result<String> {
        var translator: com.google.mlkit.nl.translate.Translator? = null
        return try {
            val source = TranslateLanguage.fromLanguageTag(sourceLanguage.lowercase())
                ?: return Result.failure(IllegalArgumentException("Unsupported source language"))
            val target = TranslateLanguage.fromLanguageTag(targetLanguage.lowercase())
                ?: return Result.failure(IllegalArgumentException("Unsupported target language"))
            if (source == target) return Result.success(lrc)
            val activeTranslator = Translation.getClient(
                TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(target).build(),
            )
            translator = activeTranslator
            awaitTask(activeTranslator.downloadModelIfNeeded(DownloadConditions.Builder().build()))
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

    private suspend fun <T> awaitTask(task: com.google.android.gms.tasks.Task<T>): T = suspendCancellableCoroutine { continuation ->
        task.addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
            .addOnFailureListener { if (continuation.isActive) continuation.resumeWith(Result.failure(it)) }
    }
}
