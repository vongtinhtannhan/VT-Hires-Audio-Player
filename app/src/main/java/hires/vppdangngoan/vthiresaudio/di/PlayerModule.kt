package hires.vppdangngoan.vthiresaudio.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.ActivityRetainedLifecycle
import dagger.hilt.android.components.ActivityRetainedComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ActivityRetainedScoped
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController

/**
 * Cung cấp [PlaybackController] theo vòng đời "retained" của Activity.
 *
 * Xoay màn hình không kết nối lại MediaController (việc đó truyền lại toàn bộ timeline
 * qua Binder). Không dùng Singleton vì controller phải được release khi Activity kết
 * thúc thật sự, để service có thể dừng khi không còn phát.
 */
@Module
@InstallIn(ActivityRetainedComponent::class)
object PlayerModule {

    @Provides
    @ActivityRetainedScoped
    fun providePlaybackController(
        @ApplicationContext context: Context,
        lifecycle: ActivityRetainedLifecycle,
    ): PlaybackController {
        return PlaybackController(context).also { controller ->
            lifecycle.addOnClearedListener { controller.release() }
        }
    }
}
