package hires.vppdangngoan.vthiresaudio

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class VTHiresAudioApp : Application() {
    override fun onCreate() {
        super.onCreate()
        hires.vppdangngoan.vthiresaudio.source.local.ArtworkRepairWorker.enqueueIfNeeded(this)
    }
}
