package com.example.engine

import com.example.data.DictionaryEntry
import com.example.data.SuggestionCorrectionLevel
import com.example.data.WordLanguage
import kotlin.math.abs
import kotlin.math.min

data class WordSuggestion(
    val text: String,
    val isAutoCorrect: Boolean = false,
    val isFromCloud: Boolean = false,
    val shortcutTrigger: String? = null
)

/**
 * Bilingual English & Bangla Auto-Correct + Predictive Next/Current Word Engine.
 * Merges a curated bilingual lexicon, common typo corrections, and user's synced Firestore dictionary.
 */
object BilingualAutoCorrectEngine {

    private val englishTypoCorrections = mapOf(
        "teh" to "the",
        "taht" to "that",
        "thsi" to "this",
        "wiht" to "with",
        "waht" to "what",
        "wehn" to "when",
        "hwere" to "where",
        "becuase" to "because",
        "bcz" to "because",
        "recieve" to "receive",
        "beleive" to "believe",
        "seperate" to "separate",
        "occured" to "occurred",
        "untill" to "until",
        "definatly" to "definitely",
        "definately" to "definitely",
        "goverment" to "government",
        "enviroment" to "environment",
        "tommorow" to "tomorrow",
        "tomorow" to "tomorrow",
        "alot" to "a lot",
        "im" to "I'm",
        "ive" to "I've",
        "dont" to "don't",
        "cant" to "can't",
        "wont" to "won't",
        "didnt" to "didn't",
        "isnt" to "isn't",
        "youre" to "you're",
        "hes" to "he's",
        "shes" to "she's",
        "theyre" to "they're",
        "helpo" to "hello",
        "helo" to "hello",
        "thnaks" to "thanks",
        "thx" to "thanks",
        "plz" to "please",
        "pls" to "please",
        "msg" to "message",
        "gud" to "good",
        "mrng" to "morning",
        "nyt" to "night",
        "kyboard" to "keyboard",
        "keybord" to "keyboard",
        "langauge" to "language"
    )

    private val banglaSpellingCorrections = mapOf(
        "ভাল" to "ভালো",
        "ভালোবাসা" to "ভালোবাসা",
        "বাংলাদেশ" to "বাংলাদেশ",
        "ধন্নবাদ" to "ধন্যবাদ",
        "ধন্যবাদ" to "ধন্যবাদ",
        "সকাল" to "সকাল",
        "শুভ" to "শুভ",
        "সুন্দর" to "সুন্দর",
        "কেমন" to "কেমন",
        "আছেন" to "আছেন",
        "আছি" to "আছি",
        "আমি" to "আমি",
        "তুমি" to "তুমি",
        "আপনি" to "আপনি",
        "আমরা" to "আমরা",
        "বাংলা" to "বাংলা",
        "ঢাকা" to "ঢাকা",
        "চট্টগ্রাম" to "চট্টগ্রাম",
        "সিলেট" to "সিলেট",
        "রাজশাহী" to "রাজশাহী",
        "খুলনা" to "খুলনা",
        "একটু" to "একটু",
        "খুব" to "খুব",
        "করতেছি" to "করছি",
        "যাইতেছি" to "যাচ্ছি",
        "খাইতেছি" to "খাচ্ছি",
        "বই" to "বই",
        "বন্ধু" to "বন্ধু",
        "পরিবার" to "পরিবার",
        "স্বাগতম" to "স্বাগতম",
        "জন্মদিন" to "জন্মদিন",
        "শুভেচ্ছা" to "শুভেচ্ছা",
        "ইনশাল্লাহ" to "ইনশাআল্লাহ",
        "মাশাল্লাহ" to "মাশাআল্লাহ",
        "আলহামদুলিল্লাহ" to "আলহামদুলিল্লাহ",
        "ভালোবাসি" to "ভালোবাসি",
        "অভিনন্দন" to "অভিনন্দন",
        "দয়া" to "দয়া",
        "ক্ষমা" to "ক্ষমা",
        "ওয়ালাইকুম" to "ওয়ালাইকুম",
        "আসসালামু" to "আসসালামু",
        "বাংলায়" to "বাংলায়",
        "কোথায়" to "কোথায়",
        "সবার" to "সবার"
    )

