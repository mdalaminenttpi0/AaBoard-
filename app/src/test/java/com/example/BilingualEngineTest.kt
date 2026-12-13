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
import com.example.engine.BijoyLayoutEngine
import com.example.engine.BilingualAutoCorrectEngine
import com.example.engine.EmojiSuggestionEngine
import com.example.engine.NumberHiddenKeys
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

        val styledEn = TextStyleEngine.applyStyle("AaBoard", TextStyleEngine.englishStyles.first().id)
        assertNotEquals("AaBoard", styledEn)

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
        assertEquals(oneVariants, NumberHiddenKeys.variantsForNumberKey("১"))

        val twoVariants = NumberHiddenKeys.variantsForNumberKey("2")
        assertTrue(twoVariants.containsAll(listOf("²", "⅔", "⅖")))
        assertEquals(twoVariants, NumberHiddenKeys.variantsForNumberKey("২"))

        assertTrue(NumberHiddenKeys.variantsForNumberKey("3").contains("⅜"))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("4").contains("⅘"))
        assertTrue(NumberHiddenKeys.variantsForNumberKey("0").containsAll(listOf("⁰", "ⁿ", "∅")))

        assertEquals("²", NumberHiddenKeys.hintForNumberKey("2"))
        assertTrue(NumberHiddenKeys.qwertyHiddenOptions('w', useBanglaDigit = false).containsAll(listOf("2", "²", "⅔")))
        assertTrue(NumberHiddenKeys.qwertyHiddenOptions('q', useBanglaDigit = true).containsAll(listOf("১", "½", "⅓", "⅕")))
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

        assertEquals(8, PresetKeyboardThemes.presets.size)
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "cox_ocean" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "dhaka_cyber" })
        assertTrue(PresetKeyboardThemes.presets.any { it.id == "sonargaon_gold" })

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
}
