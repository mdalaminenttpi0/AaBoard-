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
 * Rich bilingual English & Bangla contextual emoji recommender, 10 Bangla mood filters,
 * 12 full emoji categories (750+ curated Unicode emojis), and expressive Kaomoji drawer data.
 */
object EmojiSuggestionEngine {

    private val keywordEmojiMap: Map<String, List<String>> = mapOf(
        // Greetings & Love
        "love" to listOf("❤️", "😍", "🥰", "🫶", "💖", "😘"),
        "ভালোবাসা" to listOf("❤️", "😍", "💖", "🫶", "🥰", "🌹"),
        "bhalobasha" to listOf("❤️", "🥰", "💖", "😍"),
        "heart" to listOf("❤️", "💓", "🫶", "❤️‍🔥", "🩷", "💘"),
        "মন" to listOf("💖", "🫶", "✨", "❤️"),
        "kiss" to listOf("😘", "💋", "😗", "😚", "❤️"),
        "hug" to listOf("🤗", "🫂", "❤️", "🥰"),
        "hi" to listOf("👋", "😊", "🙌"),
        "hello" to listOf("👋", "😄", "✨", "🙂"),
        "bye" to listOf("👋", "😊", "✌️"),
        "নমস্কার" to listOf("🙏", "🌸", "✨"),
        "সালাম" to listOf("🌙", "🤲", "✨", "🕌"),
        "আসসালামু" to listOf("🌙", "🤲", "✨", "🕌"),
        "thanks" to listOf("🙏", "💐", "😊", "❤️"),
        "thank" to listOf("🙏", "😊", "💛", "💐"),
        "ধন্যবাদ" to listOf("🙏", "💐", "😊", "❤️"),
        "sorry" to listOf("😔", "🙏", "💔", "🥺"),
        "দুঃখিত" to listOf("😔", "🙏", "🥺"),
        "please" to listOf("🙏", "🥺", "✨"),

        // Emotions
        "happy" to listOf("😊", "🥳", "✨", "😄", "😁"),
        "খুশি" to listOf("😊", "🎉", "✨", "😄", "🥳"),
        "আনন্দ" to listOf("🥳", "🎉", "😄", "🎊"),
        "haha" to listOf("😂", "🤣", "😆", "😹"),
        "lol" to listOf("😂", "🤣", "💀"),
        "হাসি" to listOf("😄", "😂", "🤣", "😊", "😁"),
        "sad" to listOf("😢", "😔", "💔", "🥹", "😞"),
        "কষ্ট" to listOf("😔", "😢", "💔", "🥺"),
        "কান্না" to listOf("😭", "😢", "🥹", "😥"),
        "cry" to listOf("😭", "😢", "🥹"),
        "angry" to listOf("😠", "😤", "😡", "🤬", "🔥"),
        "রাগ" to listOf("😠", "😤", "😡", "💢"),
        "wow" to listOf("😮", "🤩", "🤯", "🔥"),
        "shock" to listOf("😱", "🤯", "😲", "😳"),
        "cool" to listOf("😎", "🔥", "👌", "🕶️"),
        "fire" to listOf("🔥", "⚡", "💥", "❤️‍🔥"),
        "আগুন" to listOf("🔥", "💥", "⚡"),
        "good" to listOf("👍", "😊", "✨", "👌", "💯"),
        "ভালো" to listOf("👍", "😊", "✨", "❤️"),
        "সুন্দর" to listOf("😍", "🌸", "✨", "💖", "🦋"),
        "ok" to listOf("👌", "👍", "🫡", "✅"),
        "yes" to listOf("✅", "👍", "💯", "🙌"),
        "no" to listOf("❌", "🙅", "👎", "🚫"),
        "sleep" to listOf("😴", "💤", "🥱", "🌙"),
        "ঘুম" to listOf("😴", "💤", "🌙", "🛏️"),
        "sick" to listOf("🤒", "🤧", "😷", "🤕"),
        "think" to listOf("🤔", "🧐", "💭", "💡"),

        // Time, Weather, Animals & Nature
        "morning" to listOf("🌅", "☀️", "☕", "🌻", "🌤️"),
        "সকাল" to listOf("🌅", "☀️", "☕", "🌸"),
        "night" to listOf("🌙", "⭐", "😴", "🌃", "✨"),
        "রাত" to listOf("🌙", "⭐", "😴", "🌌"),
        "rain" to listOf("🌧️", "☔", "⛈️", "💧", "🌈"),
        "বৃষ্টি" to listOf("🌧️", "☔", "💧", "⛈️", "🌈"),
        "sun" to listOf("☀️", "🌻", "🌞", "🌤️"),
        "moon" to listOf("🌙", "🌕", "🌛", "✨"),
        "চাঁদ" to listOf("🌙", "🌕", "✨", "⭐"),
        "star" to listOf("⭐", "🌟", "✨", "💫"),
        "flower" to listOf("🌸", "🌺", "🌹", "🪷", "🌻", "🌷"),
        "ফুল" to listOf("🌸", "🌺", "🌹", "🪷", "🌼"),
        "butterfly" to listOf("🦋", "🌸", "✨"),
        "প্রজাপতি" to listOf("🦋", "🌸", "🌺"),
        "cat" to listOf("🐱", "🐈", "😻", "🐾"),
        "বিড়াল" to listOf("🐱", "🐈", "😻", "🐾"),
        "dog" to listOf("🐶", "🐕", "🐾"),
        "tiger" to listOf("🐯", "🐅", "🇧🇩"),
        "বাঘ" to listOf("🐯", "🐅", "🇧🇩"),
        "bird" to listOf("🐦", "🕊️", "🦜", "🦅"),
        "পাখি" to listOf("🐦", "🕊️", "🦜", "🦚"),

        // Food & Drink
        "tea" to listOf("☕", "🫖", "🍵", "🍪"),
        "cha" to listOf("☕", "🫖", "🍵"),
        "চা" to listOf("☕", "🫖", "🍵", "🍪"),
        "coffee" to listOf("☕", "🥐", "🧋"),
        "food" to listOf("🍛", "😋", "🍽️", "🍗", "🍕"),
        "খাবার" to listOf("🍛", "😋", "🍽️", "🍚"),
        "ভাত" to listOf("🍚", "🍛", "🐟"),
        "বিরিয়ানি" to listOf("🍛", "🍗", "😋", "🌶️"),
        "biryani" to listOf("🍛", "🍗", "😋"),
        "মাছ" to listOf("🐟", "🍛", "🍤"),
        "cake" to listOf("🎂", "🍰", "🧁", "🎉"),
        "mango" to listOf("🥭", "😋", "🌴"),
        "আম" to listOf("🥭", "😋", "💛"),
        "pizza" to listOf("🍕", "🍔", "🍟"),
        "icecream" to listOf("🍦", "🍨", "🍧"),

        // Culture, Celebration, Sports, Travel & Tech
        "bangladesh" to listOf("🇧🇩", "🌿", "❤️", "🐯"),
        "বাংলাদেশ" to listOf("🇧🇩", "🌿", "❤️", "🐯"),
        "বাংলা" to listOf("🇧🇩", "✍️", "✨", "❤️"),
        "dhaka" to listOf("🇧🇩", "🏙️", "🕌"),
        "ঢাকা" to listOf("🇧🇩", "🏙️", "🕌"),
        "eid" to listOf("🌙", "✨", "🕌", "🤲", "🎉"),
        "ঈদ" to listOf("🌙", "✨", "🕌", "🤲", "🎉"),
        "birthday" to listOf("🎂", "🎉", "🥳", "🎁", "🎈"),
        "জন্মদিন" to listOf("🎂", "🎉", "🥳", "🎁", "🎈"),
        "congrats" to listOf("🎉", "👏", "🏆", "🥳", "🎊"),
        "শুভেচ্ছা" to listOf("💐", "🎉", "✨", "🌸", "❤️"),
        "cricket" to listOf("🏏", "🇧🇩", "🏆", "🔥"),
        "ক্রিকেট" to listOf("🏏", "🇧🇩", "🏆", "🔥"),
        "football" to listOf("⚽", "🥅", "🏆", "🔥"),
        "ফুটবল" to listOf("⚽", "🏆", "🔥"),
        "music" to listOf("🎵", "🎶", "🎧", "🎸", "🎤"),
        "গান" to listOf("🎵", "🎶", "🎤", "🎧"),
        "book" to listOf("📚", "📖", "✏️", "🎓"),
        "বই" to listOf("📚", "📖", "✍️"),
        "phone" to listOf("📱", "💬", "📞", "🔋"),
        "work" to listOf("💼", "💻", "✅", "📊", "🚀"),
        "কাজ" to listOf("💼", "💻", "✅", "📝"),
        "money" to listOf("💰", "💵", "💸", "🪙", "💳"),
        "টাকা" to listOf("💰", "💵", "💸", "💳"),
        "travel" to listOf("✈️", "🚗", "🚆", "🌍", "🏖️"),
        "ভ্রমণ" to listOf("✈️", "🚆", "🏖️", "🏔️", "📸"),
        "home" to listOf("🏠", "🏡", "🛋️", "❤️"),
        "বাড়ি" to listOf("🏠", "🏡", "❤️"),
        "time" to listOf("⏰", "⌚", "⏳", "📅"),
        "সময়" to listOf("⏰", "⌚", "⏳"),
        "car" to listOf("🚗", "🚕", "🚙", "🏍️"),
        "gift" to listOf("🎁", "🎀", "🎉", "💐")
    )

