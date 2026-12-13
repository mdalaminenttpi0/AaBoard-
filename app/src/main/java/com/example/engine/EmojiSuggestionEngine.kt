package com.example.engine

import com.example.data.DictionaryEntry

data class EmojiCategory(
    val id: String,
    val label: String,
    val icon: String,
    val emojis: List<String>,
    val isKaomoji: Boolean = false
)

data class EmojiMoodFilter(
    val id: String,
    val label: String,
    val emojis: List<String>
)

/**
 * Upgraded bilingual English & Bangla contextual emoji recommender, mood filter,
 * 9 rich emoji categories (~220+ curated emojis), and expressive Kaomoji drawer data.
 */
object EmojiSuggestionEngine {

    private val keywordEmojiMap: Map<String, List<String>> = mapOf(
        // Greetings & Love
        "love" to listOf("❤️", "😍", "🥰", "🫶"),
        "ভালোবাসা" to listOf("❤️", "😍", "💖", "🫶"),
        "bhalobasha" to listOf("❤️", "🥰", "💖"),
        "heart" to listOf("❤️", "💓", "🫶", "❤️‍🔥"),
        "মন" to listOf("💖", "🫶", "✨"),
        "hi" to listOf("👋", "😊"),
        "hello" to listOf("👋", "😄", "✨"),
        "নমস্কার" to listOf("🙏", "🌸"),
        "সালাম" to listOf("🌙", "🤲", "✨"),
        "আসসালামু" to listOf("🌙", "🤲", "✨"),
        "thanks" to listOf("🙏", "💐", "😊"),
        "thank" to listOf("🙏", "😊", "💛"),
        "ধন্যবাদ" to listOf("🙏", "💐", "😊"),
        "sorry" to listOf("😔", "🙏", "💔"),
        "দুঃখিত" to listOf("😔", "🙏"),

        // Emotions
        "happy" to listOf("😊", "🥳", "✨"),
        "খুশি" to listOf("😊", "🎉", "✨"),
        "আনন্দ" to listOf("🥳", "🎉", "😄"),
        "haha" to listOf("😂", "🤣", "😆"),
        "lol" to listOf("😂", "🤣"),
        "হাসি" to listOf("😄", "😂", "😊"),
        "sad" to listOf("😢", "😔", "💔"),
        "কষ্ট" to listOf("😔", "😢", "💔"),
        "কান্না" to listOf("😭", "😢", "🥹"),
        "angry" to listOf("😠", "😤", "🔥"),
        "রাগ" to listOf("😠", "😤"),
        "wow" to listOf("😮", "🤩", "🔥"),
        "cool" to listOf("😎", "🔥", "👌"),
        "fire" to listOf("🔥", "⚡", "💥"),
        "আগুন" to listOf("🔥", "💥"),
        "good" to listOf("👍", "😊", "✨"),
        "ভালো" to listOf("👍", "😊", "✨"),
        "সুন্দর" to listOf("😍", "🌸", "✨"),
        "ok" to listOf("👌", "👍", "🫡"),

        // Time, Weather & Nature
        "morning" to listOf("🌅", "☀️", "☕"),
        "সকাল" to listOf("🌅", "☀️", "☕"),
        "night" to listOf("🌙", "⭐", "😴"),
        "রাত" to listOf("🌙", "⭐", "😴"),
        "rain" to listOf("🌧️", "☔", "⛈️"),
        "বৃষ্টি" to listOf("🌧️", "☔", "💧"),
        "sun" to listOf("☀️", "🌻"),
        "flower" to listOf("🌸", "🌺", "🌹", "🪷"),
        "ফুল" to listOf("🌸", "🌺", "🌹", "🪷"),

        // Food & Drink
        "tea" to listOf("☕", "🫖", "🍵"),
        "cha" to listOf("☕", "🫖", "🍵"),
        "চা" to listOf("☕", "🫖", "🍵"),
        "coffee" to listOf("☕", "🥐"),
        "food" to listOf("🍛", "😋", "🍽️"),
        "খাবার" to listOf("🍛", "😋", "🍽️"),
        "ভাত" to listOf("🍚", "🍛"),
        "বিরিয়ানি" to listOf("🍛", "🍗", "😋"),
        "মাছ" to listOf("🐟", "🍛"),
        "cake" to listOf("🎂", "🍰", "🎉"),

        // Culture, Celebration & Tech
        "bangladesh" to listOf("🇧🇩", "🌿", "❤️"),
        "বাংলাদেশ" to listOf("🇧🇩", "🌿", "❤️"),
        "বাংলা" to listOf("🇧🇩", "✍️", "✨"),
        "dhaka" to listOf("🇧🇩", "🏙️"),
        "ঢাকা" to listOf("🇧🇩", "🏙️"),
        "eid" to listOf("🌙", "✨", "🕌", "🤲"),
        "ঈদ" to listOf("🌙", "✨", "🕌", "🤲"),
        "birthday" to listOf("🎂", "🎉", "🥳"),
        "জন্মদিন" to listOf("🎂", "🎉", "🥳"),
        "congrats" to listOf("🎉", "👏", "🏆"),
        "শুভেচ্ছা" to listOf("💐", "🎉", "✨"),
        "cricket" to listOf("🏏", "🇧🇩", "🏆"),
        "ক্রিকেট" to listOf("🏏", "🇧🇩", "🏆"),
        "music" to listOf("🎵", "🎶", "🎧"),
        "গান" to listOf("🎵", "🎶", "🎤"),
        "book" to listOf("📚", "📖"),
        "বই" to listOf("📚", "📖"),
        "phone" to listOf("📱", "💬"),
        "work" to listOf("💼", "💻", "✅"),
        "কাজ" to listOf("💼", "💻", "✅")
    )

