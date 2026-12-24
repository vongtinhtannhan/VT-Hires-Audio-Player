package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import androidx.paging.PagingSource

private const val FILTERED_SONGS = " FROM library_tracks AS tracks LEFT JOIN music_sources ON music_sources.id = tracks.sourceId WHERE (:sourceType = 'all' OR LOWER(music_sources.type) = LOWER(:sourceType)) AND (:quality = 'all' OR LOWER(tracks.qualityCategory) = LOWER(:quality)) AND (:query = '' OR tracks.searchKey GLOB :queryPattern OR tracks.albumId IN (SELECT id FROM albums WHERE titleSort GLOB :queryPattern))"


/** Pattern for `searchKey GLOB`. The key is lower case with diacritics removed (SQLite's own
 * case folding is ASCII only), so the query gets the same treatment; user wildcards are escaped. */
fun literalSearchGlob(query: String): String = buildString {
    append('*')
    hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(query).forEach { char ->
        when (char) {
            '*' -> append("[*]")
            '?' -> append("[?]")
            '[' -> append("[[]")
            ']' -> append("[]]")
            else -> append(char)
        }
    }
    append('*')
}

data class SongLetterBucket(val letter: String, val count: Int)

data class QueueTrack(val id: Long, val uri: String, val title: String, val albumArtist: String?, val artistId: Long?, val codec: String?, val bitDepth: Int?, val sampleRate: Int?, val qualityCategory: String, val artistName: String? = null) {
    fun entity() = TrackEntity(id = id, sourceId = 0, uri = uri, title = title, albumArtist = albumArtist, artistId = artistId, artistName = artistName, codec = codec, bitDepth = bitDepth, sampleRate = sampleRate, qualityCategory = qualityCategory)
}
private const val QUEUE_COLUMNS = "SELECT tracks.id, tracks.uri, tracks.title, tracks.albumArtist, tracks.artistId, tracks.codec, tracks.bitDepth, tracks.sampleRate, tracks.qualityCategory, tracks.artistName"

data class LibraryGroup(val groupKey: String?, val count: Int, val artworkId: Long?, val albumId: Long?, val title: String?, val subtitle: String?)

data class TrackFolder(val id: Long, val folder: String?, val folderPath: String?)

data class AutoPlaylistSummary(val groupKey: String, val count: Int, val artworkId: Long?)

private const val GROUP_KEY = "CASE :kind WHEN 'album' THEN CAST(tracks.albumId AS TEXT) WHEN 'artist' THEN NULLIF(TRIM(COALESCE(tracks.artistName, tracks.albumArtist), char(9) || char(10) || char(13) || ' '), '') WHEN 'genre' THEN NULLIF(TRIM(tracks.genre, char(9) || char(10) || char(13) || ' '), '') WHEN 'year' THEN CAST(tracks.year AS TEXT) ELSE tracks.sourceId || ':' || COALESCE(tracks.folderPath, tracks.folder, '') END"