    val moodFilters: List<EmojiMoodFilter> = listOf(
        EmojiMoodFilter(
            id = "smile",
            label = "হাসি",
            emojis = listOf(
                "😂", "🤣", "😄", "😊", "😁", "😆", "😅", "🥹",
                "😉", "😎", "🥳", "🤗", "😌", "😇", "🤩", "😜",
                "🤪", "😋", "🤭", "🫡", "😸", "😹", "😺", "✨"
            )
        ),
        EmojiMoodFilter(
            id = "love",
            label = "ভালোবাসা",
            emojis = listOf(
                "❤️", "❤️‍🔥", "🩷", "🥰", "😍", "😘", "💖", "💕",
                "💓", "🫶", "💞", "💘", "💝", "💌", "🌹", "💐",
                "🤗", "🫂", "💑", "💍", "💋", "😻", "🦋", "✨"
            )
        ),
        EmojiMoodFilter(
            id = "wishes",
            label = "শুভেচ্ছা",
            emojis = listOf(
                "🎉", "🎊", "🎂", "💐", "🙏", "🤲", "🌙", "✨",
                "🏆", "👏", "🥳", "🎈", "🎁", "🌟", "💫", "🎇",
                "🎆", "🎀", "👑", "🥇", "🙌", "🥂", "🌸", "❤️"
            )
        ),
        EmojiMoodFilter(
            id = "bangla",
            label = "বাংলা",
            emojis = listOf(
                "🇧🇩", "🌙", "🕌", "🤲", "🪔", "🪷", "🌸", "🌺",
                "🌧️", "☔", "🍵", "☕", "🍛", "🍚", "🐟", "🥭",
                "🏏", "🥁", "🪁", "🐯", "🛶", "🌾", "🌴", "🎉"
            )
        ),
        EmojiMoodFilter(
            id = "food",
            label = "চা/খাবার",
            emojis = listOf(
                "☕", "🍵", "🫖", "🧋", "🍛", "🍚", "🍗", "🐟",
                "🍤", "🥭", "🍌", "🍉", "🍰", "🎂", "🧁", "🍦",
                "🍕", "🍔", "🍟", "🍜", "🍲", "🥟", "🍫", "😋"
            )
        ),
        EmojiMoodFilter(
            id = "sad",
            label = "কষ্ট",
            emojis = listOf(
                "😔", "😢", "😭", "💔", "❤️‍🩹", "🥹", "😞", "😟",
                "😓", "🥺", "😩", "😫", "😤", "😠", "😡", "🤕",
                "🤒", "😴", "🌧️", "🥀", "🫂", "🙏", "😮‍💨", "😶"
            )
        ),
        EmojiMoodFilter(
            id = "nature",
            label = "প্রকৃতি",
            emojis = listOf(
                "🌸", "🌺", "🌹", "🪷", "🌻", "🌷", "🌿", "🍀",
                "🌧️", "☔", "⛈️", "🌈", "☀️", "🌤️", "🌙", "⭐",
                "🌟", "🦋", "🐦", "🕊️", "🌊", "🏔️", "🔥", "💧"
            )
        ),
        EmojiMoodFilter(
            id = "work",
            label = "কাজ",
            emojis = listOf(
                "💼", "💻", "📱", "✅", "📝", "📚", "⏰", "🚀",
                "💡", "🎯", "📊", "📈", "🤝", "👏", "💯", "🔔",
                "📧", "📅", "📌", "🔑", "💰", "💵", "🎓", "✨"
            )
        ),
        EmojiMoodFilter(
            id = "fun",
            label = "খেলা/মজা",
            emojis = listOf(
                "🏏", "⚽", "🏸", "🏀", "🎮", "🕹️", "🎲", "♟️",
                "🎵", "🎶", "🎧", "🎸", "🎤", "🎬", "📸", "🎨",
                "🏆", "🥇", "🎯", "🪁", "🎪", "🎭", "🔥", "⚡"
            )
        ),
        EmojiMoodFilter(
            id = "travel",
            label = "ভ্রমণ",
            emojis = listOf(
                "✈️", "🚗", "🚕", "🚌", "🚆", "🚇", "🏍️", "🚲",
                "⛵", "🚢", "🚀", "🏖️", "🏝️", "🏔️", "🏕️", "🕌",
                "🏙️", "🌉", "🗺️", "🧭", "🧳", "📸", "🌅", "🌍"
            )
        )
    )

