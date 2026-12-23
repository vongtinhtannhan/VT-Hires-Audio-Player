package hires.vppdangngoan.vthiresaudio.feature.player

/** Language of a song's lyrics, for the offline translator. */
object LyricsLanguage {
    private val TAGS = Regex("\\[[^\\]]*]|<[^>]*>")
    private val WORD = Regex("\\p{L}+")

    // Common short words; a word shared by several languages counts for each of them.
    private val COMMON = mapOf(
        "en" to "the you i and to me my is it your that of in we be on are for with all this don can so just know was have not when do but if want like what",
        "es" to "que no de la el y en te mi tu me es por un se lo para con una los si yo como pero más sin quiero porque las ti al del",
        "fr" to "je ne pas que tu et les des est dans la le de un une moi toi mais pour sur nous vous avec qui mon ma en ce au on suis",
        "pt" to "que não eu o a você é de para uma um se com do da mas em no na meu minha por mim os tem te me mais como porque",
        "de" to "ich du und nicht die der das ist ein mir mich dich wir es in zu mit auf eine wenn was den dir so",
        "it" to "che non di il la e un mi ti è per sono con una io se ma lo come più questo del nel sei tu le",
        "id" to "aku kau yang dan di ini itu tak tidak untuk dengan ada akan dalam ku mu bila kita saat",
    ).mapValues { it.value.split(' ').toSet() }

    /** ML Kit language code, or null when the text does not tell: then it is better not to translate. */
    fun detect(text: String): String? {
        val plain = java.text.Normalizer.normalize(TAGS.replace(text, " "), java.text.Normalizer.Form.NFC).lowercase()
        var kana = 0; var hangul = 0; var han = 0; var thai = 0; var cyrillic = 0; var latin = 0
        for (char in plain) {
            if (!char.isLetter()) continue
            when (char) {
                in '\u3041'..'\u30FF' -> kana++
                in '\uAC00'..'\uD7A3', in '\u1100'..'\u11FF', in '\u3131'..'\u318E' -> hangul++
                in '\u4E00'..'\u9FFF', in '\u3400'..'\u4DBF' -> han++
                in '\u0E01'..'\u0E5B' -> thai++
                in '\u0400'..'\u04FF' -> cyrillic++
                else -> latin++
            }
        }
        // One CJK letter carries about as much text as three Latin ones.
        val scripts = mapOf("cjk" to (kana + hangul + han) * 3, "th" to thai * 2, "ru" to cyrillic, "latin" to latin)
        val (script, weight) = scripts.maxByOrNull { it.value }!!
        if (weight == 0) return null
        return when (script) {
            "cjk" -> when {
                hangul >= kana && hangul * 2 >= han -> "ko"
                kana * 10 >= han -> "ja"
                else -> "zh"
            }
            "latin" -> latinLanguage(plain)
            else -> script
        }
    }

    private fun latinLanguage(plain: String): String? {
        val words = WORD.findAll(plain).map { it.value }.toList()
        // Only Vietnamese uses these letters; á, é, ô or đ alone also occur in other languages.
        val vietnamese = words.count { word -> word.any { it in '\u1EA0'..'\u1EF9' || it == 'ơ' || it == 'ư' } }
        if (vietnamese >= 2 && vietnamese * 100 >= words.size * 15) return "vi"
        val scores = COMMON.map { (language, common) ->
            val hits = words.filter { it in common }
            Triple(language, hits.size, hits.distinct().size)
        }.sortedByDescending { it.second }
        val (language, hits, distinct) = scores.first()
        val sure = distinct >= 3 && hits * 4 >= words.size && hits * 5 >= scores[1].second * 6
        return language.takeIf { sure }
    }

    /**
     * Language to translate into, or null for no translation: unknown source, or already in the
     * preferred language. Vietnamese lyrics of a Vietnamese reader are translated to English.
     */
    fun target(source: String?, preferred: String): String? {
        val wanted = preferred.trim().lowercase().ifBlank { "vi" }
        return when {
            source == null -> null
            source != wanted -> wanted
            source == "vi" -> "en"
            else -> null
        }
    }
}
