package hires.vppdangngoan.vthiresaudio.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsLanguageTest {
    private fun check(expected: String?, text: String) = assertEquals(text, expected, LyricsLanguage.detect(text))

    @Test fun scriptsTellTheLanguage() {
        check("ja", "[00:01.00]君の名は\n[00:05.00]空に消えた星を探している")
        check("ko", "[00:01.00]사랑해요 그대를\n오늘도 기다려요")
        check("zh", "[00:01.00]月亮代表我的心\n你问我爱你有多深")
        check("th", "ฉันรักเธอมากที่สุด")
        check("ru", "Я помню чудное мгновенье, передо мной явилась ты")
        check("vi", "[00:01.00]Đêm nay trời mưa, anh nhớ em nhiều lắm\nNgười ơi người ở đừng về")
    }

    @Test fun latinLanguagesAreToldApartByTheirCommonWords() {
        check("en", "You are the one I want to be with, and I love the way you look tonight")
        check("es", "Quiero que me digas que no te vas, porque el amor es para ti y la noche")
        check("fr", "Je ne veux pas que tu partes, mais je suis dans la nuit avec toi et les étoiles")
        // French and Spanish accents are also Vietnamese letters; that alone is no proof.
        check("pt", "Eu não quero que você vá embora, porque o amor é para mim uma coisa que não tem fim")
    }

    @Test fun aFewForeignLinesDoNotChangeTheSongsLanguage() {
        check("ko", "그대를 사랑해요 오늘도 내일도\nBaby I love you\n영원히 기다릴게요 그대만을")
        check("vi", "Em ơi đừng khóc nữa, baby I love you\nNgày mai trời lại sáng, đừng buồn")
    }

    @Test fun unsureMeansNull() {
        check(null, "La la la la, oh oh oh")
        check(null, "[00:01.00]♪")
        check(null, "Aku cinta padamu selamanya kasih")
    }

    @Test fun targetFollowsThePreferenceAndNeverTranslatesIntoTheSameLanguage() {
        assertEquals("vi", LyricsLanguage.target("en", "vi"))
        assertEquals("en", LyricsLanguage.target("vi", "vi"))
        assertEquals("ja", LyricsLanguage.target("vi", "ja"))
        assertNull(LyricsLanguage.target("en", "en"))
        assertNull(LyricsLanguage.target(null, "vi"))
        assertEquals("a blank preference means Vietnamese", "vi", LyricsLanguage.target("ko", " "))
    }
}
