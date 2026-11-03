package hires.vppdangngoan.vthiresaudio

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Read-only diagnostic: no scan, artwork saves, or library updates. */
@RunWith(AndroidJUnit4::class)
class CoverAvailabilityAuditTest {
    @Test fun reportStoredAndEmbeddedCoverAvailability() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = MusicDatabaseProvider.get(context).openHelper.readableDatabase
        val rows = JSONArray()
        db.query("SELECT t.id,t.uri,t.codec,t.artworkId,a.id AS storedId,a.filePath,a.thumbnailPath FROM tracks t LEFT JOIN artwork a ON a.id=t.artworkId WHERE t.isExcluded=0 ORDER BY t.id").use { c ->
            while (c.moveToNext()) {
                val row = JSONObject().put("id", c.getLong(0)).put("codec", c.getString(2))
                val linked = !c.isNull(3)
                row.put("linked", linked)
                if (linked) {
                    val original = if (c.isNull(5)) null else File(c.getString(5))
                    val thumb = if (c.isNull(6)) null else File(c.getString(6))
                    row.put("recordExists", !c.isNull(4)).put("originalExists", original?.exists() == true).put("thumbnailExists", thumb?.exists() == true)
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    thumb?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path, opts) }
                    row.put("thumbnailDecodable", opts.outWidth > 0 && opts.outHeight > 0)
                }
                if (!linked || c.isNull(4)) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, Uri.parse(c.getString(1)))
                        val bytes = retriever.embeddedPicture
                        row.put("androidEmbeddedBytes", bytes?.size ?: 0)
                        if (bytes != null) {
                            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                            row.put("embeddedSha256", hash)
                            db.query("SELECT id FROM artwork WHERE uri = ? LIMIT 1", arrayOf("artwork://$hash")).use { existing ->
                                if (existing.moveToFirst()) row.put("matchingStoredArtworkId", existing.getLong(0))
                            }
                            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                            row.put("embeddedDecodable", opts.outWidth > 0 && opts.outHeight > 0)
                        }
                    } catch (error: Exception) { row.put("readError", error.javaClass.simpleName) }
                    finally { retriever.release() }
                }
                rows.put(row)
            }
        }
        val report = JSONObject().put("tracks", rows)
        File(context.cacheDir, "cover-availability-audit.json").writeText(report.toString(2))
        android.util.Log.i("VTCoverAudit", "readOnlyTracks=${rows.length()}")
        assertTrue("Library should contain tracks to audit", rows.length() > 0)
    }
}