    private val englishCoreWords = listOf(
        "the", "be", "to", "of", "and", "a", "in", "that", "have", "I",
        "it", "for", "not", "on", "with", "he", "as", "you", "do", "at",
        "this", "but", "his", "by", "from", "they", "we", "say", "her", "she",
        "or", "an", "will", "my", "one", "all", "would", "there", "their", "what",
        "so", "up", "out", "if", "about", "who", "get", "which", "go", "me",
        "when", "make", "can", "like", "time", "no", "just", "him", "know", "take",
        "people", "into", "year", "your", "good", "some", "could", "them", "see", "other",
        "than", "then", "now", "look", "only", "come", "its", "over", "think", "also",
        "back", "after", "use", "two", "how", "our", "work", "first", "well", "way",
        "even", "new", "want", "because", "any", "these", "give", "day", "most", "us",
        "hello", "hi", "hey", "bye", "ok", "okay", "yes", "bro", "sir", "boss",
        "thanks", "thank", "please", "sorry", "morning", "evening", "night",
        "today", "tomorrow", "yesterday", "happy", "birthday", "love", "friend", "family", "home",
        "phone", "call", "video", "message", "keyboard", "language", "bangla", "english", "beautiful",
        "wonderful", "awesome", "great", "perfect", "welcome", "meeting", "office", "class", "exam",
        "result", "number", "link", "file", "app", "update", "check", "send", "wait", "done",
        "busy", "free", "open", "close", "start", "stop", "share", "translate", "voice",
        "project", "schedule", "coffee", "lunch", "dinner", "weather", "music", "photo"
    )

    private val englishCoreWordSet: Set<String> = englishCoreWords.map { it.lowercase() }.toSet()

    // Words that are very common in Bangla phonetic Romanization and should stay Bangla-first in Avro ইং-বাং
    private val banglaPriorityRomanWords: Set<String> = setOf(
        "ami", "tumi", "apni", "amra", "amar", "tomar", "apnar", "kemon", "bhalo", "valo",
        "achi", "achen", "bangla", "bangladesh", "dhaka", "dhonnobad", "shuvo", "sokal",
        "rat", "aj", "kal", "ekhon", "pore", "age", "keno", "kothay", "kokhon", "kivabe",
        "ki", "na", "ha", "hya", "ji", "vai", "bhai", "bon", "ma", "baba", "bondhu",
        "bari", "kaj", "somoy", "din", "mon", "gan", "boi", "khabar", "cha", "pani",
        "vat", "mach", "onek", "ektu", "sathe", "jonno", "theke", "kore", "korchi",
        "jacchi", "dekhchi", "bolchi", "likhchi", "jani", "pari", "chai", "dorkar",
        "salam", "assalamu", "alaikum", "inshallah", "mashallah", "alhamdulillah",
        "khub", "sundor", "darun", "chomotkar", "bhalobasha", "valobasha", "bhalobashi",
        "do", "go", "no", "so", "to", "me", "he", "we", "be", "or", "an", "in", "on", "at", "by", "up", "if", "as", "it", "us", "my"
    )