    val categories: List<EmojiCategory> = listOf(
        EmojiCategory(
            id = "smileys",
            label = "Smileys & Faces",
            icon = "😊",
            emojis = listOf(
                "😀", "😃", "😄", "😁", "😆", "😅", "🤣", "😂",
                "🙂", "🙃", "🫠", "😉", "😊", "😇", "🥰", "😍",
                "🤩", "😘", "😗", "☺️", "😚", "😙", "🥲", "😋",
                "😛", "😜", "🤪", "😝", "🤑", "🤗", "🤭", "🫢",
                "🫣", "🤫", "🤔", "🫡", "🤐", "🤨", "😐", "😑",
                "😶", "🫥", "😶‍🌫️", "😏", "😒", "🙄", "😬", "😮‍💨",
                "🤥", "🫨", "😌", "😔", "😪", "🤤", "😴", "😷",
                "🤒", "🤕", "🤢", "🤮", "🤧", "🥵", "🥶", "🥴",
                "😵", "😵‍💫", "🤯", "🤠", "🥳", "🥸", "😎", "🤓",
                "🧐", "😕", "🫤", "😟", "🙁", "☹️", "😮", "😯",
                "😲", "😳", "🥺", "🥹", "😦", "😧", "😨", "😰",
                "😥", "😢", "😭", "😱", "😖", "😣", "😞", "😓",
                "😩", "😫", "🥱", "😤", "😡", "😠", "🤬", "😈",
                "👿", "💀", "☠️", "💩", "🤡", "👹", "👺", "👻",
                "👽", "👾", "🤖", "😺", "😸", "😹", "😻", "😼",
                "😽", "🙀", "😿", "😾", "🙈", "🙉", "🙊", "🫶"
            )
        ),
        EmojiCategory(
            id = "hearts",
            label = "Hearts & Love",
            icon = "❤️",
            emojis = listOf(
                "❤️", "🩷", "🧡", "💛", "💚", "💙", "🩵", "💜",
                "🤎", "🖤", "🩶", "🤍", "❤️‍🔥", "❤️‍🩹", "💔", "❣️",
                "💕", "💞", "💓", "💗", "💖", "💘", "💝", "💟",
                "💌", "💋", "🫶", "🤗", "🫂", "💑", "👩‍❤️‍👨", "💏",
                "💍", "💎", "🌹", "🥀", "💐", "🌷", "🌸", "🌺",
                "🎀", "🧸", "🍫", "🥂", "✨", "🌟", "💫", "🦋",
                "😍", "🥰", "😘", "😻", "🫰", "🤞", "🕊️", "🌙"
            )
        ),
        EmojiCategory(
            id = "gestures",
            label = "Hands & People",
            icon = "👋",
            emojis = listOf(
                "👋", "🤚", "🖐️", "✋", "🖖", "🫱", "🫲", "🫳",
                "🫴", "🫷", "🫸", "👌", "🤌", "🤏", "✌️", "🤞",
                "🫰", "🤟", "🤘", "🤙", "👈", "👉", "👆", "🖕",
                "👇", "☝️", "🫵", "👍", "👎", "✊", "👊", "🤛",
                "🤜", "👏", "🙌", "🫶", "👐", "🤲", "🤝", "🙏",
                "✍️", "💅", "🤳", "💪", "🦾", "🦵", "🦶", "👂",
                "👃", "🧠", "🫀", "👀", "👁️", "👅", "👄", "🫦",
                "👶", "🧒", "👦", "👧", "🧑", "👨", "👩", "🧓",
                "👴", "👵", "🧕", "👳", "👮", "👷", "🧑‍⚕️", "🧑‍🎓",
                "🧑‍🏫", "🧑‍💻", "🧑‍🍳", "🧑‍🎨", "💃", "🕺", "🏃", "🚶"
            )
        ),
        EmojiCategory(
            id = "culture",
            label = "Bangla & Fest",
            icon = "🇧🇩",
            emojis = listOf(
                "🇧🇩", "🌙", "🕌", "🤲", "📿", "🪔", "🪷", "🌸",
                "🌺", "🌻", "🌼", "🌿", "🌾", "🌴", "🌧️", "☔",
                "⛈️", "🌈", "🍵", "☕", "🫖", "🍛", "🍚", "🐟",
                "🍤", "🥭", "🍌", "🥥", "🌶️", "🏏", "🥁", "🪘",
                "🪁", "🛶", "🐯", "🐅", "🦚", "🕊️", "🎉", "🎊",
                "🎈", "🎂", "🎁", "🎀", "🎆", "🎇", "🧨", "✨",
                "🏮", "👑", "🏆", "🥇", "💐", "🌹", "🎶", "❤️"
            )
        ),
        EmojiCategory(
            id = "food",
            label = "Food & Drinks",
            icon = "☕",
            emojis = listOf(
                "☕", "🍵", "🫖", "🧋", "🧃", "🥤", "🥛", "🍼",
                "🍺", "🍻", "🥂", "🍷", "🍹", "🍸", "🧊", "💧",
                "🍛", "🍚", "🍙", "🍜", "🍝", "🍲", "🥘", "🥗",
                "🍗", "🍖", "🥩", "🍤", "🍣", "🥟", "🌮", "🌯",
                "🍔", "🍟", "🍕", "🌭", "🥪", "🫓", "🥐", "🍞",
                "🥖", "🥨", "🧀", "🥚", "🍳", "🥞", "🧇", "🥓",
                "🍎", "🍏", "🍐", "🍊", "🍋", "🍌", "🍉", "🍇",
                "🍓", "🫐", "🍈", "🍒", "🍑", "🥭", "🍍", "🥥",
                "🥝", "🍅", "🍆", "🥑", "🥦", "🥬", "🥒", "🌶️",
                "🌽", "🥕", "🧄", "🧅", "🥔", "🍠", "🥜", "🍯",
                "🍰", "🎂", "🧁", "🥧", "🍮", "🍭", "🍬", "🍫",
                "🍿", "🍩", "🍪", "🍦", "🍧", "🍨", "🍽️", "😋"
            )
        ),
        EmojiCategory(
            id = "nature",
            label = "Animals & Nature",
            icon = "🦋",
            emojis = listOf(
                "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻", "🐼",
                "🐨", "🐯", "🦁", "🐮", "🐷", "🐸", "🐵", "🐔",
                "🐧", "🐦", "🐤", "🦆", "🦅", "🦉", "🦇", "🐺",
                "🐴", "🦄", "🐝", "🪱", "🐛", "🦋", "🐌", "🐞",
                "🐜", "🪲", "🐢", "🐍", "🦎", "🦖", "🦕", "🐙",
                "🦑", "🦐", "🦞", "🦀", "🐠", "🐟", "🐡", "🐬",
                "🐳", "🐋", "🦈", "🐊", "🐅", "🐆", "🦓", "🦍",
                "🐘", "🦒", "🐪", "🦘", "🐕", "🐈", "🦜", "🦚",
                "🕊️", "🦢", "🦩", "🐾", "🌸", "🌺", "🌹", "🪷",
                "🌻", "🌼", "🌷", "🪻", "🌿", "☘️", "🍀", "🍁",
                "🍂", "🍃", "🌱", "🪴", "🌲", "🌳", "🌴", "🌵",
                "☀️", "🌤️", "⛅", "🌥️", "☁️", "🌦️", "🌧️", "⛈️",
                "🌩️", "🌨️", "❄️", "☃️", "🌬️", "💨", "🌪️", "🌈",
                "🌙", "🌕", "🌖", "🌗", "🌘", "🌑", "⭐", "🌟",
                "✨", "⚡", "☄️", "🔥", "💧", "🌊", "🌍", "🌏"
            )
        ),
        EmojiCategory(
            id = "travel",
            label = "Travel & Places",
            icon = "✈️",
            emojis = listOf(
                "🚗", "🚕", "🚙", "🚌", "🚎", "🏎️", "🚓", "🚑",
                "🚒", "🚐", "🛻", "🚚", "🚛", "🚜", "🏍️", "🛵",
                "🛺", "🚲", "🛴", "🚂", "🚆", "🚇", "🚊", "🚝",
                "✈️", "🛫", "🛬", "🚁", "🛶", "⛵", "🚤", "🛳️",
                "⛴️", "🚢", "🚀", "🛸", "🏠", "🏡", "🏢", "🏥",
                "🏦", "🏨", "🏪", "🏫", "🏛️", "🕌", "🛕", "⛪",
                "🏙️", "🌃", "🌆", "🌇", "🌉", "🌌", "🏖️", "🏝️",
                "🏜️", "🏔️", "⛰️", "🌋", "🏕️", "🏞️", "🗺️", "🧭",
                "🧳", "⛽", "🚦", "🛣️", "🌅", "🌄", "🎆", "🌍"
            )
        ),
        EmojiCategory(
            id = "activities",
            label = "Sports & Fun",
            icon = "🏏",
            emojis = listOf(
                "🏏", "⚽", "🏀", "🏈", "⚾", "🥎", "🎾", "🏐",
                "🏉", "🥏", "🎱", "🏓", "🏸", "🏒", "🏑", "🥍",
                "⛳", "🏹", "🎣", "🤿", "🥊", "🥋", "🎽", "🛹",
                "⛸️", "🎿", "🏋️", "🚴", "🏊", "🧗", "🤸", "🧘",
                "🏆", "🥇", "🥈", "🥉", "🏅", "🎖️", "🏵️", "🎗️",
                "🎫", "🎟️", "🎪", "🎭", "🎨", "🎬", "🎤", "🎧",
                "🎼", "🎹", "🥁", "🎷", "🎺", "🎸", "🎻", "🪕",
                "🎲", "♟️", "🎯", "🎳", "🎮", "🕹️", "🧩", "🪁"
            )
        ),
        EmojiCategory(
            id = "objects",
            label = "Daily & Tech",
            icon = "📱",
            emojis = listOf(
                "📱", "📲", "💻", "⌨️", "🖥️", "🖨️", "🖱️", "💾",
                "💿", "📷", "📸", "📹", "🎥", "📞", "☎️", "📺",
                "📻", "🎙️", "⏰", "⌚", "⏱️", "⏲️", "⏳", "🔋",
                "🪫", "🔌", "💡", "🔦", "🕯️", "💰", "💴", "💵",
                "💶", "💷", "💸", "💳", "🪙", "🧾", "💎", "⚖️",
                "🔧", "🔨", "⚒️", "🛠️", "⛏️", "🔩", "⚙️", "🧲",
                "💊", "🩺", "🩹", "🧬", "🔬", "🔭", "📡", "📚",
                "📖", "📓", "📔", "📒", "📕", "📗", "📘", "📙",
                "📝", "✏️", "✒️", "🖊️", "🖍️", "📎", "📌", "📍",
                "✂️", "📏", "📐", "🗂️", "📁", "📅", "📆", "📊",
                "📈", "📉", "✉️", "📧", "📨", "📦", "🔒", "🔓",
                "🔑", "🗝️", "🔔", "🔕", "📣", "📢", "💼", "🎒"
            )
        ),
        EmojiCategory(
            id = "symbols",
            label = "Symbols & Signs",
            icon = "✨",
            emojis = listOf(
                "✨", "⚡", "💥", "🔥", "💫", "🌟", "💯", "✅",
                "☑️", "✔️", "❌", "❎", "➕", "➖", "✖️", "➗",
                "♾️", "❓", "❔", "❕", "❗", "‼️", "⁉️", "⚠️",
                "🚫", "⛔", "🚳", "🔞", "♻️", "✳️", "✴️", "❇️",
                "⬆️", "↗️", "➡️", "↘️", "⬇️", "↙️", "⬅️", "↖️",
                "↕️", "↔️", "🔄", "🔁", "🔂", "▶️", "⏸️", "⏹️",
                "⏩", "⏪", "🔊", "🔇", "🎵", "🎶", "💬", "💭",
                "🗨️", "🗯️", "💤", "💢", "♠️", "♥️", "♦️", "♣️",
                "☪️", "🕉️", "☮️", "☯️", "✝️", "✡️", "🔴", "🟠",
                "🟡", "🟢", "🔵", "🟣", "⚫", "⚪", "🔶", "🔷"
            )
        ),
        EmojiCategory(
            id = "flags",
            label = "World Flags",
            icon = "🌍",
            emojis = listOf(
                "🇧🇩", "🇮🇳", "🇵🇰", "🇳🇵", "🇱🇰", "🇧🇹", "🇲🇻", "🇦🇫",
                "🇸🇦", "🇦🇪", "🇶🇦", "🇰🇼", "🇴🇲", "🇧🇭", "🇯🇴", "🇪🇬",
                "🇹🇷", "🇮🇷", "🇮🇶", "🇲🇾", "🇸🇬", "🇮🇩", "🇹🇭", "🇻🇳",
                "🇵🇭", "🇯🇵", "🇰🇷", "🇨🇳", "🇦🇺", "🇳🇿", "🇬🇧", "🇮🇪",
                "🇺🇸", "🇨🇦", "🇲🇽", "🇧🇷", "🇦🇷", "🇨🇴", "🇩🇪", "🇫🇷",
                "🇮🇹", "🇪🇸", "🇵🇹", "🇳🇱", "🇧🇪", "🇨🇭", "🇸🇪", "🇳🇴",
                "🇩🇰", "🇫🇮", "🇵🇱", "🇷🇺", "🇺🇦", "🇿🇦", "🇳🇬", "🇰🇪",
                "🇲🇦", "🇵🇸", "🏁", "🚩", "🏳️", "🏴", "🌍", "🕊️"
            )
        ),
        EmojiCategory(
            id = "kaomoji",
            label = "Kaomoji",
            icon = "◕‿◕",
            emojis = listOf(
                "(◕‿◕)", "(✿◠‿◠)", "(*^▽^*)", "(｡♥‿♥｡)",
                "(≧◡≦)", "(^‿^)", "(´｡• ᵕ •｡`)", "(◍•ᴗ•◍)",
                "(づ｡◕‿‿◕｡)づ", "(ノ^_^)ノ", "ʕ•ᴥ•ʔ", "(ᵔᴥᵔ)",
                "¯\\_(ツ)_/¯", "(¬‿¬)", "(☞ﾟヮﾟ)☞", "(•_•)",
                "(⊙_⊙)", "(°o°)", "(ง •̀_•́)ง", "(╯°□°)╯",
                "(ಥ﹏ಥ)", "(T_T)", "(;´༎ຶٹ༎ຶ`)", "(っ˘̩╭╮˘̩)っ",
                "( ˘ ³˘)♥", "(♥ω♥*)", "(*≧ω≦)", "(✧ω✧)",
                "ヾ(⌐■_■)ノ♪", "♪(´ε｀ )", "(￣▽￣)ノ", "☆*:.｡.o(≧▽≦)o.｡.:*☆"
            ),
            isKaomoji = true
        )
    )