    val moodFilters: List<EmojiMoodFilter> = listOf(
        EmojiMoodFilter(
            id = "smile",
            label = "হাসি",
            emojis = listOf("😂", "🤣", "😄", "😊", "😁", "😆", "😅", "🥹", "😉", "😎", "🥳", "🤗", "😌", "😇", "🤩", "😜")
        ),
        EmojiMoodFilter(
            id = "love",
            label = "ভালোবাসা",
            emojis = listOf("❤️", "❤️‍🔥", "🥰", "😍", "😘", "💖", "💕", "💓", "🫶", "💞", "💘", "🌹", "💐", "🤗", "💑", "✨")
        ),
        EmojiMoodFilter(
            id = "wishes",
            label = "শুভেচ্ছা",
            emojis = listOf("🎉", "🎊", "🎂", "💐", "🙏", "🤲", "🌙", "✨", "🏆", "👏", "🥳", "🎈", "🎁", "🌟", "💫", "❤️")
        ),
        EmojiMoodFilter(
            id = "bangla",
            label = "বাংলা",
            emojis = listOf("🇧🇩", "🌙", "🕌", "🤲", "🪔", "🪷", "🌸", "🌺", "🌧️", "☔", "🍵", "🍛", "🐟", "🏏", "🥁", "🪁")
        ),
        EmojiMoodFilter(
            id = "food",
            label = "চা/খাবার",
            emojis = listOf("☕", "🍵", "🫖", "🍛", "🍚", "🍗", "🐟", "🥭", "🍌", "🍰", "🎂", "🍕", "🍔", "🍟", "🍜", "😋")
        ),
        EmojiMoodFilter(
            id = "sad",
            label = "কষ্ট",
            emojis = listOf("😔", "😢", "😭", "💔", "🥹", "😞", "😟", "😓", "🥺", "😩", "😤", "😠", "🤕", "😴", "🌧️", "🙏")
        )
    )