    private val banglaCoreWords = listOf(
        "আমি", "তুমি", "আপনি", "আমরা", "তারা", "সে", "এটা", "ওটা", "কি", "কী",
        "কেন", "কোথায়", "কখন", "কিভাবে", "কেমন", "আছেন", "আছি", "ভালো", "খুব",
        "সুন্দর", "বাংলা", "বাংলাদেশ", "বাংলায়", "ঢাকা", "ধন্যবাদ", "স্বাগতম", "শুভ", "সকাল",
        "রাত", "রাত্রি", "সন্ধ্যা", "দুপুর", "বিকেল", "আজ", "কাল", "আগামীকাল", "গতকাল",
        "ভালোবাসা", "বন্ধু", "পরিবার", "মা", "বাবা", "ভাই", "বোন", "বাড়ি", "কাজ",
        "সময়", "দিন", "মাস", "বছর", "জীবন", "মন", "হাসি", "কান্না", "বৃষ্টি",
        "আকাশ", "নদী", "ফুল", "পাখি", "গান", "কবিতা", "বই", "কলম", "খাবার",
        "চা", "পানি", "ভাত", "মাছ", "জন্মদিন", "শুভেচ্ছা", "ঈদ", "মোবারক",
        "নমস্কার", "আসসালামু", "আলাইকুম", "ওয়ালাইকুম", "অনেক", "একটু", "এখন", "পরে", "আগে",
        "সাথে", "জন্য", "থেকে", "করে", "হয়েছে", "করছি", "যাচ্ছি", "দেখছি",
        "শুনছি", "বলছি", "লিখছি", "পড়ছি", "জানি", "পারি", "চাই", "দরকার",
        "ভালোবাসি", "অভিনন্দন", "শুভকামনা", "ইনশাআল্লাহ", "মাশাআল্লাহ", "আলহামদুলিল্লাহ",
        "অনুগ্রহ", "দয়া", "ক্ষমা", "উপহার", "প্রিয়", "সাফল্য", "আনন্দ",
        "অবশ্যই", "একসাথে", "সত্যি", "দারুণ", "চমৎকার", "আগামী"
    )

    // Common next-word pairs for fluid bilingual typing
    private val nextWordPairs = mapOf(
        "how" to listOf("are", "is", "much", "about", "was"),
        "are" to listOf("you", "we", "they", "doing", "ready"),
        "thank" to listOf("you", "god", "you!", "you so much"),
        "good" to listOf("morning", "night", "luck", "evening", "job"),
        "i" to listOf("am", "have", "will", "think", "need"),
        "i'm" to listOf("good", "on", "ready", "sorry", "here"),
        "happy" to listOf("birthday", "new", "to", "day", "moment"),
        "see" to listOf("you", "soon", "tomorrow", "later"),
        "কেমন" to listOf("আছেন", "আছো", "লাগছে", "চলছে", "হয়েছে"),
        "আমি" to listOf("ভালো", "বাংলায়", "এখন", "তোমাকে", "একটু"),
        "ভালো" to listOf("আছি", "লাগছে", "থাকবেন", "হয়েছে", "কথা"),
        "শুভ" to listOf("সকাল", "রাত্রি", "জন্মদিন", "সন্ধ্যা", "দিন"),
        "অনেক" to listOf("ধন্যবাদ", "ভালো", "সুন্দর", "খুশি", "সময়"),
        "ধন্যবাদ" to listOf("ভাই", "আপনাকে", "অনেক", "বন্ধু"),
        "আসসালামু" to listOf("আলাইকুম", "আলাইকুম।", "ওয়ালাইকুম"),
        "ঈদ" to listOf("মোবারক", "শুভেচ্ছা", "আনন্দ"),
        "বাংলায়" to listOf("লিখছি", "কথা", "টাইপ", "অনুবাদ")
    )

