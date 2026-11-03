package hires.vppdangngoan.vthiresaudio.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityComponent
import dagger.hilt.android.qualifiers.ActivityContext
import dagger.hilt.android.scopes.ActivityScoped
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController

/**
 * Cung cấp [PlaybackController] theo vòng đời Activity thay vì Singleton toàn app.
 *
 * Lý do dùng @ActivityScoped (không phải @Singleton): controller giữ kết nối
 * MediaController và gọi [PlaybackController.release] trong [android.app.Activity.onDestroy].
 * Nếu là Singleton, xoay màn hình (Activity destroy/recreate) sẽ tái sử dụng instance
 * đã release khiến phát nhạc gãy. Phạm vi Activity giữ đúng hành vi cũ
 * (remember + DisposableEffect) nhưng qua Hilt thay vì khởi tạo thủ công.
 */
@Module
@InstallIn(ActivityComponent::class)
object PlayerModule {

    @Provides
    @ActivityScoped
    fun providePlaybackController(@ActivityContext context: Context): PlaybackController {
        return PlaybackController(context)
    }
}
