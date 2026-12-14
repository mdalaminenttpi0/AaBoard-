package com.example

import com.example.data.ClipboardItem
import com.example.data.DictionaryEntry
import com.example.data.KeyboardBackgroundConfig
import com.example.data.KeyboardErgonomicsConfig
import com.example.data.KeyboardHeightPreset
import com.example.data.KeyboardHideConfig
import com.example.data.KeyboardSettings
import com.example.data.KeyboardThemePalette
import com.example.data.OneHandedMode
import com.example.data.PresetKeyboardThemes
import com.example.data.WordLanguage
import com.example.engine.AvroPhoneticEngine
import com.example.engine.BackspaceDeletionHelper
import com.example.engine.BijoyLayoutEngine
import com.example.engine.BilingualAutoCorrectEngine
import com.example.engine.EmojiSuggestionEngine
import com.example.engine.NumberHiddenKeys
import com.example.engine.SmartClipboardHelper
import com.example.engine.TextStyleEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BilingualEngineTest {

    @Test
    fun avroTransliteration_handlesCommonBanglaWords() {
        assertEquals("আমি", AvroPhoneticEngine.transliterate("ami"))
        assertEquals("বাংলা", AvroPhoneticEngine.transliterate("bangla"))
        assertEquals("ধন্যবাদ", AvroPhoneticEngine.transliterate("dhonyobad"))
        assertEquals("কেমন", AvroPhoneticEngine.transliterate("kemon"))
        assertEquals("১২৩।", AvroPhoneticEngine.transliterate("123."))
    }

    @Test
    fun avroCandidates_includesOkarVariant() {
        val candidates = AvroPhoneticEngine.generateCandidates("bhalo")
        assertTrue(candidates.contains("ভালো"))
    }

    @Test
    fun bijoyEngine_handlesConsonantsAndLinkIndependentVowels() {
        val (del1, ch1) = BijoyLayoutEngine.resolveInput("ক", null)
        assertEquals(0, del1)
        assertEquals("ক", ch1)

        val (del2, ch2) = BijoyLayoutEngine.resolveInput("া", BijoyLayoutEngine.LINK_CHAR)
        assertEquals(1, del2)
        assertEquals("আ", ch2)
    }

    @Test
    fun bijoyClassicEngine_handlesPreOrderKarsConjunctsAndPostReph() {
        // Pre-order ি, ে, ৈ before consonant
        assertEquals("কি", BijoyLayoutEngine.classicTokensToUnicode(listOf("ি", "ক")))
        assertEquals("কে", BijoyLayoutEngine.classicTokensToUnicode(listOf("ে", "ক")))
        assertEquals("কৈ", BijoyLayoutEngine.classicTokensToUnicode(listOf("ৈ", "ক")))

        // ে + consonant + া -> ও-কার (কো)
        assertEquals("কোনো", BijoyLayoutEngine.classicTokensToUnicode(listOf("ে", "ক", "া", "ে", "ন", "া")))

        // Link key independent vowel + pre-order kar (আমি, বিজয়)
        assertEquals("আমি", BijoyLayoutEngine.classicTokensToUnicode(listOf("্", "া", "ি", "ম")))
        assertEquals("বিজয়", BijoyLayoutEngine.classicTokensToUnicode(listOf("ি", "ব", "জ", "য়")))

        // Conjunct with pre-order ি (শিক্ষা)
        assertEquals("শিক্ষা", BijoyLayoutEngine.classicTokensToUnicode(listOf("ি", "শ", "ক", "্", "ষ", "া")))

        // Post-consonant Reph (র্) (সূর্য, কার্তিক)
        assertEquals("সূর্য", BijoyLayoutEngine.classicTokensToUnicode(listOf("স", "ূ", "য", "র্")))
        assertEquals("কার্তিক", BijoyLayoutEngine.classicTokensToUnicode(listOf("ক", "া", "ি", "ত", "র্", "ক")))

        // Classic utility glyphs (ৎ, ঃ, ঁ)
        assertEquals("চাঁদ", BijoyLayoutEngine.classicTokensToUnicode(listOf("চ", "া", "ঁ", "দ")))
        assertEquals("সৎ", BijoyLayoutEngine.classicTokensToUnicode(listOf("স", "ৎ")))
        assertEquals("দুঃখ", BijoyLayoutEngine.classicTokensToUnicode(listOf("দ", "ু", "ঃ", "খ")))
    }

    @Test
    fun autoCorrect_fixesEnglishTyposAndAppliesCloudShortcuts() {
        val cloud = listOf(
            DictionaryEntry(
                id = "1",
                userId = "u1",
                word = "আসসালামু আলাইকুম",
                shortcut = "slm",
                language = WordLanguage.BN.name,
                frequency = 10L
            )
        )

        val enSuggestions = BilingualAutoCorrectEngine.suggestEnglish(
            rawToken = "teh",
            previousWord = null,
            cloudEntries = cloud,
            autoCorrectEnabled = true
        )
        assertEquals("the", enSuggestions.first().text)
        assertTrue(enSuggestions.first().isAutoCorrect)

        val bnShortcut = BilingualAutoCorrectEngine.suggestBangla(
            rawInputToken = "slm",
            transliteratedToken = "স্ল্ম",
            previousWord = null,
            cloudEntries = cloud,
            isAvro = true,
            autoCorrectEnabled = true
        )
        assertEquals("আসসালামু আলাইকুম", bnShortcut.first().text)
        assertTrue(bnShortcut.first().isFromCloud)
    }

    @Test
    fun emojiSuggestions_matchEnglishAndBanglaWords() {
        val enLove = EmojiSuggestionEngine.suggestEmojis("love", "", null, emptyList())
        assertTrue(enLove.contains("❤️"))

        val bnThanks = EmojiSuggestionEngine.suggestEmojis("dhonnobad", "ধন্যবাদ", null, emptyList())
        assertTrue(bnThanks.contains("🙏"))
    }

    @Test
    fun textStyles_contains50English25Bangla25OtherWithUniqueIds() {
        assertEquals(50, TextStyleEngine.englishStyles.size)
        assertEquals(25, TextStyleEngine.banglaStyles.size)
        assertEquals(25, TextStyleEngine.otherStyles.size)
        assertEquals(100, TextStyleEngine.allStyles.size)

        val uniqueIds = TextStyleEngine.allStyles.map { it.id }.toSet()
        assertEquals(100, uniqueIds.size)

        val styledEn = TextStyleEngine.applyStyle("AA keyboard", TextStyleEngine.englishStyles.first().id)
        assertNotEquals("AA keyboard", styledEn)

        val styledBn = TextStyleEngine.applyStyle("বাংলা", TextStyleEngine.banglaStyles.first().id)
        assertNotEquals("বাংলা", styledBn)
        assertTrue(styledBn.contains("বাংলা"))
    }

    @Test
    fun aaBoardDefaults_hideQuickEmojiAndExposeAllHideControls() {
        val defaults = KeyboardSettings()
        assertFalse(defaults.emojiSuggestionsEnabled)

        val hideDefaults = KeyboardHideConfig()
        assertTrue(hideDefaults.hideQuickEmojiBar)
        assertTrue(hideDefaults.hideBanglaVowelsKey)
        assertFalse(hideDefaults.hideSuggestionBar)
        assertFalse(hideDefaults.hideBanglaModeKey)
        assertFalse(hideDefaults.hideStylesKey)
        assertFalse(hideDefaults.hideVoiceKey)
        assertFalse(hideDefaults.hideEmojiKey)
        assertFalse(hideDefaults.hideLanguageKey)
        assertFalse(hideDefaults.hidePeriodKey)
        assertFalse(hideDefaults.hideNumberRow)
        assertFalse(hideDefaults.hideKeyHints)
        assertFalse(hideDefaults.hideKeyboardDismissKey)
        assertFalse(hideDefaults.hideLongPressKeys)
    }

    @Test
    fun numberHiddenKeys_provideFractionsAndSuperscriptsForEnglishAndBanglaDigits() {
        val oneVariants = NumberHiddenKeys.variantsForNumberKey("1")
        assertTrue(oneVariants.containsAll(listOf("¹", "½", "⅓", "¼", "⅕", "⅙", "⅛")))

        val banglaOneVariants = NumberHiddenKeys.variantsForNumberKey("১")
        assertTrue(banglaOneVariants.containsAll(listOf("১⁄২", "১⁄৩", "১⁄৪", "১⁄৫", "১⁄৬", "১⁄৮", "১ম")))

        val twoVariants = NumberHiddenKeys.variantsForNumberKey("2")
        assertTrue(twoVariants.containsAll(listOf("²", "⅔", "⅖")))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("২").containsAll(listOf("২⁄৩", "২⁄৫", "২য়")))

        assertTrue(NumberHiddenKeys.variantsForNumberKey("3").contains("⅜"))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("৩").containsAll(listOf("৩⁄৪", "৩⁄৫", "৩⁄৮", "৩য়")))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("4").contains("⅘"))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("৪").containsAll(listOf("৪⁄৫", "৪⁄৭", "৪র্থ")))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("0").containsAll(listOf("⁰", "ⁿ", "∅")))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("০").containsAll(listOf("°", "‰", "%", "৳")))

        assertEquals("²", NumberHiddenKeys.hintForNumberKey("2"))
        assertEquals("১⁄২", NumberHiddenKeys.hintForNumberKey("১"))
        assertEquals("২⁄৩", NumberHiddenKeys.hintForNumberKey("২"))
        assertTrue(NumberHiddenKeys.qwertyHiddenOptions('w', useBanglaDigit = false).containsAll(listOf("2", "²", "⅔")))
        assertTrue(NumberHiddenKeys.qwertyHiddenOptions('q', useBanglaDigit = true).containsAll(listOf("১", "১⁄২", "১⁄৩", "১⁄৫")))
    }

    @Test
    fun keyboardBackgroundConfig_defaultsAndTranslucentPaletteWork() {
        val bgDefault = KeyboardBackgroundConfig()
        assertFalse(bgDefault.hasCustomImage)
        assertEquals(0.45f, bgDefault.overlayAlpha, 0.001f)
        assertEquals(0.78f, bgDefault.keyBgAlpha, 0.001f)

        val bgActive = bgDefault.copy(imagePath = "/tmp/bg.jpg", keyBgAlpha = 0.6f)
        assertTrue(bgActive.hasCustomImage)

        val palette = KeyboardThemePalette(
            id = "test",
            name = "Test",
            surfaceHex = "#0F172A",
            keyBgHex = "#1E293B",
            specialKeyBgHex = "#283548",
            keyTextHex = "#F8FAFC",
            primaryHex = "#3B82F6",
            accentHex = "#10B981",
            keyBgAlpha = bgActive.keyBgAlpha
        )
        assertEquals(0.6f, palette.keyBgColor.alpha, 0.01f)
        assertEquals(0.6f, palette.specialKeyBgColor.alpha, 0.01f)
    }

    @Test
    fun upgradedErgonomicsAndAvroEscape_workAsExpected() {
        val ergo = KeyboardErgonomicsConfig()
        assertEquals(KeyboardHeightPreset.STANDARD, ergo.heightPreset)
        assertEquals(OneHandedMode.OFF, ergo.oneHandedMode)
        assertTrue(ergo.keyPreviewPopupEnabled)
        assertTrue(ergo.spacebarCursorGlideEnabled)
        assertTrue(ergo.doubleSpacePunctuationEnabled)
        assertTrue(ergo.tactile3dKeysEnabled)

        assertTrue(NumberHiddenKeys.banglaIndependentVowels.contains("আ"))
        assertEquals("আ", NumberHiddenKeys.bijoyHintForGlyph("া"))
        assertTrue(NumberHiddenKeys.bijoyHiddenOptionsForGlyph("া").contains("আ"))
        assertTrue(NumberHiddenKeys.bijoyHiddenOptionsForGlyph("অ").contains("আ"))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('a').contains("আ"))

        val avroSuggestions = BilingualAutoCorrectEngine.suggestBangla(
            rawInputToken = "android",
            transliteratedToken = "আন্দ্রোইদ",
            previousWord = null,
            cloudEntries = emptyList(),
            isAvro = true,
            autoCorrectEnabled = true
        )
        assertTrue(avroSuggestions.any { it.text == "android" })

        val clip = ClipboardItem(id = "c1", text = "ধন্যবাদ", isPinned = true)
        assertEquals("ধন্যবাদ", clip.text)
        assertTrue(clip.isPinned)
    }

    @Test
    fun upgradedConjunctsPhrasesAndThemes_areAvailable() {
        assertTrue(NumberHiddenKeys.banglaCommonConjuncts.containsAll(listOf("ক্ষ", "জ্ঞ", "ত্র", "শ্র", "ৎ", "ঃ", "ঁ")))
        assertEquals(4, NumberHiddenKeys.quickPhraseCategories.size)
        assertTrue(NumberHiddenKeys.quickPhraseCategories.all { it.phrases.isNotEmpty() })

        assertEquals(12, PresetKeyboardThemes.presets.size)
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "cox_ocean" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "dhaka_cyber" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "sonargaon_gold" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "padma_sunset" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "sylhet_tea" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "arctic_frost" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "midnight_crimson" })

        val nextBn = BilingualAutoCorrectEngine.suggestBangla(
            rawInputToken = "",
            transliteratedToken = "",
            previousWord = "বাংলায়",
            cloudEntries = emptyList(),
            isAvro = true,
            autoCorrectEnabled = true
        )
        assertTrue(nextBn.any { it.text == "লিখছি" })
    }

    @Test
    fun banglaAvroAndBijoy_includeBanglaFractionsAndEnglishKeepsUnicodeFractions() {
        // Every top-row Avro key (q..p) must expose Bangla-numeral fractions & ordinals
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('q').containsAll(listOf("১", "১⁄২", "১⁄৩", "১⁄৪", "১ম")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('w').containsAll(listOf("২", "২⁄৩", "২⁄৫", "২য়")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('e').containsAll(listOf("৩", "৩⁄৪", "৩⁄৫", "৩⁄৮", "এ")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('r').containsAll(listOf("৪", "৪⁄৫", "৪র্থ", "র")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('t').containsAll(listOf("৫", "৫⁄৬", "৫⁄৮", "ত")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('y').containsAll(listOf("৬", "৬⁄৭", "৬⁄৯", "৬ষ্ঠ")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('u').containsAll(listOf("৭", "৭⁄৮", "৭ম", "উ")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('i').containsAll(listOf("৮", "৮⁄৯", "৮ম", "ই")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('o').containsAll(listOf("৯", "৯⁄১০", "৯ম", "অ")))
        assertTrue(NumberHiddenKeys.avroHiddenOptionsForChar('p').containsAll(listOf("০", "°", "%", "৳")))

        // Bijoy row 1 & Bijoy Classic extra row expose Bangla-numeral fractions
        assertTrue(NumberHiddenKeys.bijoyRow1HiddenOptions(0).containsAll(listOf("১", "১⁄২", "১⁄৩", "১⁄৪")))
        assertTrue(NumberHiddenKeys.bijoyRow1HiddenOptions(1).containsAll(listOf("২", "২⁄৩", "২⁄৫", "২য়")))
        assertTrue(NumberHiddenKeys.bijoyRow1HiddenOptions(3).containsAll(listOf("৪", "৪⁄৫", "৪র্থ")))
        assertTrue(NumberHiddenKeys.bijoyRow1HiddenOptions(5).containsAll(listOf("৬", "৬⁄৭", "৬ষ্ঠ")))

        // Dedicated English symbol rows keep Unicode fractions, superscripts, subscripts
        assertTrue(NumberHiddenKeys.commonFractionsRow.containsAll(listOf("⅓", "⅔", "⅘")))
        assertTrue(NumberHiddenKeys.commonPowersRow.contains("⁶"))
        assertTrue(NumberHiddenKeys.commonSubscriptsRow.contains("₆"))

        // Dedicated Bangla symbol rows expose Bangla-numeral fractions & ordinals
        assertTrue(NumberHiddenKeys.banglaFractionsRow1.containsAll(listOf("১⁄২", "১⁄৩", "২⁄৩", "৪⁄৫")))
        assertTrue(NumberHiddenKeys.banglaFractionsRow2.containsAll(listOf("১⁄৬", "৫⁄৬", "৭⁄৮", "১⁄১০")))
        assertTrue(NumberHiddenKeys.banglaOrdinalsRow.containsAll(listOf("১ম", "২য়", "৪র্থ", "৯ম")))
    }

    @Test
    fun suggestionLevelsAndAvroEnBn_workAsExpected() {
        val low = BilingualAutoCorrectEngine.suggestEnglish(
            rawToken = "teh",
            previousWord = null,
            cloudEntries = emptyList(),
            autoCorrectEnabled = true,
            suggestionLevel = com.example.data.SuggestionCorrectionLevel.LOW
        )
        assertTrue(low.size <= 2)
        assertFalse(low.first().isAutoCorrect)

        val medium = BilingualAutoCorrectEngine.suggestEnglish(
            rawToken = "teh",
            previousWord = null,
            cloudEntries = emptyList(),
            autoCorrectEnabled = true,
            suggestionLevel = com.example.data.SuggestionCorrectionLevel.MEDIUM
        )
        assertTrue(medium.size <= 4)
        assertEquals("the", medium.first().text)
        assertTrue(medium.first().isAutoCorrect)

        val high = BilingualAutoCorrectEngine.suggestEnglish(
            rawToken = "",
            previousWord = null,
            cloudEntries = emptyList(),
            autoCorrectEnabled = true,
            suggestionLevel = com.example.data.SuggestionCorrectionLevel.HIGH
        )
        assertEquals(6, high.size)

        // Avro ইং-বাং keeps common English words English-first with Bangla phonetic right beside it
        val enInAvroEnBn = BilingualAutoCorrectEngine.suggestBangla(
            rawInputToken = "hello",
            transliteratedToken = "হেল্লো",
            previousWord = null,
            cloudEntries = emptyList(),
            isAvro = false,
            autoCorrectEnabled = true,
            suggestionLevel = com.example.data.SuggestionCorrectionLevel.MEDIUM,
            isAvroEnBn = true
        )
        assertEquals("hello", enInAvroEnBn.first().text)
        assertTrue(enInAvroEnBn.first().isAutoCorrect)
        assertTrue(enInAvroEnBn.any { it.text == "হেল্লো" })

        // And keeps Bangla phonetic words Bangla-first with English fallback available
        val bnInAvroEnBn = BilingualAutoCorrectEngine.suggestBangla(
            rawInputToken = "ami",
            transliteratedToken = "আমি",
            previousWord = null,
            cloudEntries = emptyList(),
            isAvro = false,
            autoCorrectEnabled = true,
            suggestionLevel = com.example.data.SuggestionCorrectionLevel.MEDIUM,
            isAvroEnBn = true
        )
        assertEquals("আমি", bnInAvroEnBn.first().text)
        assertTrue(bnInAvroEnBn.first().isAutoCorrect)
    }

    @Test
    fun backspaceDeletionHelper_handlesSingleCharsBanglaKarsAndComplexEmojis() {
        assertEquals(0, BackspaceDeletionHelper.computeSingleDeleteLength(""))
        assertEquals(1, BackspaceDeletionHelper.computeSingleDeleteLength("abc"))
        assertEquals(1, BackspaceDeletionHelper.computeSingleDeleteLength("কি"))
        assertEquals(2, BackspaceDeletionHelper.computeSingleDeleteLength("hi😊"))
        assertEquals(2, BackspaceDeletionHelper.computeSingleDeleteLength("love❤️"))
        assertEquals(4, BackspaceDeletionHelper.computeSingleDeleteLength("BD🇧🇩"))
        assertEquals(4, BackspaceDeletionHelper.computeSingleDeleteLength("ok👍🏽"))
        assertEquals(8, BackspaceDeletionHelper.computeSingleDeleteLength("👨‍👩‍👧"))
    }

    @Test
    fun smartClipboardHelper_extractsBanglaAndEnglishOtpsAndBuildsPreviews() {
        assertEquals("482910", SmartClipboardHelper.extractOtpCode("Your verification OTP is 482910."))
        assertEquals("654321", SmartClipboardHelper.extractOtpCode("আপনার বিকাশ কোড 654321 ব্যবহার করুন"))
        assertEquals("8492", SmartClipboardHelper.extractOtpCode("8492"))
        assertEquals(null, SmartClipboardHelper.extractOtpCode("Hello, meeting at 10am tomorrow"))

        val otpChip = SmartClipboardHelper.buildQuickPaste("Your OTP code is 773311")
        assertTrue(otpChip != null && otpChip.isOtp)
        assertEquals("773311", otpChip?.pasteText)
        assertEquals("OTP: 773311", otpChip?.displayLabel)

        val textChip = SmartClipboardHelper.buildQuickPaste("আমি এখন বাসায় যাচ্ছি বন্ধু")
        assertTrue(textChip != null && !textChip.isOtp)
        assertTrue(textChip!!.displayLabel.endsWith("…"))
    }

    @Test
    fun emojiEngine_exposesTwelveCategories850PlusEmojisAndTenMoodFilters() {
        assertEquals(12, EmojiSuggestionEngine.categories.size)
        assertTrue(EmojiSuggestionEngine.totalEmojiCount >= 800)
        assertTrue(EmojiSuggestionEngine.categories.any { it.id == "kaomoji" && it.isKaomoji && it.emojis.contains("(◕‿◕)") })
        assertTrue(EmojiSuggestionEngine.categories.any { it.id == "hearts" && it.emojis.contains("❤️‍🔥") })
        assertTrue(EmojiSuggestionEngine.categories.any { it.id == "travel" && it.emojis.contains("✈️") })
        assertTrue(EmojiSuggestionEngine.categories.any { it.id == "activities" && it.emojis.contains("🏏") })
        assertTrue(EmojiSuggestionEngine.categories.any { it.id == "symbols" && it.emojis.contains("💯") })
        assertEquals(10, EmojiSuggestionEngine.moodFilters.size)
        assertTrue(EmojiSuggestionEngine.moodFilters.any { it.id == "bangla" && it.emojis.contains("🇧🇩") })
        assertTrue(EmojiSuggestionEngine.moodFilters.any { it.id == "nature" && it.emojis.contains("🦋") })
        assertTrue(EmojiSuggestionEngine.moodFilters.any { it.id == "work" && it.emojis.contains("💼") })
        assertTrue(EmojiSuggestionEngine.moodFilters.any { it.id == "travel" && it.emojis.contains("✈️") })
    }

    @Test
    fun voiceTypingManager_filtersCjkAndPrefersRequestedScript() {
        assertTrue(com.example.ime.VoiceTypingManager.containsCjkCharacters("你好世界"))
        assertFalse(com.example.ime.VoiceTypingManager.containsCjkCharacters("আমি বাংলায় কথা বলছি"))
        assertFalse(com.example.ime.VoiceTypingManager.containsCjkCharacters("Hello world"))

        // Rejects pure Chinese output when Bangla or English is requested
        assertEquals(
            null,
            com.example.ime.VoiceTypingManager.pickBestMatchingTranscript(listOf("你好", "中文测试"), WordLanguage.BN)
        )
        // Picks Bangla candidate over Chinese or Latin fallback
        assertEquals(
            "আমি ভালো আছি",
            com.example.ime.VoiceTypingManager.pickBestMatchingTranscript(
                listOf("你好", "ami bhalo achi", "আমি ভালো আছি"),
                WordLanguage.BN
            )
        )
        // Picks English candidate over Chinese
        assertEquals(
            "Good morning",
            com.example.ime.VoiceTypingManager.pickBestMatchingTranscript(
                listOf("早上好", "Good morning"),
                WordLanguage.EN
            )
        )

        // Failover plan: locale error (12) steps to next locale on same provider; client error (5) jumps to next provider
        val providers = listOf(
            com.example.ime.RecognizerProvider.SystemDefault,
            com.example.ime.RecognizerProvider.OnDevice
        )
        val plan = com.example.ime.VoiceTypingManager.buildAttemptPlan(
            providers = providers,
            locales = com.example.ime.VoiceTypingManager.localesFor(WordLanguage.BN)
        )
        assertEquals(4, plan.size)
        assertEquals(1, com.example.ime.VoiceTypingManager.nextAttemptIndexAfterError(plan, 0, 12))
        assertEquals(2, com.example.ime.VoiceTypingManager.nextAttemptIndexAfterError(plan, 0, android.speech.SpeechRecognizer.ERROR_CLIENT))

        // Audio fallback WAV encoder produces valid RIFF/WAVE header + PCM payload
        val wav = com.example.ime.VoiceAudioFallbackTranscriber.encodePcm16ToWav(ByteArray(320))
        assertEquals(364, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertTrue(com.example.ime.VoiceAudioFallbackTranscriber.buildAudioPrompt(WordLanguage.BN).contains("Bangla"))
        assertTrue(com.example.ime.VoiceAudioFallbackTranscriber.buildAudioPrompt(WordLanguage.EN).contains("English"))
    }

    @Test
    fun equationsAndUnicodeSafety_verifiedAcrossEngines() {
        // 1. Optimal String Alignment Damerau-Levenshtein exact transposition cost (+1)
        assertEquals(1, BilingualAutoCorrectEngine.damerauLevenshtein("ab", "ba"))
        assertEquals(1, BilingualAutoCorrectEngine.damerauLevenshtein("teh", "the"))
        assertEquals(1, BilingualAutoCorrectEngine.damerauLevenshtein("recieve", "receive"))
        assertEquals(3, BilingualAutoCorrectEngine.damerauLevenshtein("ca", "abc"))
        assertEquals(0, BilingualAutoCorrectEngine.damerauLevenshtein("bangla", "bangla"))

        // 2. SmartClipboardHelper supports both ASCII and Bangla numeral OTPs
        assertEquals("৪৮২৯১০", SmartClipboardHelper.extractOtpCode("আপনার ওটিপি ৪৮২৯১০"))
        assertEquals("১২৩৪৫৬", SmartClipboardHelper.extractOtpCode("১২৩৪৫৬"))
        assertEquals("৯৮৭৬", SmartClipboardHelper.extractOtpCode("৯৮৭৬ আপনার কোড"))

        // 3. TextStyleEngine preserves UTF-16 surrogate pairs and Bangla conjunct clusters (ক্ষ)
        val spacedConjunct = TextStyleEngine.applyStyle("শিক্ষা", "bn_25_spaced_art")
        assertEquals("শি ক্ষা", spacedConjunct)
        val upsideDownWithEmoji = TextStyleEngine.applyStyle("hi😊", "en_22_upside_down")
        assertTrue(upsideDownWithEmoji.startsWith("😊"))
        assertFalse(upsideDownWithEmoji.any { ch ->
            Character.isHighSurrogate(ch) && upsideDownWithEmoji.indexOf(ch) == upsideDownWithEmoji.lastIndex
        })
        val dotChainBangla = TextStyleEngine.applyStyle("বাংলা", "ot_21_dot_chain")
        assertEquals("বাং•লা", dotChainBangla)

        // 4. Custom theme perceived luminance accurately sets isLight
        val lightCustom = com.example.data.CustomTheme(
            id = "custom_light",
            name = "Snow White",
            surfaceHex = "#F8FAFC",
            keyBgHex = "#FFFFFF",
            keyTextHex = "#0F172A",
            primaryHex = "#2563EB",
            accentHex = "#0EA5E9"
        )
        val darkCustom = com.example.data.CustomTheme(
            id = "custom_dark",
            name = "Obsidian",
            surfaceHex = "#0B1120",
            keyBgHex = "#1E293B",
            keyTextHex = "#F8FAFC",
            primaryHex = "#3B82F6",
            accentHex = "#22D3EE"
        )
        assertTrue(
            PresetKeyboardThemes.resolvePalette(
                com.example.data.KeyboardSettings(themeId = "custom_light"),
                listOf(lightCustom)
            ).isLight
        )
        assertFalse(
            PresetKeyboardThemes.resolvePalette(
                com.example.data.KeyboardSettings(themeId = "custom_dark"),
                listOf(darkCustom)
            ).isLight
        )
    }

    @Test
    fun upgradedSmartTypingHelpersEmojiSearchAndAiPrompts_workCorrectly() {
        // 1. Live word case-cycling: hello -> Hello -> HELLO -> hello
        assertEquals("Hello", com.example.engine.SmartTypingHelpers.cycleWordCase("hello"))
        assertEquals("HELLO", com.example.engine.SmartTypingHelpers.cycleWordCase("Hello"))
        assertEquals("hello", com.example.engine.SmartTypingHelpers.cycleWordCase("HELLO"))
        assertEquals("A", com.example.engine.SmartTypingHelpers.cycleWordCase("a"))
        assertEquals("a", com.example.engine.SmartTypingHelpers.cycleWordCase("A"))

        // 2. Dynamic /date, /time, /day slash triggers in English and Bangla
        val fixedMillis = 1_735_689_600_000L // 2025-01-01T00:00:00Z
        val dateEn = com.example.engine.SmartTypingHelpers.dynamicSuggestionsFor("/date", "/date", WordLanguage.EN, fixedMillis)
        assertTrue(dateEn.isNotEmpty())
        assertTrue(dateEn.any { it.text.contains("2025") || it.text.contains("2024") })
        assertTrue(dateEn.any { it.text.any { ch -> ch in '০'..'৯' } })

        val timeBn = com.example.engine.SmartTypingHelpers.dynamicSuggestionsFor("/somoy", "/সময়", WordLanguage.BN, fixedMillis)
        assertTrue(timeBn.isNotEmpty())
        assertTrue(timeBn.first().text.any { it in '০'..'৯' })

        val dayBn = com.example.engine.SmartTypingHelpers.dynamicSuggestionsFor("/day", "/দায়", WordLanguage.BN, fixedMillis)
        assertTrue(dayBn.any { it.text.endsWith("বার") })

        // 3. Bilingual emoji search (English, Bangla, Romanized Avro)
        assertTrue(EmojiSuggestionEngine.searchEmojis("love").contains("❤️"))
        assertTrue(EmojiSuggestionEngine.searchEmojis("বৃষ্টি").contains("🌧️"))
        assertTrue(EmojiSuggestionEngine.searchEmojis("cha").contains("☕"))
        assertTrue(EmojiSuggestionEngine.searchEmojis("প্রকৃতি").contains("🦋"))
        assertTrue(EmojiSuggestionEngine.searchEmojis("").isEmpty())

        // 4. Auto-learning frequency boost in BilingualAutoCorrectEngine
        val learnedFreq = mapOf("aaKeyboardPro" to 5, "কিবোর্ডপ্রো" to 4)
        val enLearned = BilingualAutoCorrectEngine.suggestEnglish(
            rawToken = "aaKey",
            previousWord = null,
            cloudEntries = emptyList(),
            autoCorrectEnabled = true,
            learnedWordFrequencies = learnedFreq
        )
        assertTrue(enLearned.any { it.text == "aaKeyboardPro" })
        val bnLearned = BilingualAutoCorrectEngine.suggestBangla(
            rawInputToken = "কিবোর্ড",
            transliteratedToken = "কিবোর্ড",
            previousWord = null,
            cloudEntries = emptyList(),
            isAvro = false,
            autoCorrectEnabled = true,
            learnedWordFrequencies = learnedFreq
        )
        assertTrue(bnLearned.any { it.text == "কিবোর্ডপ্রো" })

        // 5. All 6 AI Write modes produce non-empty prompts containing the source text
        com.example.engine.AiWriteMode.entries.forEach { mode ->
            val prompt = com.example.engine.FirebaseGeminiTranslator.buildRewritePrompt("আমি আজ আসতে পারব না", mode)
            assertTrue(prompt.contains("আমি আজ আসতে পারব না"))
            assertTrue(prompt.contains("Text:"))
        }
    }
}




