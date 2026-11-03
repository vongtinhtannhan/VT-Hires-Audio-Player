package hires.vppdangngoan.vthiresaudio.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.TrackDao
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkDao
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceDao
import hires.vppdangngoan.vthiresaudio.core.database.RoomTrackRepository
import hires.vppdangngoan.vthiresaudio.core.database.TrackRepository
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideMusicDatabase(@ApplicationContext context: Context): MusicDatabase {
        return MusicDatabaseProvider.get(context)
    }

    @Provides
    fun provideTrackDao(database: MusicDatabase): TrackDao {
        return database.trackDao()
    }

    @Provides
    fun provideArtworkDao(database: MusicDatabase): ArtworkDao {
        return database.artworkDao()
    }

    @Provides
    fun provideMusicSourceDao(database: MusicDatabase): MusicSourceDao {
        return database.musicSourceDao()
    }

    @Provides
    @Singleton
    fun provideTrackRepository(trackDao: TrackDao): TrackRepository {
        return RoomTrackRepository(trackDao)
    }

}