@Dao
interface TrackDao {
    @Query(QUEUE_COLUMNS + FILTERED_SONGS + SONG_ORDER)
    suspend fun queueSnapshot(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<QueueTrack>

    @Query(QUEUE_COLUMNS + FILTERED_SONGS + ADDED_ORDER)
    suspend fun queueByAdded(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<QueueTrack>

    @Query(QUEUE_COLUMNS + FILTERED_SONGS + PLAYED_ORDER)
    suspend fun queueByPlayed(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<QueueTrack>

    @Query(QUEUE_COLUMNS + FILTERED_SONGS + ARTIST_ORDER)
    suspend fun queueByArtist(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<QueueTrack>

    @Query(QUEUE_COLUMNS + FILTERED_SONGS + DURATION_ORDER)
    suspend fun queueByDuration(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<QueueTrack>

    @Query(QUEUE_COLUMNS + FILTERED_SONGS + QUALITY_ORDER)
    suspend fun queueByQuality(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<QueueTrack>

    /** The filtered library in the order the song list shows it. */
    suspend fun sortedQueueSnapshot(sort: SongSort, sourceType: String, quality: String, query: String): List<QueueTrack> = when (sort) {
        SongSort.TITLE -> queueSnapshot(sourceType, quality, query)
        SongSort.ADDED -> queueByAdded(sourceType, quality, query)
        SongSort.PLAYED -> queueByPlayed(sourceType, quality, query)
        SongSort.ARTIST -> queueByArtist(sourceType, quality, query)
        SongSort.DURATION -> queueByDuration(sourceType, quality, query)
        SongSort.QUALITY -> queueByQuality(sourceType, quality, query)
    }

    suspend fun filteredIds(sort: SongSort, sourceType: String, quality: String, query: String): List<Long> =
        sortedQueueSnapshot(sort, sourceType, quality, query).map { it.id }

    @Query("SELECT * FROM library_tracks AS tracks WHERE id IN (:ids)")
    suspend fun tracksByIds(ids: List<Long>): List<TrackEntity>

    /** The visible songs among [ids], in the order of [ids]. */
    suspend fun tracksInOrder(ids: List<Long>): List<TrackEntity> {
        val byId = ids.distinct().chunked(500).flatMap { tracksByIds(it) }.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    @Query("UPDATE tracks SET isFavorite = :favorite, favoriteAt = CASE WHEN :favorite = 1 THEN :changedAt ELSE NULL END WHERE id IN (:ids) AND isFavorite != :favorite")
    suspend fun setFavoritesChunk(ids: List<Long>, favorite: Boolean, changedAt: Long)

    /** One transaction, so observers refresh once. Songs already in the wanted state keep their date. */
    @Transaction
    suspend fun setFavorites(ids: List<Long>, favorite: Boolean, changedAt: Long = System.currentTimeMillis()) {
        ids.distinct().chunked(500).forEach { setFavoritesChunk(it, favorite, changedAt) }
    }

    @Query("SELECT tracks.*" + FILTERED_SONGS + " AND (:uri = '' OR tracks.uri = :uri) ORDER BY CASE WHEN :shuffle THEN RANDOM() END, tracks.titleSort, tracks.id LIMIT 1")
    suspend fun queueStart(sourceType: String, quality: String, query: String, uri: String, shuffle: Boolean, queryPattern: String = literalSearchGlob(query)): TrackEntity?

    @Query("SELECT " + GROUP_KEY + " AS groupKey, COUNT(*) AS count, MIN(tracks.artworkId) AS artworkId, CASE WHEN :kind = 'album' THEN tracks.albumId ELSE NULL END AS albumId, CASE WHEN :kind = 'album' THEN (SELECT title FROM albums WHERE id = tracks.albumId) WHEN :kind = 'folder' THEN MIN(tracks.folder) ELSE NULL END AS title, MIN(tracks.albumArtist) AS subtitle" + FILTERED_SONGS + " AND (:kind != 'album' OR tracks.albumId IS NOT NULL) GROUP BY " + GROUP_KEY + " ORDER BY CASE WHEN :kind = 'year' THEN -CAST(" + GROUP_KEY + " AS INTEGER) END")
    fun observeLibraryGroups(kind: String, sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): Flow<List<LibraryGroup>>

    /** Tracks of one album picked at random among those with a song matching the library filter, in disc/track order. */
    @Query("SELECT tracks.*" + FILTERED_SONGS + " AND tracks.albumId = (SELECT tracks.albumId" + FILTERED_SONGS + " AND tracks.albumId IS NOT NULL GROUP BY tracks.albumId ORDER BY RANDOM() LIMIT 1) ORDER BY tracks.discNumber, tracks.trackNumber, tracks.titleSort, tracks.id")
    suspend fun randomFilteredAlbumTracks(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<TrackEntity>

    @Query("SELECT tracks.*" + FILTERED_SONGS + " AND tracks.sourceId = :sourceId AND tracks.folderPath = :folderPath" + SONG_ORDER)
    suspend fun filteredFolderTracks(sourceId: Long, folderPath: String, sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE sourceId = :sourceId AND uri LIKE 'navidrome://%'")
    suspend fun navidromeSourceTracks(sourceId: Long): List<TrackEntity>

    @Query("UPDATE tracks SET uri = :newUri WHERE id = :id")
    suspend fun migrateTrackUri(id: Long, newUri: String)

    @Query("UPDATE lyrics SET uri = :newUri WHERE id = :id")
    suspend fun migrateLyricsUriById(id: Long, newUri: String)

    @Query("UPDATE library_exclusions SET `key` = :newUri WHERE sourceId = :sourceId AND kind = 'track' AND `key` = :oldUri")
    suspend fun migrateExclusionUri(sourceId: Long, oldUri: String, newUri: String)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackRow(track: TrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrackRows(tracks: List<TrackEntity>)

    /** Always stores fresh sort/search keys, whoever builds the entity. */
    suspend fun insertScannedTrack(track: TrackEntity): Long = insertTrackRow(track.withSortKeys())

    suspend fun insertScannedTracks(tracks: List<TrackEntity>) = insertTrackRows(tracks.map { it.withSortKeys() })

    @Query("SELECT * FROM library_exclusions WHERE sourceId IN (:sourceIds)")
    suspend fun exclusionRules(sourceIds: List<Long>): List<LibraryExclusionEntity>

    @Query("SELECT * FROM tracks WHERE uri IN (:uris)")
    suspend fun findIncludingExcluded(uris: List<String>): List<TrackEntity>

    @Transaction
    suspend fun upsert(track: TrackEntity): Long {
        val excluded = exclusionRules(listOf(track.sourceId)).any { it.matches(track) }
        val previous = findBySourceUri(track.sourceId, track.uri)
        val preserved = if (excluded && previous != null) track.preservingUserData(previous) else track
        return insertTrackRow(preserved.normalizedMetadata(previous).copy(folder = libraryFolderKey(track), folderPath = libraryFolderPath(track), isExcluded = excluded))
    }

    @Transaction
    suspend fun upsertAll(tracks: List<TrackEntity>, preserveUserData: Boolean = false) {
        if (tracks.isEmpty()) return
        val rules = tracks.map { it.sourceId }.distinct().chunked(500)
            .flatMap { exclusionRules(it) }.groupBy { it.sourceId }
        val previous = tracks.map { it.uri }.distinct().chunked(500).flatMap { findIncludingExcluded(it) }
            .associateBy { it.sourceId to it.uri }
        insertTrackRows(tracks.map { track ->
            val hidden = rules[track.sourceId].orEmpty().any { it.matches(track) }
            val old = previous[track.sourceId to track.uri]
            val preserved = if (old != null && (hidden || preserveUserData)) {
                track.preservingUserData(old).copy(playCount = maxOf(old.playCount, track.playCount))
            } else track
            preserved.normalizedMetadata(old).copy(folder = libraryFolderKey(track), folderPath = libraryFolderPath(track), isExcluded = hidden)
        })
    }

    @Query("SELECT * FROM tracks WHERE id > :afterId AND (uri LIKE 'content://%' OR uri LIKE 'file://%') ORDER BY id LIMIT :limit")
    suspend fun artworkRepairPage(afterId: Long, limit: Int): List<TrackEntity>

    @Query("UPDATE tracks SET artworkId = :artworkId WHERE id = :trackId AND (artworkId = :expected OR (artworkId IS NULL AND :expected IS NULL))")
    suspend fun repairArtworkLink(trackId: Long, expected: Long?, artworkId: Long): Int

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY titleSort")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE albumId = :albumId ORDER BY discNumber, trackNumber, titleSort")
    fun observeByAlbum(albumId: Long): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE albumId = :albumId ORDER BY discNumber, trackNumber, titleSort")
    suspend fun getByAlbumId(albumId: Long): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN albums ON albums.id = tracks.albumId WHERE albums.title = :title ORDER BY tracks.discNumber, tracks.trackNumber, tracks.titleSort")
    fun observeByAlbumTitle(title: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE trim(COALESCE(artistName, albumArtist), char(9) || char(10) || char(13) || ' ') = :artist ORDER BY titleSort")
    fun observeByArtist(artist: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE COALESCE(artistName, albumArtist) IS NULL OR trim(COALESCE(artistName, albumArtist), char(9) || char(10) || char(13) || ' ') = '' OR COALESCE(artistName, albumArtist) = :label ORDER BY titleSort")
    fun observeUnknownArtist(label: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE trim(genre, char(9) || char(10) || char(13) || ' ') = :genre ORDER BY titleSort")
    fun observeByGenre(genre: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE genre IS NULL OR trim(genre, char(9) || char(10) || char(13) || ' ') = '' OR genre = :label ORDER BY titleSort")
    fun observeUnknownGenre(label: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE year = :year ORDER BY titleSort")
    fun observeByYear(year: Int): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE year IS NULL ORDER BY titleSort")
    fun observeUnknownYear(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE folder = :folder ORDER BY titleSort")
    fun observeByFolderName(folder: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE folderPath = :folderPath AND sourceId = :sourceId ORDER BY titleSort")
    fun observeByFolderPath(sourceId: Long, folderPath: String): Flow<List<TrackEntity>>

    /** [folder] is a folder group key, or a bare folder name from an old link. */
    fun observeByFolder(folder: String): Flow<List<TrackEntity>> =
        LibraryFolderRef.parse(folder)?.let { observeByFolderPath(it.sourceId, it.path) } ?: observeByFolderName(folder)

    @androidx.room.Update(entity = TrackEntity::class)
    suspend fun updateFolders(folders: List<TrackFolder>)

    @Query("SELECT * FROM library_tracks AS tracks WHERE title LIKE '%' || :query || '%' ORDER BY titleSort")
    fun search(query: String): Flow<List<TrackEntity>>

    @Query("DELETE FROM tracks WHERE sourceId = :sourceId")
    suspend fun deleteAllForSource(sourceId: Long)

    @Query("SELECT * FROM tracks WHERE sourceId = :sourceId AND uri = :uri LIMIT 1")
    suspend fun findBySourceUri(sourceId: Long, uri: String): TrackEntity?

    /** What a rescan needs to decide "unchanged", for every track of a source in one query. */
    @Query("SELECT id, uri, fileSize, modifiedAt, sidecarFingerprint, metadataVersion, title, artworkId, folder, folderPath FROM tracks WHERE sourceId = :sourceId")
    suspend fun scanSnapshot(sourceId: Long): List<ScanSnapshotRow>

    /** Visible tracks with a known duration; [DuplicateFinder] groups them. */
    @Query("SELECT id, sourceId, uri, title, artistName, albumArtist, durationMs, codec, bitrate, sampleRate, bitDepth, fileSize, qualityCategory FROM library_tracks WHERE durationMs IS NOT NULL AND durationMs > 0")
    suspend fun duplicateCandidates(): List<DuplicateCandidate>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE uri = :uri ORDER BY isExcluded, id LIMIT 1")
    suspend fun findByUri(uri: String): TrackEntity?

    @Query("SELECT * FROM tracks WHERE uri = :uri ORDER BY isExcluded, id LIMIT 1")
    fun observeByUri(uri: String): Flow<TrackEntity?>

    @Query("SELECT * FROM library_tracks AS tracks WHERE uri IN (:uris)")
    suspend fun findByUris(uris: List<String>): List<TrackEntity>

    /** A cover already used in this album by the same album artist (same-named albums share one album row). */
    @Query("SELECT artworkId FROM library_tracks AS tracks WHERE albumId = :albumId AND COALESCE(albumArtist, '') = COALESCE(:albumArtist, '') AND artworkId IS NOT NULL LIMIT 1")
    suspend fun findFirstArtworkId(albumId: Long, albumArtist: String?): Long?

    @Query("UPDATE tracks SET playCount = playCount + 1, lastPlayedAt = :playedAt WHERE id = :trackId")
    suspend fun recordPlay(trackId: Long, playedAt: Long)

    @Query("SELECT * FROM library_tracks AS tracks WHERE isFavorite = 1 ORDER BY titleSort")
    fun observeFavorites(): Flow<List<TrackEntity>>

    @Query("SELECT 'favorites' AS groupKey, COUNT(*) AS count, MIN(artworkId) AS artworkId FROM library_tracks AS tracks WHERE isFavorite = 1 UNION ALL SELECT qualityCategory, COUNT(*), MIN(artworkId) FROM library_tracks AS tracks GROUP BY qualityCategory")
    fun observeAutoPlaylistSummaries(): Flow<List<AutoPlaylistSummary>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE qualityCategory = :quality ORDER BY titleSort")
    fun observeByQuality(quality: String): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY playCount DESC, lastPlayedAt DESC LIMIT 50")
    fun observeMostPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY playCount DESC, lastPlayedAt DESC LIMIT 50")
    suspend fun getMostPlayed(): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY dateAdded DESC LIMIT 50")
    suspend fun getRecentlyAdded(): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks WHERE playCount = 0 ORDER BY dateAdded DESC, titleSort LIMIT 50")
    suspend fun getUnplayed(): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks WHERE isFavorite = 1 ORDER BY titleSort LIMIT :limit")
    suspend fun getFavoritePreview(limit: Int): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playback_history ON tracks.id = playback_history.trackId GROUP BY tracks.id ORDER BY MAX(playback_history.playedAt) DESC LIMIT :limit")
    suspend fun getHistoryPreview(limit: Int): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY dateAdded DESC LIMIT 50")
    fun observeRecentlyAdded(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE playCount = 0 ORDER BY dateAdded DESC, titleSort LIMIT 50")
    fun observeUnplayed(): Flow<List<TrackEntity>>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playback_history ON tracks.id = playback_history.trackId GROUP BY tracks.id ORDER BY MAX(playback_history.playedAt) DESC")
    fun observeHistory(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE isFavorite = 1 ORDER BY titleSort LIMIT :limit")
    fun observeFavoritePreview(limit: Int): Flow<List<TrackEntity>>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playback_history ON tracks.id = playback_history.trackId GROUP BY tracks.id ORDER BY MAX(playback_history.playedAt) DESC LIMIT :limit")
    fun observeHistoryPreview(limit: Int): Flow<List<TrackEntity>>

    @Query("UPDATE tracks SET isFavorite = :favorite, favoriteAt = CASE WHEN :favorite = 1 THEN :changedAt ELSE NULL END WHERE id = :trackId")
    suspend fun setFavorite(trackId: Long, favorite: Boolean, changedAt: Long = System.currentTimeMillis())

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY dateAdded DESC LIMIT :limit")
    suspend fun getRecentlyAdded(limit: Int): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playback_history ON tracks.id = playback_history.trackId GROUP BY tracks.id ORDER BY MAX(playback_history.playedAt) DESC LIMIT :limit")
    suspend fun getRecentlyPlayed(limit: Int): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY playCount DESC, lastPlayedAt DESC LIMIT :limit")
    suspend fun getMostPlayed(limit: Int): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks WHERE qualityCategory = :quality ORDER BY titleSort LIMIT :limit OFFSET :offset")
    suspend fun getQualityPage(quality: String, limit: Int, offset: Int): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks WHERE isFavorite = 1 ORDER BY favoriteAt DESC, dateAdded DESC LIMIT :limit")
    suspend fun getNewestFavorites(limit: Int): List<TrackEntity>

    @Query("UPDATE tracks SET lyricsId = :lyricsId WHERE id = :trackId")
    suspend fun setLyricsId(trackId: Long, lyricsId: Long?)

    /** Ends a Navidrome lyric lookup: links what was found and stores the final fingerprint. */
    @Query("UPDATE tracks SET lyricsId = COALESCE(lyricsId, :lyricsId), sidecarFingerprint = :fingerprint WHERE sourceId = :sourceId AND uri = :uri AND sidecarFingerprint = :pending")
    suspend fun finishPendingLyrics(sourceId: Long, uri: String, pending: String, fingerprint: String, lyricsId: Long?)

    @Query("UPDATE tracks SET metadataEdited = 0, metadataVersion = 0 WHERE id = :trackId")
    suspend fun clearMetadataOverride(trackId: Long)

    @Query("UPDATE tracks SET artworkId = :artworkId WHERE id = :trackId")
    suspend fun setArtworkId(trackId: Long, artworkId: Long?)

    @Query("UPDATE tracks SET title = :title, titleSort = :titleSort, searchKey = :searchKey, albumArtist = :albumArtist, genre = :genre, year = :year, trackNumber = :trackNumber, discNumber = :discNumber, artistId = :artistId, artistName = :artistName, albumId = :albumId, metadataEdited = 1 WHERE id = :trackId")
    suspend fun writeEditedMetadata(trackId: Long, title: String, titleSort: String, searchKey: String, albumArtist: String?, genre: String?, year: Int?, trackNumber: Int?, discNumber: Int?, artistId: Long?, artistName: String?, albumId: Long?)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEditedArtist(artist: ArtistEntity): Long
    @Query("SELECT id FROM artists WHERE name = :name LIMIT 1")
    suspend fun editedArtistId(name: String): Long?
    @Query("UPDATE albums SET artistId = :artistId, year = COALESCE(:year, year) WHERE id = :albumId")
    suspend fun setAlbumOwner(albumId: Long, artistId: Long?, year: Int?)

    @Transaction
    suspend fun updateMetadata(trackId: Long, title: String, albumArtist: String?, genre: String?, year: Int?, trackNumber: Int?, discNumber: Int?) =
        editMetadata(trackId, title, albumArtist, albumArtist, genre, year, trackNumber, discNumber)

    @Transaction
    suspend fun editMetadata(trackId: Long, title: String, artist: String?, albumArtist: String?, genre: String?, year: Int?, trackNumber: Int?, discNumber: Int?) {
        val track = findById(trackId) ?: return
        fun clean(value: String?) = value?.trim()?.takeIf { it.isNotEmpty() }?.let(hires.vppdangngoan.vthiresaudio.core.model.MetadataText::nfc)
        suspend fun artistId(value: String?): Long? = clean(value)?.let { name ->
            val inserted = insertEditedArtist(ArtistEntity(name = name))
            if (inserted > 0) inserted else editedArtistId(name)
        }
        val performerId = artistId(artist)
        val ownerId = artistId(albumArtist ?: artist)
        // An album is identified by its title alone (see [LibraryDao.upsertAlbum]), so the track stays in
        // its album and the edited album artist becomes that album's artist.
        val albumId = track.albumId
        if (albumId != null && ownerId != null) setAlbumOwner(albumId, ownerId, year)
        val cleanTitle = requireNotNull(clean(title))
        val cleanOwner = clean(albumArtist ?: artist)
        val cleanGenre = clean(genre)
        writeEditedMetadata(trackId, cleanTitle, hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(cleanTitle),
            searchKeyOf(cleanTitle, clean(artist), cleanOwner, cleanGenre, year),
            cleanOwner, cleanGenre, year, trackNumber, discNumber, performerId, clean(artist), albumId)
    }

    @Query("SELECT tracks.* FROM library_tracks AS tracks LEFT JOIN lyrics ON lyrics.id = tracks.lyricsId WHERE tracks.lyricsId IS NULL OR lyrics.content IS NULL OR TRIM(lyrics.content) = '' ORDER BY tracks.titleSort")
    suspend fun getTracksMissingLyrics(): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks LEFT JOIN lyrics_translations ON lyrics_translations.trackId = tracks.id AND LOWER(lyrics_translations.language) = LOWER(:language) WHERE tracks.lyricsId IS NOT NULL AND lyrics_translations.trackId IS NULL ORDER BY tracks.titleSort")
    suspend fun getTracksMissingTranslation(language: String): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN lyrics ON lyrics.id = tracks.lyricsId WHERE lyrics.content IS NOT NULL AND TRIM(lyrics.content) <> '' ORDER BY tracks.titleSort")
    suspend fun getTracksWithLyrics(): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks LEFT JOIN lyrics ON lyrics.id = tracks.lyricsId WHERE tracks.id > :afterId AND (:withLyrics = 0 AND (tracks.lyricsId IS NULL OR lyrics.content IS NULL OR TRIM(lyrics.content) = '') OR :withLyrics = 1 AND lyrics.content IS NOT NULL AND TRIM(lyrics.content) <> '') ORDER BY tracks.id LIMIT :limit")
    suspend fun lyricsWorkPage(afterId: Long, withLyrics: Boolean, limit: Int): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM library_tracks AS tracks LEFT JOIN lyrics ON lyrics.id = tracks.lyricsId WHERE (:withLyrics = 0 AND (tracks.lyricsId IS NULL OR lyrics.content IS NULL OR TRIM(lyrics.content) = '') OR :withLyrics = 1 AND lyrics.content IS NOT NULL AND TRIM(lyrics.content) <> '')")
    suspend fun lyricsWorkCount(withLyrics: Boolean): Int

    fun pagingSongs(sourceType: String, quality: String = "all"): PagingSource<Int, TrackEntity> =
        pagingFilteredSongs(sourceType, quality, "")

    fun pagingSearch(sourceType: String, ftsQuery: String, quality: String = "all"): PagingSource<Int, TrackEntity> =
        pagingFilteredSongs(sourceType, quality, ftsQuery)

    @Query("SELECT tracks.*" + FILTERED_SONGS + SONG_ORDER)
    fun pagingFilteredSongs(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): PagingSource<Int, TrackEntity>

    @Query("SELECT tracks.*" + FILTERED_SONGS + ADDED_ORDER)
    fun pagingByAdded(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): PagingSource<Int, TrackEntity>

    @Query("SELECT tracks.*" + FILTERED_SONGS + PLAYED_ORDER)
    fun pagingByPlayed(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): PagingSource<Int, TrackEntity>

    @Query("SELECT tracks.*" + FILTERED_SONGS + ARTIST_ORDER)
    fun pagingByArtist(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): PagingSource<Int, TrackEntity>

    @Query("SELECT tracks.*" + FILTERED_SONGS + DURATION_ORDER)
    fun pagingByDuration(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): PagingSource<Int, TrackEntity>

    @Query("SELECT tracks.*" + FILTERED_SONGS + QUALITY_ORDER)
    fun pagingByQuality(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): PagingSource<Int, TrackEntity>

    fun pagingSortedSongs(sort: SongSort, sourceType: String, quality: String, query: String): PagingSource<Int, TrackEntity> = when (sort) {
        SongSort.TITLE -> pagingFilteredSongs(sourceType, quality, query)
        SongSort.ADDED -> pagingByAdded(sourceType, quality, query)
        SongSort.PLAYED -> pagingByPlayed(sourceType, quality, query)
        SongSort.ARTIST -> pagingByArtist(sourceType, quality, query)
        SongSort.DURATION -> pagingByDuration(sourceType, quality, query)
        SongSort.QUALITY -> pagingByQuality(sourceType, quality, query)
    }

    @Query("SELECT tracks.*" + FILTERED_SONGS + SONG_ORDER)
    fun observeFilteredSongs(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): Flow<List<TrackEntity>>

    @Query("SELECT COUNT(*)" + FILTERED_SONGS)
    fun observeFilteredSongCount(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): Flow<Int>

    // Keep separate non-Latin/punctuation buckets in SQLite sort order. Their
    // cumulative counts give the first # position without transferring titles.
    @Query("SELECT CASE WHEN SUBSTR(tracks.titleSort, 1, 1) BETWEEN 'a' AND 'z' THEN UPPER(SUBSTR(tracks.titleSort, 1, 1)) ELSE '#' END AS letter, COUNT(*) AS count" + FILTERED_SONGS + " GROUP BY SUBSTR(tracks.titleSort, 1, 1) ORDER BY MIN(tracks.titleSort)")
    fun observeFilteredLetterBuckets(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): Flow<List<SongLetterBucket>>

    @Query("SELECT tracks.*" + FILTERED_SONGS + SONG_ORDER)
    suspend fun getFilteredPlaybackTracks(sourceType: String, quality: String, query: String, queryPattern: String = literalSearchGlob(query)): List<TrackEntity>

    @Query("SELECT tracks.*" + FILTERED_SONGS + SONG_ORDER + " LIMIT :limit OFFSET :offset")
    suspend fun getFilteredPlaybackPage(sourceType: String, quality: String, query: String, limit: Int, offset: Int, queryPattern: String = literalSearchGlob(query)): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks LEFT JOIN music_sources ON music_sources.id = tracks.sourceId WHERE (:sourceType = 'all' OR LOWER(music_sources.type) = LOWER(:sourceType)) ORDER BY tracks.titleSort LIMIT :limit")
    suspend fun getPlaybackSeed(sourceType: String, limit: Int = 50): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM library_tracks AS tracks LEFT JOIN music_sources ON music_sources.id = tracks.sourceId WHERE (:sourceType = 'all' OR LOWER(music_sources.type) = LOWER(:sourceType)) AND (tracks.titleSort < :titleSort OR (tracks.titleSort = :titleSort AND tracks.id < :trackId))")
    suspend fun countPlaybackBefore(sourceType: String, titleSort: String, trackId: Long): Int

    @Query("SELECT tracks.* FROM library_tracks AS tracks LEFT JOIN music_sources ON music_sources.id = tracks.sourceId WHERE (:sourceType = 'all' OR LOWER(music_sources.type) = LOWER(:sourceType)) ORDER BY tracks.titleSort, tracks.id LIMIT :limit OFFSET :offset")
    suspend fun getPlaybackPage(sourceType: String, limit: Int, offset: Int): List<TrackEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordSeen(item: ScanSeenEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun recordSeenBatch(items: List<ScanSeenEntity>)

    @Query("DELETE FROM scan_seen WHERE sourceId = :sourceId")
    suspend fun clearSeen(sourceId: Long)

    @Query("DELETE FROM tracks WHERE sourceId = :sourceId AND uri NOT IN (SELECT uri FROM scan_seen WHERE sourceId = :sourceId AND generation = :generation)")
    suspend fun deleteNotSeen(sourceId: Long, generation: Long)

    @Query("SELECT * FROM tracks WHERE sourceId = :sourceId AND uri NOT IN (SELECT uri FROM scan_seen WHERE sourceId = :sourceId AND generation = :generation)")
    suspend fun notSeenTracks(sourceId: Long, generation: Long): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE sourceId = :sourceId AND scanGeneration = :generation")
    suspend fun tracksOfGeneration(sourceId: Long, generation: Long): List<TrackEntity>

    @Query("UPDATE playback_history SET trackId = :newId WHERE trackId = :oldId")
    suspend fun moveHistory(oldId: Long, newId: Long)

    @Query("UPDATE OR REPLACE playlist_tracks SET trackId = :newId WHERE trackId = :oldId")
    suspend fun movePlaylistLinks(oldId: Long, newId: Long)

    @Query("UPDATE OR REPLACE lyrics_translations SET trackId = :newId WHERE trackId = :oldId")
    suspend fun moveTranslations(oldId: Long, newId: Long)

    /**
     * A renamed or moved file gets a new URI, so a rescan would otherwise delete its row and, with it,
     * the listening history, playlist membership, favourite and play count. Before [deleteNotSeen],
     * pair each track that disappeared with one that appeared in this scan when they are clearly the same
     * file (same size, same folded title, duration within 2 s, and the pairing is unique both ways), and
     * move the user data to the new row. [knownUris] are the source's URIs before the scan started.
     * Returns the number of tracks relinked.
     */
    @Transaction
    suspend fun relinkMovedTracks(sourceId: Long, generation: Long, knownUris: Set<String>): Int {
        val appeared = tracksOfGeneration(sourceId, generation).filter { it.uri !in knownUris }
        if (appeared.isEmpty()) return 0
        val appearedIds = appeared.mapTo(HashSet()) { it.id }
        // Only rows that existed before this scan can have moved.
        val vanished = notSeenTracks(sourceId, generation).filter { it.id !in appearedIds && it.uri in knownUris }
        if (vanished.isEmpty()) return 0
        fun key(track: TrackEntity): Pair<Long, String>? {
            val size = track.fileSize?.takeIf { it > 0 } ?: return null
            return size to hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(track.title)
        }
        fun sameDuration(a: TrackEntity, b: TrackEntity) = a.durationMs == null || b.durationMs == null ||
            kotlin.math.abs(a.durationMs - b.durationMs) <= 2_000L
        val appearedByKey = appeared.groupBy(::key)
        val vanishedByKey = vanished.groupBy(::key)
        val rules = exclusionRules(listOf(sourceId))
        var relinked = 0
        for (old in vanished) {
            val k = key(old) ?: continue
            val targets = appearedByKey[k].orEmpty().filter { sameDuration(old, it) }
            val rivals = vanishedByKey[k].orEmpty().filter { targets.singleOrNull()?.let { t -> sameDuration(it, t) } == true }
            val target = targets.singleOrNull()?.takeIf { rivals.size == 1 } ?: continue
            moveHistory(old.id, target.id)
            movePlaylistLinks(old.id, target.id)
            moveTranslations(old.id, target.id)
            val hiddenByRule = rules.any { it.kind == "track" && it.key == old.uri }
            if (hiddenByRule) migrateExclusionUri(sourceId, old.uri, target.uri)
            val edited = if (old.metadataEdited) target.copy(
                title = old.title, albumArtist = old.albumArtist, genre = old.genre, year = old.year,
                trackNumber = old.trackNumber, discNumber = old.discNumber, artistId = old.artistId,
                artistName = old.artistName, albumId = old.albumId, metadataEdited = true,
            ) else target
            insertTrackRow(edited.copy(
                dateAdded = old.dateAdded, playCount = old.playCount + target.playCount,
                lastPlayedAt = listOfNotNull(old.lastPlayedAt, target.lastPlayedAt).maxOrNull(),
                isFavorite = old.isFavorite || target.isFavorite, favoriteAt = old.favoriteAt ?: target.favoriteAt,
                lyricsId = target.lyricsId ?: old.lyricsId, artworkId = target.artworkId ?: old.artworkId,
                isExcluded = target.isExcluded || hiddenByRule,
            ).withSortKeys())
            relinked++
        }
        return relinked
    }

    @Query("SELECT * FROM albums WHERE id = :id LIMIT 1")
    suspend fun findAlbumById(id: Long): AlbumEntity?
    @Query("SELECT * FROM artists WHERE id = :id LIMIT 1")
    suspend fun findArtistById(id: Long): ArtistEntity?

    @Query("SELECT * FROM albums WHERE EXISTS (SELECT 1 FROM library_tracks WHERE albumId = albums.id) ORDER BY titleSort, id LIMIT :limit OFFSET :offset")
    suspend fun getAlbumsPage(limit: Int, offset: Int): List<AlbumEntity>

    @Query("SELECT * FROM artists WHERE EXISTS (SELECT 1 FROM library_tracks WHERE artistId = artists.id) ORDER BY nameSort, id LIMIT :limit OFFSET :offset")
    suspend fun getArtistsPage(limit: Int, offset: Int): List<ArtistEntity>

    @Query("SELECT * FROM library_tracks AS tracks WHERE albumId = :albumId ORDER BY discNumber, trackNumber, titleSort LIMIT :limit OFFSET :offset")
    suspend fun getAlbumTracksPage(albumId: Long, limit: Int, offset: Int): List<TrackEntity>

    // UNION instead of OR so the artistId branch can use index_tracks_artistId.
    @Query("SELECT * FROM (SELECT tracks.* FROM library_tracks AS tracks WHERE artistId = :artistId UNION SELECT tracks.* FROM library_tracks AS tracks WHERE COALESCE(artistName, albumArtist) = :artistName) ORDER BY titleSort, id LIMIT :limit OFFSET :offset")
    suspend fun getArtistTracksPage(artistId: Long, artistName: String, limit: Int, offset: Int): List<TrackEntity>
}

@Dao
interface LibraryDao {
    @Query("SELECT COUNT(*) FROM library_tracks AS tracks")
    fun observeTrackCount(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT albumId) FROM library_tracks")
    fun observeAlbumCount(): Flow<Int>

    @Query("SELECT COUNT(DISTINCT artistId) FROM library_tracks")
    fun observeArtistCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(durationMs), 0) FROM library_tracks AS tracks")
    fun observeTotalDurationMs(): Flow<Long>

    @Query("SELECT codec, COUNT(*) AS count FROM library_tracks AS tracks GROUP BY codec ORDER BY count DESC")
    fun observeCodecCounts(): Flow<List<CodecCount>>

    @Query("SELECT sampleRate AS value, COUNT(*) AS count FROM library_tracks AS tracks WHERE sampleRate IS NOT NULL GROUP BY sampleRate ORDER BY value")
    fun observeSampleRateCounts(): Flow<List<AudioPropertyCount>>

    @Query("SELECT bitDepth AS value, COUNT(*) AS count FROM library_tracks AS tracks WHERE bitDepth IS NOT NULL GROUP BY bitDepth ORDER BY value")
    fun observeBitDepthCounts(): Flow<List<AudioPropertyCount>>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertArtist(artist: ArtistEntity): Long

    @Query("SELECT id FROM artists WHERE name = :name LIMIT 1")
    suspend fun findArtistId(name: String): Long?

    @androidx.room.Transaction
    suspend fun upsertArtist(artist: ArtistEntity): Long {
        val name = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.clean(artist.name)
        val inserted = insertArtist(ArtistEntity(name = name))
        return if (inserted > 0) inserted else requireNotNull(findArtistId(name))
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlbum(album: AlbumEntity): Long

    /** Albums are one per title: same-named albums of different (album) artists are one album. */
    @Query("SELECT id FROM albums WHERE title = :title ORDER BY id LIMIT 1")
    suspend fun findAlbumId(title: String): Long?

    @Query("UPDATE albums SET year = COALESCE(:year, year) WHERE id = :albumId")
    suspend fun updateAlbumYear(albumId: Long, year: Int?)

    @androidx.room.Transaction
    suspend fun upsertAlbum(input: AlbumEntity): Long {
        val title = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.clean(input.title)
        val album = AlbumEntity(title = title, artistId = input.artistId, year = input.year)
        findAlbumId(album.title)?.let { id -> updateAlbumYear(id, album.year); return id }
        val inserted = insertAlbum(album)
        val id = if (inserted > 0) inserted else requireNotNull(findAlbumId(album.title))
        updateAlbumYear(id, album.year)
        return id
    }
    @Query("SELECT * FROM albums WHERE EXISTS (SELECT 1 FROM library_tracks WHERE albumId = albums.id) ORDER BY titleSort, id")
    fun observeAlbums(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM artists WHERE EXISTS (SELECT 1 FROM library_tracks WHERE artistId = artists.id) ORDER BY nameSort, id")
    fun observeArtists(): Flow<List<ArtistEntity>>
    @Query("SELECT * FROM library_tracks AS tracks ORDER BY titleSort")
    fun observeSongs(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE (:query = '' OR searchKey GLOB :queryPattern OR tracks.albumId IN (SELECT id FROM albums WHERE titleSort GLOB :queryPattern)) ORDER BY titleSort")
    fun searchLibrary(query: String, queryPattern: String = literalSearchGlob(query)): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks WHERE isFavorite = 1 ORDER BY titleSort")
    fun observeFavoriteTracks(): Flow<List<TrackEntity>>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playback_history ON tracks.id = playback_history.trackId GROUP BY tracks.id ORDER BY MAX(playback_history.playedAt) DESC")
    fun observeRecentlyPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY titleSort, id LIMIT :limit OFFSET :offset")
    suspend fun getSongsPage(limit: Int, offset: Int): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks WHERE isFavorite = 1 ORDER BY titleSort, id LIMIT :limit OFFSET :offset")
    suspend fun getFavoriteTracksPage(limit: Int, offset: Int): List<TrackEntity>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playback_history ON tracks.id = playback_history.trackId GROUP BY tracks.id ORDER BY MAX(playback_history.playedAt) DESC LIMIT :limit OFFSET :offset")
    suspend fun getRecentlyPlayedPage(limit: Int, offset: Int): List<TrackEntity>

    @Query("SELECT * FROM library_tracks AS tracks WHERE (:query = '' OR searchKey GLOB :queryPattern OR tracks.albumId IN (SELECT id FROM albums WHERE titleSort GLOB :queryPattern)) ORDER BY titleSort, id LIMIT :limit OFFSET :offset")
    suspend fun searchLibraryPage(query: String, limit: Int, offset: Int, queryPattern: String = literalSearchGlob(query)): List<TrackEntity>

    @Query("SELECT albums.id AS id, albums.title AS title, artists.name AS artist, (SELECT artworkId FROM library_tracks AS tracks WHERE albumId = albums.id AND artworkId IS NOT NULL LIMIT 1) AS artworkId FROM albums INNER JOIN library_tracks AS tracks ON tracks.albumId = albums.id LEFT JOIN artists ON artists.id = albums.artistId GROUP BY albums.id ORDER BY MAX(tracks.dateAdded) DESC LIMIT :limit")
    fun observeRecentlyAddedAlbums(limit: Int): Flow<List<RecentAlbum>>

    @Query("SELECT albums.id AS id, albums.title AS title, artists.name AS artist, (SELECT artworkId FROM library_tracks AS tracks WHERE albumId = albums.id AND artworkId IS NOT NULL LIMIT 1) AS artworkId FROM albums INNER JOIN library_tracks AS tracks ON tracks.albumId = albums.id LEFT JOIN artists ON artists.id = albums.artistId GROUP BY albums.id ORDER BY MAX(tracks.dateAdded) DESC LIMIT :limit")
    suspend fun getRecentlyAddedAlbumsFull(limit: Int): List<RecentAlbum>

    @Query("SELECT albumId FROM library_tracks AS tracks WHERE albumId IS NOT NULL ORDER BY dateAdded DESC LIMIT :limit")
    suspend fun newestTrackAlbumIds(limit: Int): List<Long>

    @Query("SELECT albums.id AS id, albums.title AS title, artists.name AS artist, (SELECT artworkId FROM library_tracks AS tracks WHERE albumId = albums.id AND artworkId IS NOT NULL LIMIT 1) AS artworkId FROM albums LEFT JOIN artists ON artists.id = albums.artistId WHERE albums.id IN (:ids)")
    suspend fun recentAlbumsById(ids: List<Long>): List<RecentAlbum>

    /**
     * Albums ordered by their newest track, like [getRecentlyAddedAlbumsFull], but read from the
     * newest tracks through the dateAdded index instead of grouping the whole library.
     */
    @Transaction
    suspend fun getRecentlyAddedAlbums(limit: Int): List<RecentAlbum> {
        val window = limit * RECENT_ALBUM_WINDOW
        val newest = newestTrackAlbumIds(window)
        val ids = newest.distinct().take(limit)
        // Fewer albums than asked inside a full window (a few huge albums added last): group everything.
        if (ids.size < limit && newest.size == window) return getRecentlyAddedAlbumsFull(limit)
        val byId = recentAlbumsById(ids).associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    @Query("SELECT qualityCategory AS category, SUM(fileSize) AS sizeBytes, COUNT(*) AS trackCount, COUNT(DISTINCT albumId) AS albumCount, SUM(playCount) AS playCount FROM library_tracks AS tracks GROUP BY category")
    fun observeCategoryStats(): Flow<List<LibraryCategoryStats>>

    @Query("SELECT qualityCategory AS category, SUM(fileSize) AS sizeBytes, COUNT(*) AS trackCount, COUNT(DISTINCT albumId) AS albumCount, SUM(playCount) AS playCount FROM library_tracks AS tracks GROUP BY category")
    suspend fun getCategoryStats(): List<LibraryCategoryStats>
}

private const val RECENT_ALBUM_WINDOW = 50

data class CodecCount(val codec: String?, val count: Int)
data class AudioPropertyCount(val value: Int, val count: Int)

data class LibraryCategoryStats(
    val category: String,
    val sizeBytes: Long?,
    val trackCount: Int,
    val albumCount: Int,
    val playCount: Int?
)

data class RecentAlbum(
    val id: Long,
    val title: String,
    val artist: String?,
    val artworkId: Long?,
)

