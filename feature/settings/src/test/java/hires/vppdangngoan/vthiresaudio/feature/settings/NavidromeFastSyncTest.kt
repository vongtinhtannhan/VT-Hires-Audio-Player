package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.source.navidrome.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class NavidromeFastSyncTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun fakeApi(calls: MutableList<String>, searchWorks: Boolean, lyricsWork: () -> Boolean = { true }): NavidromeApi =
        java.lang.reflect.Proxy.newProxyInstance(NavidromeApi::class.java.classLoader, arrayOf(NavidromeApi::class.java)) { _, method, _ ->
            calls += method.name
            val songs = listOf(
                Child(id = "1", title = "One", albumId = "a", size = 10, duration = 100),
                Child(id = "2", title = "Two", albumId = "a", size = 20, duration = 200),
            )
            when (method.name) {
                "ping" -> SubsonicResponse(SubsonicStatus("ok"))
                "albums" -> SubsonicResponse(AlbumListStatus("ok", albumList2 = AlbumListPayload(listOf(Child(id = "a", name = "Album", artist = "Artist", songCount = 2)))))
                "searchSongs" -> if (searchWorks) SubsonicResponse(SearchResult3Status("ok", searchResult3 = SearchResult3Payload(songs))) else error("not supported")
                "album" -> SubsonicResponse(AlbumDetailStatus("ok", album = AlbumDetailPayload(songs)))
                "lyricsBySongId" -> if (!lyricsWork()) throw java.io.IOException("offline")
                    else SubsonicResponse(LyricsStatus("ok", lyricsList = LyricsListPayload(listOf(StructuredLyrics(synced = true, line = listOf(LyricLine(1_000, "Hello")))))))
                else -> error("Unexpected API call: ${method.name}")
            }
        } as NavidromeApi

    @Test fun fullSongListingSkipsPerAlbumRequestsAndUnchangedSongs() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val calls = mutableListOf<String>()
            val repository = NavidromeSyncRepository(db, context) { fakeApi(calls, searchWorks = true) }
            assertEquals(2, repository.sync("https://nas", "Alice", "secret"))
            assertFalse("album" in calls)
            assertEquals(2, calls.count { it == "lyricsBySongId" })
            assertNotNull(db.trackDao().findByUri(NavidromeIdentity.uri("https://nas", "Alice", "2")))

            calls.clear()
            assertEquals(2, repository.sync("https://nas", "Alice", "secret"))
            // Nothing changed on the server: no per-album request and no lyric lookups again.
            assertFalse("album" in calls)
            assertFalse("lyricsBySongId" in calls)
            assertNotNull(db.trackDao().findByUri(NavidromeIdentity.uri("https://nas", "Alice", "1")))
        } finally { db.close() }
    }

    @Test fun serverWithoutSongListingFallsBackToAlbums() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val calls = mutableListOf<String>()
            assertEquals(2, NavidromeSyncRepository(db, context) { fakeApi(calls, searchWorks = false) }.sync("https://nas", "Alice", "secret"))
            assertTrue("album" in calls)
        } finally { db.close() }
    }

    @Test fun lyricsThatFailedAreAskedAgainNextSync() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val calls = mutableListOf<String>()
            var lyricsWork = false
            val repository = NavidromeSyncRepository(db, context) { fakeApi(calls, searchWorks = true) { lyricsWork } }
            assertEquals(2, repository.sync("https://nas", "Alice", "secret"))
            val uri = NavidromeIdentity.uri("https://nas", "Alice", "1")
            // The track is in the library even though its lyric lookup failed.
            assertNull(db.trackDao().findByUri(uri)!!.lyricsId)

            lyricsWork = true
            calls.clear()
            repository.sync("https://nas", "Alice", "secret")
            assertEquals(2, calls.count { it == "lyricsBySongId" })
            assertNotNull(db.trackDao().findByUri(uri)!!.lyricsId)
            assertTrue(db.trackDao().findByUri(uri)!!.sidecarFingerprint!!.startsWith("nd1:"))

            calls.clear()
            repository.sync("https://nas", "Alice", "secret")
            assertFalse("lyricsBySongId" in calls)
        } finally { db.close() }
    }
}
