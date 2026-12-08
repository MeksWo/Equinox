package com.personal.equinox.data.lyrics

/**
 * High-performance, offline transliterator for East Asian scripts.
 * Provides fallback romanization when offline or when external translation endpoints fail.
 *
 * Covers:
 * 1. Korean Hangul via algorithmic syllable decomposition (Unicode 0xAC00–0xD7A3).
 * 2. Japanese Hiragana and Katakana via Hepburn romanization table (including digraphs & sokuon).
 */
object OfflineRomaji {

    // --- Korean Hangul Syllable Decomposition ---
    private const val HANGUL_BASE = 0xAC00
    private const val HANGUL_END = 0xD7A3
    private const val VOWEL_COUNT = 21
    private const val TRAIL_COUNT = 28

    private val HANGUL_LEAD = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "",
        "j", "jj", "ch", "k", "t", "p", "h"
    )

    private val HANGUL_MEDIAL = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe",
        "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"
    )

    private val HANGUL_TRAIL = arrayOf(
        "", "k", "k", "ks", "n", "nj", "nh", "t", "l", "lg", "lm", "lb",
        "ls", "lt", "lp", "lh", "m", "p", "ps", "s", "ss", "ng", "j", "ch", "k", "t", "p", "h"
    )

    // --- Japanese Kana to Hepburn Romaji Map ---
    private val KANA_MAP = mapOf(
        // Digraphs (Hiragana)
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo",

        // Digraphs (Katakana)
        "キャ" to "kya", "キュ" to "kyu", "キョ" to "kyo",
        "シャ" to "sha", "シュ" to "shu", "ショ" to "sho",
        "チャ" to "cha", "チュ" to "chu", "チョ" to "cho",
        "ニャ" to "nya", "ニュ" to "nyu", "ニョ" to "nyo",
        "ヒャ" to "hya", "ヒュ" to "hyu", "ヒョ" to "hyo",
        "ミャ" to "mya", "ミュ" to "myu", "ミョ" to "myo",
        "リャ" to "rya", "リュ" to "ryu", "リョ" to "ryo",
        "ギャ" to "gya", "ギュ" to "gyu", "ギョ" to "gyo",
        "ジャ" to "ja", "ジュ" to "ju", "ジョ" to "jo",
        "ビャ" to "bya", "ビュ" to "byu", "ビョ" to "byo",
        "ピャ" to "pya", "ピュ" to "pyu", "ピョ" to "pyo",
        "ティ" to "ti", "ディ" to "di", "ファ" to "fa", "フィ" to "fi",
        "フェ" to "fe", "フォ" to "fo", "ウィ" to "wi", "ウェ" to "we", "ウォ" to "wo",

        // Basic Hiragana
        "あ" to "a", "い" to "i", "う" to "u", "え" to "e", "お" to "o",
        "か" to "ka", "き" to "ki", "く" to "ku", "け" to "ke", "こ" to "ko",
        "さ" to "sa", "し" to "shi", "す" to "su", "せ" to "se", "そ" to "so",
        "た" to "ta", "ち" to "chi", "つ" to "tsu", "て" to "te", "と" to "to",
        "な" to "na", "に" to "ni", "ぬ" to "nu", "ね" to "ne", "の" to "no",
        "は" to "ha", "ひ" to "hi", "ふ" to "fu", "へ" to "he", "ほ" to "ho",
        "ま" to "ma", "み" to "mi", "む" to "mu", "め" to "me", "も" to "mo",
        "や" to "ya", "ゆ" to "yu", "よ" to "yo",
        "ら" to "ra", "り" to "ri", "る" to "ru", "れ" to "re", "ろ" to "ro",
        "わ" to "wa", "を" to "o", "ん" to "n",
        "が" to "ga", "ぎ" to "gi", "ぐ" to "gu", "げ" to "ge", "ご" to "go",
        "ざ" to "za", "じ" to "ji", "ず" to "zu", "ぜ" to "ze", "ぞ" to "zo",
        "だ" to "da", "ぢ" to "ji", "づ" to "dzu", "で" to "de", "ど" to "do",
        "ば" to "ba", "び" to "bi", "ぶ" to "bu", "べ" to "be", "ぼ" to "bo",
        "ぱ" to "pa", "ぴ" to "pi", "ぷ" to "pu", "ぺ" to "pe", "ぽ" to "po",

        // Basic Katakana
        "ア" to "a", "イ" to "i", "ウ" to "u", "エ" to "e", "オ" to "o",
        "カ" to "ka", "キ" to "ki", "ク" to "ku", "ケ" to "ke", "コ" to "ko",
        "サ" to "sa", "シ" to "shi", "ス" to "su", "セ" to "se", "ソ" to "so",
        "タ" to "ta", "チ" to "chi", "ツ" to "tsu", "テ" to "te", "ト" to "to",
        "ナ" to "na", "ニ" to "ni", "ヌ" to "nu", "ネ" to "ne", "ノ" to "no",
        "ハ" to "ha", "ヒ" to "hi", "フ" to "fu", "ヘ" to "he", "ホ" to "ho",
        "マ" to "ma", "ミ" to "mi", "ム" to "mu", "メ" to "me", "モ" to "mo",
        "ヤ" to "ya", "ユ" to "yu", "ヨ" to "yo",
        "ラ" to "ra", "リ" to "ri", "ル" to "ru", "レ" to "re", "ロ" to "ro",
        "ワ" to "wa", "ヲ" to "o", "ン" to "n",
        "ガ" to "ga", "ギ" to "gi", "グ" to "gu", "ゲ" to "ge", "ゴ" to "go",
        "ザ" to "za", "ジ" to "ji", "ズ" to "zu", "ゼ" to "ze", "ゾ" to "zo",
        "ダ" to "da", "ヂ" to "ji", "ヅ" to "dzu", "デ" to "de", "ド" to "do",
        "バ" to "ba", "ビ" to "bi", "ブ" to "bu", "ベ" to "be", "ボ" to "bo",
        "パ" to "pa", "ピ" to "pi", "プ" to "pu", "ペ" to "pe", "ポ" to "po",
        "ー" to "-",
    )

    fun transliterate(text: String): String {
        if (text.isEmpty()) return text
        val sb = StringBuilder(text.length * 2)
        var i = 0
        val len = text.length
        var sokuon = false

        while (i < len) {
            val ch = text[i]

            // 1. Korean Hangul check
            val code = ch.code
            if (code in HANGUL_BASE..HANGUL_END) {
                val syllableIndex = code - HANGUL_BASE
                val leadIndex = syllableIndex / (VOWEL_COUNT * TRAIL_COUNT)
                val medialIndex = (syllableIndex % (VOWEL_COUNT * TRAIL_COUNT)) / TRAIL_COUNT
                val trailIndex = syllableIndex % TRAIL_COUNT

                val rom = HANGUL_LEAD[leadIndex] + HANGUL_MEDIAL[medialIndex] + HANGUL_TRAIL[trailIndex]
                sb.append(rom)
                i++
                continue
            }

            // 2. Japanese Sokuon (small tsu: っ or ッ)
            if (ch == 'っ' || ch == 'ッ') {
                sokuon = true
                i++
                continue
            }

            // 3. Japanese Digraphs check (2 characters)
            if (i + 1 < len) {
                val twoChar = text.substring(i, i + 2)
                val rom = KANA_MAP[twoChar]
                if (rom != null) {
                    if (sokuon) {
                        sb.append(rom.firstOrNull() ?: "")
                        sokuon = false
                    }
                    sb.append(rom)
                    i += 2
                    continue
                }
            }

            // 4. Japanese Single Kana check (1 character)
            val singleRom = KANA_MAP[ch.toString()]
            if (singleRom != null) {
                if (sokuon) {
                    sb.append(singleRom.firstOrNull() ?: "")
                    sokuon = false
                }
                sb.append(singleRom)
                i++
                continue
            }

            // If we had a floating sokuon with no matching following kana, drop or keep it
            sokuon = false
            sb.append(ch)
            i++
        }
        return sb.toString()
    }
}
