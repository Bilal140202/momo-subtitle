package com.momosubtitle.core.subtitles

/**
 * Devanagari to Roman, for Hinglish captions.
 *
 * Whisper writes Hindi in Devanagari. Hinglish creators publish in Latin script -
 * "aaj ki video me baat karenge", not "आज की विडियो में बात करेंगे" - so a
 * transcript that is correct is still not the transcript they would ship. This
 * converts the Devanagari runs and leaves Latin words, numbers and punctuation
 * alone, which is exactly the shape of a mixed-language line.
 *
 * It is a transliteration, not a translation: the words stay Hindi, they just
 * stop being unreadable to the half of the audience that reads Latin script.
 *
 * The two things that make output look wrong rather than foreign are handled
 * explicitly: the inherent vowel is dropped at the end of a word and between
 * consonants where Hindi drops it (करना is "karna", not "karanaa"), and the
 * handful of function words whose conventional spelling everyone recognises
 * (में is "me", मैं is "main") are spelled the way people write them. Everything
 * else follows the table, and the table is here in one place so a wrong word can
 * be fixed without touching the algorithm.
 */
object DevanagariRoman {

    /** Conventional spellings, keyed by the Devanagari word. */
    private val FUNCTION_WORDS = mapOf(
        "में" to "me", "मैं" to "main", "है" to "hai", "हैं" to "hain",
        "और" to "aur", "का" to "ka", "की" to "ki", "के" to "ke", "को" to "ko",
        "से" to "se", "पर" to "par", "ने" to "ne", "तो" to "to", "भी" to "bhi",
        "नहीं" to "nahi", "क्या" to "kya", "क्यों" to "kyon", "हम" to "hum",
        "आप" to "aap", "यह" to "yeh", "वह" to "voh", "ये" to "ye", "वो" to "vo",
        "एक" to "ek", "था" to "tha", "थी" to "thi", "थे" to "the",
        "हूँ" to "hoon", "हूं" to "hoon", "कैसे" to "kaise", "करना" to "karna",
        "लिए" to "liye", "साथ" to "saath", "बहुत" to "bahut", "अच्छा" to "achha"
    )

    private val INDEPENDENT_VOWELS = mapOf(
        'अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ii", 'उ' to "u", 'ऊ' to "uu",
        'ऋ' to "ri", 'ऌ' to "li", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au",
        'ऍ' to "e", 'ऑ' to "o", 'ऎ' to "e", 'ऒ' to "o"
    )