    fun suggestEnglish(
        rawToken: String,
        previousWord: String?,
        cloudEntries: List<DictionaryEntry>,
        autoCorrectEnabled: Boolean,
        suggestionLevel: SuggestionCorrectionLevel = SuggestionCorrectionLevel.MEDIUM,
        learnedWordFrequencies: Map<String, Int> = emptyMap()
    ): List<WordSuggestion> {
        val maxResults = suggestionLevel.maxSuggestions
        val effectiveAutoCorrect = autoCorrectEnabled && suggestionLevel.autoCommitCorrections

        if (rawToken.isBlank()) {
            val next = previousWord?.lowercase()?.let { nextWordPairs[it] }
                ?: listOf("I", "Thanks", "Hello", "Good", "Please", "Yes")
            return next.take(maxResults).map { WordSuggestion(text = it) }
        }

        val lower = rawToken.lowercase()
        val suggestions = mutableListOf<WordSuggestion>()
        val seen = mutableSetOf<String>()

        // 1. Cloud shortcut exact match (highest priority)
        cloudEntries
            .filter { it.shortcut.equals(lower, ignoreCase = true) && it.shortcut.isNotBlank() }
            .sortedByDescending { it.frequency }
            .forEach { entry ->
                if (seen.add(entry.word)) {
                    suggestions.add(
                        WordSuggestion(
                            text = entry.word,
                            isAutoCorrect = effectiveAutoCorrect,
                            isFromCloud = true,
                            shortcutTrigger = entry.shortcut
                        )
                    )
                }
            }

        // 2. Direct typo map correction
        val directCorrection = englishTypoCorrections[lower]?.let { matchCase(it, rawToken) }
        if (directCorrection != null && seen.add(directCorrection)) {
            suggestions.add(WordSuggestion(text = directCorrection, isAutoCorrect = effectiveAutoCorrect))
        }

        // 3. Cloud dictionary prefix matches
        cloudEntries
            .filter { it.language == WordLanguage.EN.name && it.word.startsWith(lower, ignoreCase = true) }
            .sortedByDescending { it.frequency }
            .take(maxResults)
            .forEach { entry ->
                if (seen.add(entry.word)) {
                    suggestions.add(WordSuggestion(text = entry.word, isFromCloud = true))
                }
            }

        // 3b. Locally auto-learned frequently typed English words
        learnedWordFrequencies.entries
            .filter { (word, _) ->
                word.none { it in '\u0980'..'\u09FF' } && word.startsWith(lower, ignoreCase = true)
            }
            .sortedByDescending { it.value }
            .take(maxResults)
            .forEach { (word, _) ->
                val formatted = matchCase(word, rawToken)
                if (seen.add(formatted)) {
                    suggestions.add(WordSuggestion(text = formatted))
                }
            }

        // 4. Core dictionary exact or prefix matches
        englishCoreWords
            .filter { it.startsWith(lower, ignoreCase = true) }
            .sortedBy { it.length }
            .take(maxResults)
            .forEach { word ->
                val formatted = matchCase(word, rawToken)
                if (seen.add(formatted)) {
                    suggestions.add(WordSuggestion(text = formatted))
                }
            }

        // 5. Fuzzy edit-distance correction if no exact word match (scaled by word length)
        val allowedFuzzyDist = when (suggestionLevel) {
            SuggestionCorrectionLevel.LOW -> 1
            SuggestionCorrectionLevel.MEDIUM -> if (lower.length <= 4) 1 else 2
            SuggestionCorrectionLevel.HIGH -> if (lower.length <= 4) 1 else 2
        }
        val learnedEnWords = learnedWordFrequencies.keys.filter { word -> word.none { it in '\u0980'..'\u09FF' } }
        val allWords = (
            cloudEntries.filter { it.language == WordLanguage.EN.name }.map { it.word } +
                learnedEnWords +
                englishCoreWords
            ).distinct()
        if (lower.length >= 3 && allWords.none { it.equals(lower, ignoreCase = true) }) {
            val fuzzyMatches = allWords
                .filter { abs(it.length - lower.length) <= allowedFuzzyDist }
                .map { it to damerauLevenshtein(lower, it.lowercase()) }
                .filter { it.second in 1..allowedFuzzyDist }
                .sortedBy { it.second }
                .take(if (suggestionLevel == SuggestionCorrectionLevel.HIGH) 3 else 1)

            fuzzyMatches.forEachIndexed { idx, (fuzzyWord, dist) ->
                val formatted = matchCase(fuzzyWord, rawToken)
                if (seen.add(formatted)) {
                    val safeForAutoCommit = dist == 1 || (lower.length >= 6 && dist <= 2)
                    val shouldAutoCorrect = effectiveAutoCorrect && idx == 0 && safeForAutoCommit
                    if (idx == 0) {
                        suggestions.add(0, WordSuggestion(text = formatted, isAutoCorrect = shouldAutoCorrect))
                    } else {
                        suggestions.add(WordSuggestion(text = formatted, isAutoCorrect = false))
                    }
                }
            }
        }

        // Ensure raw token is selectable if not already present (allows tapping to keep raw word)
        if (seen.add(rawToken) && suggestions.size < maxResults) {
            suggestions.add(WordSuggestion(text = rawToken))
        }

        return suggestions.take(maxResults)
    }

