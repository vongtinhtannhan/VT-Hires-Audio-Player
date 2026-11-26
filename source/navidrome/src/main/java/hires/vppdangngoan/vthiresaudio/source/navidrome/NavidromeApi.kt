package hires.vppdangngoan.vthiresaudio.source.navidrome

import com.google.gson.annotations.SerializedName
import retrofit2.http.GET
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST
import retrofit2.http.Query

data class SubsonicResponse<T>(
    @SerializedName("subsonic-response") val subsonicResponse: T? = null,
)
data class SubsonicError(val code: Int? = null, val message: String? = null)
data class SubsonicStatus(val status: String, val version: String? = null, val error: SubsonicError? = null)
data class Child(
    val id: String,
    val title: String? = null,
    val name: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val duration: Int? = null,
    val coverArt: String? = null,
    val path: String? = null,
    val year: Int? = null,
    val track: Int? = null,
    val discNumber: Int? = null,
    val genre: String? = null,
    val size: Long? = null,
    val contentType: String? = null,
    val suffix: String? = null,
    val bitRate: Int? = null,
    val bitDepth: Int? = null,
    val samplingRate: Int? = null,
    val channelCount: Int? = null,
    val playCount: Int? = null,
    val starred: String? = null,
    val created: String? = null,
    /** Album of a song (search3/getAlbum) — used to group a full song listing by album. */
    val albumId: String? = null,
    /** Number of songs of an album (getAlbumList2) — tells whether a full song listing covers it. */
    val songCount: Int? = null,
)
data class SearchResult3Payload(val song: List<Child> = emptyList())
data class SearchResult3Status(val status: String, val error: SubsonicError? = null, val searchResult3: SearchResult3Payload = SearchResult3Payload())
data class ChildrenResponse(val child: List<Child> = emptyList())
data class AlbumListPayload(val album: List<Child> = emptyList())
data class AlbumDetailPayload(val song: List<Child> = emptyList())
data class AlbumListStatus(val status: String, val error: SubsonicError? = null, val albumList2: AlbumListPayload = AlbumListPayload())
data class AlbumDetailStatus(val status: String, val error: SubsonicError? = null, val album: AlbumDetailPayload = AlbumDetailPayload())
data class LyricLine(val start: Long? = null, val value: String = "")
data class StructuredLyrics(val lang: String? = null, val synced: Boolean = false, val line: List<LyricLine> = emptyList())
data class LyricsListPayload(val structuredLyrics: List<StructuredLyrics> = emptyList())
data class LyricsStatus(val status: String, val error: SubsonicError? = null, val lyricsList: LyricsListPayload = LyricsListPayload())
data class PlaylistSummary(
    val id: String,
    val name: String,
    val songCount: Int = 0,
    val duration: Int = 0,
    val owner: String? = null,
    val public: Boolean? = null,
    val created: String? = null,
    val changed: String? = null,
)
data class PlaylistListPayload(val playlist: List<PlaylistSummary> = emptyList())
data class PlaylistDetailPayload(
    val id: String = "",
    val name: String = "",
    val entry: List<Child> = emptyList(),
)
data class PlaylistListStatus(val status: String, val error: SubsonicError? = null, val playlists: PlaylistListPayload = PlaylistListPayload())
data class PlaylistDetailStatus(val status: String, val error: SubsonicError? = null, val playlist: PlaylistDetailPayload = PlaylistDetailPayload())
data class PlaylistMutationStatus(val status: String, val error: SubsonicError? = null, val playlist: PlaylistSummary? = null)

interface NavidromeApi {
    @GET("rest/ping.view")
    suspend fun ping(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<SubsonicStatus>

    @GET("rest/getAlbumList2.view")
    suspend fun albums(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("type") type: String = "alphabeticalByName", @Query("size") size: Int = 500, @Query("offset") offset: Int = 0, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<AlbumListStatus>

    @GET("rest/getAlbum.view")
    suspend fun album(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("id") id: String, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<AlbumDetailStatus>

    @GET("rest/search3.view")
    suspend fun search(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("query") query: String, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<ChildrenResponse>

    /**
     * Every song, page by page: Navidrome (and other OpenSubsonic servers) treat an empty query as
     * "match all". One request returns [songCount] songs instead of one request per album.
     */
    @GET("rest/search3.view")
    suspend fun searchSongs(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("query") query: String = "", @Query("songCount") songCount: Int = 500, @Query("songOffset") songOffset: Int = 0, @Query("artistCount") artistCount: Int = 0, @Query("albumCount") albumCount: Int = 0, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<SearchResult3Status>

    @GET("rest/getLyricsBySongId.view")
    suspend fun lyricsBySongId(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("id") id: String, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<LyricsStatus>

    @GET("rest/getPlaylists.view")
    suspend fun playlists(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<PlaylistListStatus>

    @GET("rest/getPlaylist.view")
    suspend fun playlist(@Query("u") username: String, @Query("t") token: String, @Query("s") salt: String, @Query("id") id: String, @Query("v") version: String = "1.16.1", @Query("c") client: String = "vthires-audio", @Query("f") format: String = "json"): SubsonicResponse<PlaylistDetailStatus>

    @FormUrlEncoded
    @POST("rest/createPlaylist.view")
    suspend fun createPlaylist(@Field("u") username: String, @Field("t") token: String, @Field("s") salt: String, @Field("name") name: String, @Field("songId") songIds: List<String>, @Field("v") version: String = "1.16.1", @Field("c") client: String = "vthires-audio", @Field("f") format: String = "json"): SubsonicResponse<PlaylistMutationStatus>

    @FormUrlEncoded
    @POST("rest/updatePlaylist.view")
    suspend fun updatePlaylist(@Field("u") username: String, @Field("t") token: String, @Field("s") salt: String, @Field("playlistId") playlistId: String, @Field("name") name: String, @Field("songId") songIds: List<String>, @Field("v") version: String = "1.16.1", @Field("c") client: String = "vthires-audio", @Field("f") format: String = "json"): SubsonicResponse<PlaylistMutationStatus>
}
