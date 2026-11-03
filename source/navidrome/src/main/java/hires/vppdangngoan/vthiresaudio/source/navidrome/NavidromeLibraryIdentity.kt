package hires.vppdangngoan.vthiresaudio.source.navidrome

import android.content.Context
import android.util.Base64
import androidx.room.withTransaction
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity

/** Keep primary keys and their playlist/history/translation relationships on upgrade. */
suspend fun bindNavidromeSource(context: Context, database: MusicDatabase, server: String, username: String): Long = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.write {
    val replacements = mutableMapOf<String, String>()
    val sourceId = database.withTransaction {
        val normalized = NavidromeIdentity.server(server)
        val sourceKey = normalized + "#account=" + NavidromeIdentity.namespace(server, username)
        val legacy = if (NavidromeCredentialVault.ownsLegacySource(context, server, username))
            database.musicSourceDao().getAll().filter {
                it.type.equals("NAVIDROME", true) && (it.rootUri == normalized || it.rootUri == server)
            }.singleOrNull() else null
        val existing = database.musicSourceDao().findByUri(sourceKey) ?: legacy
        val id = database.musicSourceDao().upsert(existing?.copy(rootUri = sourceKey)
            ?: MusicSourceEntity(name = "Navidrome", type = "NAVIDROME", rootUri = sourceKey))
        database.trackDao().navidromeSourceTracks(id).forEach { old ->
            if (NavidromeIdentity.parse(old.uri) == null) {
                val canonical = NavidromeIdentity.uri(server, username, old.uri.removePrefix("navidrome://"))
                database.trackDao().migrateTrackUri(old.id, canonical)
                // Lyrics identity is linked by ID; do not rename another source's lyric.
                old.lyricsId?.let { database.trackDao().migrateLyricsUriById(it, canonical) }
                database.trackDao().migrateExclusionUri(id, old.uri, canonical)
                replacements[old.uri] = canonical
            }
        }
        id
    }
    if (replacements.isNotEmpty()) {
        val aliases = context.getSharedPreferences("navidrome_legacy_aliases", Context.MODE_PRIVATE)
        val aliasEditor = aliases.edit()
        replacements.forEach { (old, canonical) ->
            val previous = aliases.getString(old, null)
            aliasEditor.putString(old, if (previous == null || previous == canonical) canonical else "")
        }
        aliasEditor.commit()
        val prefs = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE)
        prefs.getString("queue", null)?.let { encoded ->
            val queue = encoded.split('|').joinToString("|") { value ->
                val uri = runCatching { String(Base64.decode(value, Base64.NO_WRAP), Charsets.UTF_8) }.getOrNull()
                replacements[uri]?.let { Base64.encodeToString(it.toByteArray(Charsets.UTF_8), Base64.NO_WRAP) } ?: value
            }
            prefs.edit().putString("queue", queue).apply()
        }
    }
    sourceId
}

suspend fun upgradeCurrentNavidromeSource(context: Context) {
    val saved = NavidromeCredentialVault.load(context)
    if (saved.server.isBlank() || saved.username.isBlank()) return
    if (!NavidromeCredentialVault.ownsLegacySource(context, saved.server, saved.username)) return
    val db = hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider.get(context)
    val source = db.musicSourceDao().findByUri(NavidromeIdentity.server(saved.server))
        ?: db.musicSourceDao().findByUri(saved.server) ?: return
    if (source.type.equals("NAVIDROME", true)) bindNavidromeSource(context, db, saved.server, saved.username)
}

suspend fun canonicalNavidromeUri(context: Context, value: String): String {
    if (NavidromeIdentity.parse(value) != null) return value
    upgradeCurrentNavidromeSource(context)
    val canonical = context.getSharedPreferences("navidrome_legacy_aliases", Context.MODE_PRIVATE)
        .getString(value, null)?.takeIf { it.isNotBlank() } ?: error("Legacy Navidrome source is ambiguous; sync the original account again")
    val saved = NavidromeCredentialVault.load(context)
    NavidromeIdentity.remoteId(saved.server, saved.username, canonical)
    return canonical
}
