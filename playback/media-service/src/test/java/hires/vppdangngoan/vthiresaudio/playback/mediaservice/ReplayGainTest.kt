package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.media3.common.Metadata
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainTest {
    @Test fun parsesCommonGainSpellings() {
        assertEquals(-6.54f, ReplayGain.parseGainDb("-6.54 dB")!!, 0.001f)
        assertEquals(3.2f, ReplayGain.parseGainDb("+3,2dB")!!, 0.001f)
        assertEquals(-8f, ReplayGain.parseGainDb(" -8 ")!!, 0.001f)
        assertEquals(-1.5f, ReplayGain.parseGainDb("-1.5 DB")!!, 0.001f)
    }

    @Test fun rejectsGarbageAndImplausibleGain() {
        assertNull(ReplayGain.parseGainDb(null))
        assertNull(ReplayGain.parseGainDb(""))
        assertNull(ReplayGain.parseGainDb("loud"))
        assertNull(ReplayGain.parseGainDb("NaN dB"))
        assertNull(ReplayGain.parseGainDb("500 dB"))
    }

    @Test fun opusR128GainIsConvertedToReplayGainReference() {
        // -23 LUFS reference: 0 means 5 dB below the -18 LUFS ReplayGain reference.
        assertEquals(5f, ReplayGain.parseR128GainDb("0")!!, 0.001f)
        assertEquals(-3f, ReplayGain.parseR128GainDb("-2048")!!, 0.001f)
        assertNull(ReplayGain.parseR128GainDb("x"))
    }

    @Test fun offModeNeverChangesVolume() {
        assertEquals(1f, ReplayGain.volumeFor(ReplayGainMode.OFF, ReplayGainTags(trackGainDb = -12f), -6), 0f)
    }

    @Test fun negativeGainBecomesLinearAttenuation() {
        val volume = ReplayGain.volumeFor(ReplayGainMode.TRACK, ReplayGainTags(trackGainDb = -6.0206f), 0)
        assertEquals(0.5f, volume, 0.001f)
    }

    @Test fun positiveGainIsCappedAtUnityAndNeverClips() {
        assertEquals(1f, ReplayGain.volumeFor(ReplayGainMode.TRACK, ReplayGainTags(trackGainDb = 7f), 0), 0f)
    }

    @Test fun extremeGainIsFlooredSoPlaybackStaysAudible() {
        assertEquals(ReplayGain.MIN_VOLUME, ReplayGain.volumeFor(ReplayGainMode.TRACK, ReplayGainTags(trackGainDb = -60f), 0), 0f)
    }

    @Test fun albumModeUsesAlbumGainAndFallsBackToTrack() {
        val both = ReplayGainTags(trackGainDb = -3f, albumGainDb = -9f)
        assertEquals(ReplayGain.dbToVolume(-9f), ReplayGain.volumeFor(ReplayGainMode.ALBUM, both, 0), 0f)
        assertEquals(ReplayGain.dbToVolume(-3f), ReplayGain.volumeFor(ReplayGainMode.TRACK, both, 0), 0f)
        assertEquals(ReplayGain.dbToVolume(-3f), ReplayGain.volumeFor(ReplayGainMode.ALBUM, ReplayGainTags(trackGainDb = -3f), 0), 0f)
        assertEquals(ReplayGain.dbToVolume(-9f), ReplayGain.volumeFor(ReplayGainMode.TRACK, ReplayGainTags(albumGainDb = -9f), 0), 0f)
    }

    @Test fun untaggedTracksUseTheFallbackGain() {
        assertEquals(ReplayGain.dbToVolume(-6f), ReplayGain.volumeFor(ReplayGainMode.TRACK, ReplayGainTags(), -6), 0f)
        assertEquals(1f, ReplayGain.volumeFor(ReplayGainMode.TRACK, ReplayGainTags(), 0), 0f)
        // A bad stored fallback cannot boost.
        assertEquals(1f, ReplayGain.volumeFor(ReplayGainMode.TRACK, ReplayGainTags(), 12), 0f)
    }

    @Test fun readsId3TxxxIgnoringKeyCase() {
        val tags = ReplayGain.tagsFrom(Metadata(
            TextInformationFrame("TXXX", "replaygain_track_gain", ImmutableList.of("-7.10 dB")),
            TextInformationFrame("TXXX", "REPLAYGAIN_ALBUM_GAIN", ImmutableList.of("-5.00 dB")),
            TextInformationFrame("TXXX", "REPLAYGAIN_TRACK_PEAK", ImmutableList.of("0.987654")),
            TextInformationFrame("TIT2", null, ImmutableList.of("not a gain")),
        ))
        assertEquals(-7.1f, tags.trackGainDb!!, 0.001f)
        assertEquals(-5f, tags.albumGainDb!!, 0.001f)
        assertEquals(0.987654f, tags.trackPeak!!, 0.00001f)
    }

    @Test fun readsVorbisCommentsAndMp4FreeformAtoms() {
        val vorbis = ReplayGain.tagsFrom(Metadata(VorbisComment("REPLAYGAIN_TRACK_GAIN", "-4.2 dB"), VorbisComment("ARTIST", "x")))
        assertEquals(-4.2f, vorbis.trackGainDb!!, 0.001f)
        val mp4 = ReplayGain.tagsFrom(Metadata(InternalFrame("com.apple.iTunes", "replaygain_album_gain", "-2.5 dB")))
        assertEquals(-2.5f, mp4.albumGainDb!!, 0.001f)
    }

    @Test fun explicitReplayGainTagBeatsOpusR128() {
        val tags = ReplayGain.tagsFrom(Metadata(
            VorbisComment("R128_TRACK_GAIN", "0"),
            VorbisComment("REPLAYGAIN_TRACK_GAIN", "-9 dB"),
        ))
        assertEquals(-9f, tags.trackGainDb!!, 0.001f)
    }

    @Test fun missingOrUnrelatedMetadataGivesEmptyTags() {
        assertTrue(ReplayGain.tagsFrom(null as Metadata?).isEmpty)
        assertTrue(ReplayGain.tagsFrom(Metadata(VorbisComment("TITLE", "x"))).isEmpty)
    }
}