    private val CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "ng",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "ph", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ऱ' to "r", 'ल' to "l", 'ळ' to "l", 'ऴ' to "l",
        'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h",
    )

    private val MATRAS = mapOf(
        'ा' to "aa", 'ि' to "i", 'ी' to "ii", 'ु' to "u", 'ू' to "uu",
        'ृ' to "ri", 'ॄ' to "ri", 'ॅ' to "e", 'ॆ' to "e", 'े' to "e",
        'ै' to "ai", 'ॉ' to "o", 'ॊ' to "o", 'ो' to "o", 'ौ' to "au"
    )

    /**
     * A nukta changes the sound of the consonant before it. These are the pairs
     * that matter in Hindi; anything else keeps the plain consonant.
     */
    private val NUKTA_FORMS = mapOf(
        'क' to "q", 'ख' to "kh", 'ग' to "g", 'ज' to "z",
        'ड' to "r", 'ढ' to "rh", 'फ' to "f", 'य' to "y"
    )

    private const val VIRAMA = '्'
    private const val NUKTA = '़'
    private const val ANUSVARA = 'ं'
    private const val CHANDRABINDU = 'ँ'
    private const val VISARGA = 'ः'

    private val VOWEL_LETTERS = setOf('a', 'e', 'i', 'o', 'u')

    /** One unit of sound: a consonant that may or may not carry its inherent vowel. */
    private class Unit(val text: String, val inherentVowel: Boolean, val consonant: Boolean)

    fun toRoman(text: String): String {
        if (text.none { it in '\u0900'..'\u097F' }) return text
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> { out.append(c); i++ }
                c in '\u0900'..'\u097F' -> {
                    val end = wordEnd(text, i)
                    out.append(romanWord(text.substring(i, end)))
                    i = end
                }
                else -> {
                    // Latin runs, numbers and punctuation pass through untouched.
                    val end = latinEnd(text, i)
                    out.append(text, i, end)
                    i = end
                }
            }
        }
        return out.toString()
    }

    private fun wordEnd(text: String, start: Int): Int {
        var i = start
        while (i < text.length && text[i] in '\u0900'..'\u097F') i++
        return i
    }

    private fun latinEnd(text: String, start: Int): Int {
        var i = start
        while (i < text.length && text[i] !in '\u0900'..'\u097F' && !text[i].isWhitespace()) i++
        return i
    }

    private fun romanWord(word: String): String {
        FUNCTION_WORDS[word]?.let { return it }

        val units = mutableListOf<Unit>()
        var i = 0
        while (i < word.length) {
            val c = word[i]
            when {
                c == VIRAMA -> {
                    // The consonant before it loses its inherent vowel.
                    if (units.isNotEmpty()) {
                        val last = units.removeAt(units.size - 1)
                        units.add(Unit(last.text, false, last.consonant))
                    }
                    i++
                }
                c == NUKTA -> {
                    // Rewrite the consonant this nukta sits on: ड + ़ is "r", not "d".
                    if (units.isNotEmpty()) {
                        val last = units.removeAt(units.size - 1)
                        val base = last.text.firstOrNull()
                        val form = if (base != null) NUKTA_FORMS[base] else null
                        units.add(Unit(form ?: last.text, last.inherentVowel, last.consonant))
                    }
                    i++
                }
                c == ANUSVARA || c == CHANDRABINDU -> {
                    if (units.isNotEmpty()) {
                        val last = units.removeAt(units.size - 1)
                        units.add(Unit(last.text, false, last.consonant))
                    }
                    units.add(Unit("n", false, false))
                    i++
                }
                c == VISARGA -> {
                    if (units.isNotEmpty()) {
                        val last = units.removeAt(units.size - 1)
                        units.add(Unit(last.text, false, last.consonant))
                    }
                    units.add(Unit("h", false, false))
                    i++
                }
                c in MATRAS -> {
                    if (units.isNotEmpty()) {
                        val last = units.removeAt(units.size - 1)
                        units.add(Unit(last.text, false, last.consonant))
                    }
                    units.add(Unit(MATRAS.getValue(c), false, false))
                    i++
                }
                c in CONSONANTS -> {
                    units.add(Unit(CONSONANTS.getValue(c), true, true))
                    i++
                }
                c in INDEPENDENT_VOWELS -> {
                    units.add(Unit(INDEPENDENT_VOWELS.getValue(c), false, false))
                    i++
                }
                c in '०'..'९' -> {
                    units.add(Unit((c - '०').toString(), false, false))
                    i++
                }
                c == '।' || c == '॥' -> {
                    units.add(Unit(".", false, false))
                    i++
                }
                else -> i++
            }
        }

        dropSchwas(units)
        var joined = units.joinToString("") { it.text + if (it.inherentVowel) "a" else "" }
            .lowercase()
            .replace("ii", "i")
            .replace("uu", "u")
        // Hinglish writes long i and u single (never "sabjiingo"), and the last
        // long vowel short: "karnaa" is "karna", "dikhaauungaa" is "dikhaunga".
        // Long aa is kept, because "baat" and "aaj" are written that way.
        joined = when {
            joined.endsWith("aa") -> joined.dropLast(1)
            joined.endsWith("ii") -> joined.dropLast(1)
            joined.endsWith("uu") -> joined.dropLast(1)
            else -> joined
        }
        return joined
    }

    /**
     * Hindi does not pronounce the inherent vowel everywhere it is written. It is
     * always dropped at the end of a word (बात is "baat"), and between consonants
     * when the syllable before it already has a vowel (करना is "karna"). Keeping
     * it everywhere is what makes machine transliteration read like "baataa".
     */
    private fun dropSchwas(units: MutableList<Unit>) {
        var i = units.size - 1
        while (i >= 0) {
            val unit = units[i]
            if (unit.inherentVowel) {
                val wordFinal = i == units.size - 1
                val vowelBefore = i > 0 && endsInVowelLetter(units[i - 1])
                val consonantVowelAfter = i + 2 < units.size &&
                    units[i + 1].consonant &&
                    endsInVowelLetter(units[i + 2])
                if (wordFinal || (vowelBefore && consonantVowelAfter)) {
                    // Drop the vowel, never the consonant it sits on.
                    units[i] = Unit(unit.text, false, unit.consonant)
                }
            }
            i--
        }
    }

    private fun endsInVowelLetter(unit: Unit): Boolean =
        unit.text.isNotEmpty() && unit.text.last() in VOWEL_LETTERS
}