    fun suggestBangla(
        rawInputToken: String,
        transliteratedToken: String,
        previousWord: String?,
        cloudEntries: List<DictionaryEntry>,
        isAvro: Boolean,
        autoCorrectEnabled: Boolean,
        suggestionLevel: SuggestionCorrectionLevel = SuggestionCorrectionLevel.MEDIUM,
        isAvroEnBn: Boolean = false,
        learnedWordFrequencies: Map<String, Int> = emptyMap()
    ): List<WordSuggestion> {
        val maxResults = suggestionLevel.maxSuggestions
        val effectiveAutoCorrect = autoCorrectEnabled && suggestionLevel.autoCommitCorrections

        if (rawInputToken.isBlank() && transliteratedToken.isBlank()) {
            val next = previousWord?.let { nextWordPairs[it] ?: nextWordPairs[it.lowercase()] }
                ?: if (isAvroEnBn) {
                    listOf("আমি", "Hello", "কেমন", "Thanks", "ধন্যবাদ", "Ok")
                } else {
                    listOf("আমি", "কেমন", "ধন্যবাদ", "ভালো", "শুভ", "আপনি")
                }
            return next.take(maxResults).map { WordSuggestion(text = it) }
        }

        val suggestions = mutableListOf<WordSuggestion>()
        val seen = mutableSetOf<String>()

        // 1. Cloud shortcut exact match (Roman or Bangla shortcut)
        cloudEntries
            .filter {
                it.shortcut.isNotBlank() &&
                    (it.shortcut.equals(rawInputToken, ignoreCase = true) || it.shortcut == transliteratedToken)
            }
            .sortedByDescending { it.frequency }
            .forEach { entry ->
                if (seen.add(entry.word)) {
                    suggestions.add(
                        WordSuggestion(
                            text = entry.word,
                            isAutoCorrect = effectiveAutoCorrect,
                            isFromCloud = true,
                            shortcutTrigger = entry.shortcut
                        )
                    )
                }
            }

        // 2. Avro phonetic candidates
        val phoneticVariants = if (isAvro || isAvroEnBn) {
            AvroPhoneticEngine.generateCandidates(rawInputToken)
        } else {
            listOf(transliteratedToken)
        }
        val primaryBangla = phoneticVariants.firstOrNull().orEmpty().ifBlank { transliteratedToken }

        // 2b. Banglish bilingual English detection
        val lowerRaw = rawInputToken.lowercase()
        val englishMatchesForEnBn = if (isAvroEnBn && rawInputToken.isNotBlank()) {
            suggestEnglish(
                rawToken = rawInputToken,
                previousWord = previousWord,
                cloudEntries = cloudEntries,
                autoCorrectEnabled = autoCorrectEnabled,
                suggestionLevel = suggestionLevel,
                learnedWordFrequencies = learnedWordFrequencies
            )
        } else {
            emptyList()
        }
        val isRecognizedEnglishWord = isAvroEnBn &&
            lowerRaw.length >= 2 &&
            lowerRaw !in banglaPriorityRomanWords &&
            (
                lowerRaw in englishCoreWordSet ||
                    englishTypoCorrections.containsKey(lowerRaw) ||
                    learnedWordFrequencies.containsKey(lowerRaw) ||
                    cloudEntries.any { it.language == WordLanguage.EN.name && it.word.equals(lowerRaw, ignoreCase = true) }
                )

        if (isRecognizedEnglishWord) {
            val topEnglish = englishMatchesForEnBn.firstOrNull()?.text ?: rawInputToken
            if (seen.add(topEnglish)) {
                suggestions.add(
                    WordSuggestion(
                        text = topEnglish,
                        isAutoCorrect = effectiveAutoCorrect
                    )
                )
            }
        }

        // 3. Bangla spelling auto-correction
        val spellingFix = banglaSpellingCorrections[primaryBangla]
        if (spellingFix != null && spellingFix != primaryBangla && seen.add(spellingFix)) {
            suggestions.add(
                WordSuggestion(
                    text = spellingFix,
                    isAutoCorrect = effectiveAutoCorrect && !isRecognizedEnglishWord
                )
            )
        }

        // 4. Primary phonetic/Bijoy result
        if (primaryBangla.isNotBlank() && seen.add(primaryBangla)) {
            suggestions.add(
                WordSuggestion(
                    text = primaryBangla,
                    isAutoCorrect = effectiveAutoCorrect && (isAvro || isAvroEnBn) && !isRecognizedEnglishWord
                )
            )
        }

        // 4b. In Banglish, surface English suggestions right beside primary Bangla
        if (isAvroEnBn && englishMatchesForEnBn.isNotEmpty()) {
            englishMatchesForEnBn.take(2).forEach { enSug ->
                if (seen.add(enSug.text)) {
                    suggestions.add(enSug.copy(isAutoCorrect = false))
                }
            }
        }

        // 5. Cloud Bangla prefix matches
        cloudEntries
            .filter {
                it.language == WordLanguage.BN.name &&
                    (it.word.startsWith(primaryBangla) ||
                        (rawInputToken.isNotBlank() && it.shortcut.startsWith(rawInputToken, ignoreCase = true)))
            }
            .sortedByDescending { it.frequency }
            .take(maxResults)
            .forEach { entry ->
                if (seen.add(entry.word)) {
                    suggestions.add(WordSuggestion(text = entry.word, isFromCloud = true))
                }
            }

        // 5b. Locally auto-learned frequently typed Bangla words
        if (primaryBangla.isNotEmpty()) {
            learnedWordFrequencies.entries
                .filter { (word, _) ->
                    word != primaryBangla &&
                        word.any { it in '\u0980'..'\u09FF' } &&
                        word.startsWith(primaryBangla)
                }
                .sortedByDescending { it.value }
                .take(maxResults)
                .forEach { (word, _) ->
                    if (seen.add(word)) suggestions.add(WordSuggestion(text = word))
                }
        }

        // 6. Other phonetic variants
        phoneticVariants.drop(1).forEach { variant ->
            if (seen.add(variant)) {
                suggestions.add(WordSuggestion(text = variant))
            }
        }

        // 7. Core Bangla prefix & fuzzy matches
        if (primaryBangla.isNotEmpty()) {
            banglaCoreWords
                .filter { it.startsWith(primaryBangla) && it != primaryBangla }
                .take(maxResults)
                .forEach { word ->
                    if (seen.add(word)) suggestions.add(WordSuggestion(text = word))
                }

            val bnMaxDist = suggestionLevel.maxEditDistance
            if (primaryBangla.length >= 2 &&
                banglaCoreWords.none { it == primaryBangla } &&
                !learnedWordFrequencies.containsKey(primaryBangla)
            ) {
                val fuzzyMatches = banglaCoreWords
                    .filter { abs(it.length - primaryBangla.length) <= bnMaxDist }
                    .map { it to damerauLevenshtein(primaryBangla, it) }
                    .filter { it.second in 1..bnMaxDist }
                    .sortedBy { it.second }
                    .take(if (suggestionLevel == SuggestionCorrectionLevel.HIGH) 2 else 1)

                fuzzyMatches.forEach { (fuzzyBn, _) ->
                    if (seen.add(fuzzyBn)) {
                        suggestions.add(
                            WordSuggestion(
                                text = fuzzyBn,
                                isAutoCorrect = effectiveAutoCorrect && !isAvro && !isAvroEnBn
                            )
                        )
                    }
                }
            }
        }

        // 8. Allow one-tap raw English/Roman fallback while typing in Avro / Banglish mode
        if ((isAvro || isAvroEnBn) && rawInputToken.length >= 2 && seen.add(rawInputToken) && suggestions.size < maxResults) {
            suggestions.add(WordSuggestion(text = rawInputToken))
        }

        return suggestions.take(maxResults)
    }

    private fun matchCase(target: String, reference: String): String {
        if (reference.isEmpty() || target.isEmpty()) return target
        return when {
            reference.length > 1 && reference.all { it.isUpperCase() } -> target.uppercase()
            reference.first().isUpperCase() -> target.replaceFirstChar { it.uppercase() }
            else -> target
        }
    }

    fun damerauLevenshtein(a: String, b: String): Int {
        val n = a.length
        val m = b.length
        if (n == 0) return m
        if (m == 0) return n
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j
        for (i in 1..n) {
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = min(
                    min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                    dp[i - 1][j - 1] + cost
                )
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    dp[i][j] = min(dp[i][j], dp[i - 2][j - 2] + 1)
                }
            }
        }
        return dp[n][m]
    }
}