    val categories: List<EmojiCategory> = listOf(
        EmojiCategory(
            id = "smileys",
            label = "Smileys",
            icon = "😊",
            emojis = listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
                "🙂", "😉", "😊", "😇", "🥰", "😍", "🤩", "😘",
                "😋", "😜", "🤪", "😎", "🤓", "🧐", "🥳", "🥹",
                "🤔", "🤫", "🤭", "🫡", "😴", "😌", "😔", "😢",
                "😭", "🥺", "😤", "😠", "🤯", "😱", "🤗", "🫶"
            )
        ),
        EmojiCategory(
            id = "hearts",
            label = "Hearts & Love",
            icon = "❤️",
            emojis = listOf(
                "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
                "❤️‍🔥", "❤️‍🩹", "💔", "💖", "💗", "💓", "💞", "💕",
                "💘", "💝", "💌", "🫶", "💑", "🌹", "💐", "✨"
            )
        ),
        EmojiCategory(
            id = "gestures",
            label = "Gestures",
            icon = "👋",
            emojis = listOf(
                "👋", "🤚", "🖐️", "✋", "👌", "🤌", "🤏", "✌️",
                "🤞", "🤟", "🤘", "🤙", "👍", "👎", "✊", "👊",
                "👏", "🙌", "🫶", "🤲", "🤝", "🙏", "✍️", "💪"
            )
        ),
        EmojiCategory(
            id = "culture",
            label = "Bangla & Fest",
            icon = "🇧🇩",
            emojis = listOf(
                "🇧🇩", "🌙", "🕌", "🤲", "🪔", "🪷", "🌸", "🌺",
                "🌻", "🌿", "🌧️", "☔", "🍵", "☕", "🍛", "🐟",
                "🏏", "🥁", "🪁", "🎉", "🎊", "🎂", "🎁", "🏆"
            )
        ),
        EmojiCategory(
            id = "food",
            label = "Food & Tea",
            icon = "☕",
            emojis = listOf(
                "☕", "🍵", "🫖", "🧃", "🥤", "🍛", "🍚", "🍗",
                "🐟", "🍤", "🍜", "🍲", "🍔", "🍕", "🍟", "🥪",
                "🥭", "🍌", "🍉", "🍓", "🍰", "🎂", "🍩", "🍫"
            )
        ),
        EmojiCategory(
            id = "nature",
            label = "Nature",
            icon = "🌸",
            emojis = listOf(
                "🌸", "🌺", "🌹", "🪷", "🌻", "🌼", "🌷", "🌿",
                "🍀", "🌳", "🌴", "☀️", "🌤️", "⛅", "🌧️", "⛈️",
                "🌈", "🌙", "⭐", "🌟", "🔥", "💧", "🌊", "🦋"
            )
        ),
        EmojiCategory(
            id = "objects",
            label = "Daily & Tech",
            icon = "✨",
            emojis = listOf(
                "✨", "⚡", "💥", "💯", "✅", "❌", "⚠️", "🔔",
                "📚", "📖", "📝", "💻", "📱", "🎧", "🎵", "🎶",
                "🎤", "📷", "💼", "🏠", "🚗", "✈️", "🚀", "⏰"
            )
        ),
        EmojiCategory(
            id = "flags",
            label = "Flags",
            icon = "🌍",
            emojis = listOf(
                "🇧🇩", "🇮🇳", "🇵🇰", "🇸🇦", "🇦🇪", "🇶🇦", "🇰🇼", "🇲🇾",
                "🇸🇬", "🇬🇧", "🇺🇸", "🇨🇦", "🇦🇺", "🇩🇪", "🇫🇷", "🇯🇵",
                "🇰🇷", "🇹🇷", "🇪🇬", "🇮🇩", "🇳🇵", "🇱🇰", "🌍", "🕊️"
            )
        ),
        EmojiCategory(
            id = "kaomoji",
            label = "Kaomoji",
            icon = "◕‿◕",
            emojis = listOf(
                "(◕‿◕)", "(✿◠‿◠)", "(*^▽^*)", "(｡♥‿♥｡)",
                "¯\\_(ツ)_/¯", "(╯°□°)╯", "(ง •̀_•́)ง", "(ಥ﹏ಥ)",
                "(¬‿¬)", "(☞ﾟヮﾟ)☞", "ʕ•ᴥ•ʔ", "(づ｡◕‿‿◕｡)づ",
                "(ノ^_^)ノ", "(•_•)", "(⊙_⊙)", "(≧◡≦)"
            ),
            isKaomoji = true
        )
    )

    fun suggestEmojis(
        currentToken: String,
        transliteratedToken: String,
        previousWord: String?,
        cloudEntries: List<DictionaryEntry>
    ): List<String> {
        val candidates = linkedSetOf<String>()
        val queries = listOfNotNull(
            currentToken.trim().lowercase().takeIf { it.isNotEmpty() },
            transliteratedToken.trim().takeIf { it.isNotEmpty() },
            previousWord?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        )

        // 1. Check user's cloud dictionary emojiHints
        for (q in queries) {
            cloudEntries
                .filter {
                    it.emojiHint.isNotBlank() &&
                        (it.word.equals(q, ignoreCase = true) ||
                            it.shortcut.equals(q, ignoreCase = true) ||
                            it.word.startsWith(q, ignoreCase = true))
                }
                .forEach { entry ->
                    candidates.add(entry.emojiHint)
                }
        }

        // 2. Built-in exact and prefix matches
        for (q in queries) {
            keywordEmojiMap[q]?.forEach { candidates.add(it) }
            if (q.length >= 3) {
                keywordEmojiMap.entries
                    .filter { it.key.startsWith(q) }
                    .take(2)
                    .forEach { entry -> entry.value.forEach { candidates.add(it) } }
            }
        }

        // 3. Sensible bilingual defaults if nothing matched
        if (candidates.isEmpty()) {
            candidates.addAll(listOf("😊", "👍", "❤️", "✨"))
        }

        return candidates.take(5)
    }
}