    val totalEmojiCount: Int
        get() = categories.sumOf { it.emojis.size }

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

    /**
     * Searches emojis using English keywords, Bangla keywords, Romanized Avro transliteration,
     * mood labels, and category names so users get instant contextual emoji matches without
     * leaving the IME or triggering focus conflicts.
     */
    fun searchEmojis(query: String, limit: Int = 24): List<String> {
        val cleaned = query.trim().lowercase()
        if (cleaned.isEmpty()) return emptyList()

        val avroBangla = if (cleaned.any { it in 'a'..'z' }) {
            AvroPhoneticEngine.transliterate(cleaned)
        } else {
            ""
        }
        val queryTerms = buildList {
            add(cleaned)
            if (avroBangla.isNotBlank() && avroBangla != cleaned) add(avroBangla)
        }

        val matches = linkedSetOf<String>()

        // 1. Exact keyword matches first
        for (term in queryTerms) {
            keywordEmojiMap[term]?.let { matches.addAll(it) }
        }

        // 2. Prefix and substring keyword matches
        for (term in queryTerms) {
            if (term.length >= 2) {
                keywordEmojiMap.entries
                    .filter { (key, _) -> key.startsWith(term) || (term.length >= 3 && key.contains(term)) }
                    .forEach { (_, emojis) -> matches.addAll(emojis) }
            }
        }

        // 3. Mood filter label & id matches
        for (term in queryTerms) {
            moodFilters
                .filter { it.id.contains(term, ignoreCase = true) || it.label.contains(term, ignoreCase = true) }
                .forEach { matches.addAll(it.emojis) }
        }

        // 4. Category label & id matches
        for (term in queryTerms) {
            categories
                .filter { !it.isKaomoji && (it.id.contains(term, ignoreCase = true) || it.label.contains(term, ignoreCase = true)) }
                .forEach { matches.addAll(it.emojis.take(16)) }
        }

        return matches.take(limit)
    }
}
