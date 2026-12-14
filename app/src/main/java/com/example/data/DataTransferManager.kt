package com.example.data

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.example.engine.CustomTextStyleRecord
import com.example.engine.StyleCategory
import com.example.engine.TextStyleEngine
import com.example.engine.VisualFontChoice
import com.example.ime.OfflineVoiceModelManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class TransferResult(
    val success: Boolean,
    val message: String,
    val count: Int = 0
)

data class FontStyleImportPayload(
    val importedStyles: List<CustomTextStyleRecord>,
    val activeStyleIdToApply: String?
)

/**
 * Play-Policy-compliant Import & Export manager using Android Storage Access Framework (SAF)
 * Uris (zero broad storage permissions):
 * 1. Pinned Clipboard items ONLY (.json)
 * 2. Language-scoped Font Styles (.json style packs + .ttf/.otf font files)
 * 3. Offline Sherpa-ONNX Voice Language Models (.zip containing non-executable .onnx + tokens.txt)
 */
object DataTransferManager {

    private const val CLIPBOARD_FORMAT = "aa_keyboard_pinned_clipboard"
    private const val FONT_STYLES_FORMAT = "aa_keyboard_font_styles"
    private const val VOICE_MANIFEST_FILE = "aa_voice_manifest.json"
    private const val CUSTOM_FONTS_DIR = "custom_fonts"
    private const val MAX_JSON_BYTES = 16 * 1024 * 1024L // 16 MB
    private const val MAX_SINGLE_FONT_BYTES = 8 * 1024 * 1024L // 8 MB
    private const val MAX_VOICE_ZIP_EXTRACT_BYTES = 160 * 1024 * 1024L // 160 MB Zip Bomb guard

    // =========================================================================
    // 1. PINNED CLIPBOARD ONLY — EXPORT & IMPORT
    // =========================================================================

    fun exportPinnedClipboardToUri(
        context: Context,
        uri: Uri,
        cache: KeyboardLocalCache
    ): TransferResult {
        val pinned = cache.getPinnedClipboardItems()
        if (pinned.isEmpty()) {
            return TransferResult(false, "কোনো পিন করা ক্লিপবোর্ড আইটেম নেই")
        }
        return runCatching {
            val json = serializePinnedClipboardJson(pinned)
            val stream = context.contentResolver.openOutputStream(uri)
                ?: return TransferResult(false, "ফাইল সেভ করা যায়নি")
            stream.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            TransferResult(
                success = true,
                message = "${pinned.size}টি পিন করা ক্লিপবোর্ড আইটেম এক্সপোর্ট হয়েছে",
                count = pinned.size
            )
        }.getOrElse {
            TransferResult(false, "ক্লিপবোর্ড এক্সপোর্ট ব্যর্থ হয়েছে")
        }
    }

    fun importPinnedClipboardFromUri(
        context: Context,
        uri: Uri,
        cache: KeyboardLocalCache
    ): TransferResult {
        return runCatching {
            val bytes = readLimitedBytes(context, uri, MAX_JSON_BYTES)
                ?: return TransferResult(false, "ফাইল পড়া যায়নি বা সাইজ অনেক বড়")
            val parsed = parsePinnedClipboardJson(bytes.toString(Charsets.UTF_8))
            if (parsed.isEmpty()) {
                return TransferResult(false, "ফাইলে কোনো বৈধ পিন করা ক্লিপবোর্ড আইটেম পাওয়া যায়নি")
            }
            val added = cache.importPinnedClipboardItems(parsed)
            val msg = if (added > 0) {
                "${added}টি পিন করা ক্লিপবোর্ড আইটেম ইমপোর্ট হয়েছে"
            } else {
                "সব পিন করা আইটেম আগে থেকেই সংরক্ষিত আছে"
            }
            TransferResult(success = true, message = msg, count = added)
        }.getOrElse {
            TransferResult(false, "ভুল ক্লিপবোর্ড ফাইল ফরম্যাট — সঠিক .json ফাইল দিন")
        }
    }

    internal fun serializePinnedClipboardJson(items: List<ClipboardItem>): String {
        val pinnedOnly = items.filter { it.isPinned && it.text.isNotBlank() }
        val arr = JSONArray()
        pinnedOnly.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("text", item.text)
                    put("isPinned", true)
                    put("timestampMillis", item.timestampMillis)
                }
            )
        }
        return JSONObject().apply {
            put("format", CLIPBOARD_FORMAT)
            put("version", 1)
            put("pinnedOnly", true)
            put("exportedAt", System.currentTimeMillis())
            put("items", arr)
        }.toString(2)
    }

    internal fun parsePinnedClipboardJson(rawJson: String): List<ClipboardItem> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val results = mutableListOf<ClipboardItem>()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            extractClipboardArray(arr, now, results)
        } else {
            val root = JSONObject(trimmed)
            val arr = root.optJSONArray("items") ?: root.optJSONArray("pinnedItems") ?: return emptyList()
            extractClipboardArray(arr, now, results)
        }
        return results
    }

    private fun extractClipboardArray(
        arr: JSONArray,
        baseNow: Long,
        out: MutableList<ClipboardItem>
    ) {
        for (i in 0 until arr.length()) {
            val entry = arr.opt(i)
            when (entry) {
                is String -> {
                    val text = entry.trim()
                    if (text.isNotEmpty()) {
                        out.add(
                            ClipboardItem(
                                id = "clip_${UUID.randomUUID().toString().take(8)}",
                                text = text,
                                isPinned = true,
                                timestampMillis = baseNow - i
                            )
                        )
                    }
                }
                is JSONObject -> {
                    // Only import items explicitly pinned (default true for pinned export files)
                    val pinnedFlag = entry.optBoolean("isPinned", true)
                    val text = entry.optString("text").trim()
                    if (pinnedFlag && text.isNotEmpty()) {
                        out.add(
                            ClipboardItem(
                                id = entry.optString("id").ifBlank { "clip_${UUID.randomUUID().toString().take(8)}" },
                                text = text,
                                isPinned = true,
                                timestampMillis = entry.optLong("timestampMillis", baseNow - i)
                            )
                        )
                    }
                }
            }
        }
    }

    // =========================================================================
    // 2. FONT STYLES BY LANGUAGE — EXPORT (.json) & IMPORT (.json / .ttf / .otf)
    // =========================================================================

    fun customFontsDir(context: Context): File =
        File(context.applicationContext.filesDir, CUSTOM_FONTS_DIR).apply {
            if (!exists()) mkdirs()
        }

    fun exportFontStylesByLanguageToUri(
        context: Context,
        uri: Uri,
        category: StyleCategory,
        cache: KeyboardLocalCache
    ): TransferResult {
        return runCatching {
            val customForLang = cache.customTextStyles.value.filter { it.category == category }
            val activeId = cache.activeTextStyleId.value
            val activeBelongsToLang = TextStyleEngine.findStyle(activeId)?.category == category
            val json = serializeFontStylesJson(
                category = category,
                customStyles = customForLang,
                activeStyleId = if (activeBelongsToLang) activeId else null
            )
            val stream = context.contentResolver.openOutputStream(uri)
                ?: return TransferResult(false, "ফন্ট স্টাইল ফাইল সেভ করা যায়নি")
            stream.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val langName = languageDisplayName(category)
            TransferResult(
                success = true,
                message = "$langName ফন্ট স্টাইল এক্সপোর্ট হয়েছে (কাস্টম: ${customForLang.size}টি)",
                count = customForLang.size
            )
        }.getOrElse {
            TransferResult(false, "ফন্ট স্টাইল এক্সপোর্ট ব্যর্থ হয়েছে")
        }
    }

    fun importFontStylesByLanguageFromUri(
        context: Context,
        uri: Uri,
        targetCategory: StyleCategory,
        cache: KeyboardLocalCache
    ): TransferResult {
        return runCatching {
            val bytes = readLimitedBytes(context, uri, MAX_JSON_BYTES)
                ?: return TransferResult(false, "ফাইল পড়া যায়নি বা সাইজ অনুমোদিত সীমার বেশি")
            val fileName = queryDisplayName(context, uri).orEmpty()
            val lowerName = fileName.lowercase(Locale.US)
            val looksLikeFontFile = isValidFontBytes(bytes) ||
                lowerName.endsWith(".ttf") ||
                lowerName.endsWith(".otf") ||
                lowerName.endsWith(".ttc")

            if (looksLikeFontFile) {
                return importSingleFontFileBytes(
                    bytes = bytes,
                    originalFileName = fileName,
                    targetCategory = targetCategory,
                    fontsDir = customFontsDir(context),
                    cache = cache
                )
            }

            val payload = parseFontStylesJson(
                rawJson = bytes.toString(Charsets.UTF_8),
                targetCategory = targetCategory,
                customFontsDir = customFontsDir(context)
            )
            val upserted = cache.upsertCustomTextStyles(payload.importedStyles)
            val activeApplied = payload.activeStyleIdToApply?.let { styleId ->
                if (TextStyleEngine.findStyle(styleId) != null) {
                    cache.setActiveTextStyle(styleId)
                    true
                } else {
                    false
                }
            } ?: false

            if (upserted == 0 && !activeApplied) {
                return TransferResult(
                    false,
                    "ফাইলে কোনো বৈধ ফন্ট স্টাইল পাওয়া যায়নি (.json বা .ttf/.otf ফাইল দিন)"
                )
            }

            val langName = languageDisplayName(targetCategory)
            val msg = when {
                upserted > 0 && activeApplied ->
                    "$langName ভাষায় ${upserted}টি ফন্ট স্টাইল ইমপোর্ট ও চালু হয়েছে"
                upserted > 0 ->
                    "$langName ভাষায় ${upserted}টি ফন্ট স্টাইল ইমপোর্ট হয়েছে"
                else ->
                    "$langName ভাষার সক্রিয় ফন্ট স্টাইল ইমপোর্ট হয়েছে"
            }
            TransferResult(success = true, message = msg, count = upserted)
        }.getOrElse {
            TransferResult(false, "ফন্ট স্টাইল ইমপোর্ট ব্যর্থ — সঠিক .json বা .ttf/.otf ফাইল দিন")
        }
    }

    private fun importSingleFontFileBytes(
        bytes: ByteArray,
        originalFileName: String,
        targetCategory: StyleCategory,
        fontsDir: File,
        cache: KeyboardLocalCache
    ): TransferResult {
        if (bytes.size > MAX_SINGLE_FONT_BYTES || !isValidFontBytes(bytes)) {
            return TransferResult(false, "বৈধ .ttf বা .otf ফন্ট ফাইল নয়")
        }
        val baseName = originalFileName
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9\\u0980-\\u09FF _-]"), "")
            .trim()
            .ifEmpty { "Imported Font" }
            .take(32)
        val ext = if (originalFileName.lowercase(Locale.US).endsWith(".otf")) "otf" else "ttf"
        if (!fontsDir.exists()) fontsDir.mkdirs()
        val styleId = "custom_font_${targetCategory.name.lowercase(Locale.US)}_${UUID.randomUUID().toString().take(8)}"
        val targetFile = File(fontsDir, "$styleId.$ext")
        targetFile.writeBytes(bytes)

        // Verify Android can load this typeface cleanly before registering
        val verified = runCatching { Typeface.createFromFile(targetFile) }.isSuccess
        if (!verified) {
            targetFile.delete()
            return TransferResult(false, "ফন্ট ফাইলটি লোড করা যায়নি — অন্য .ttf/.otf ফাইল চেষ্টা করুন")
        }

        val fallbackVisual = if (targetCategory == StyleCategory.BANGLA) {
            VisualFontChoice.BANGLA_NOTO
        } else {
            VisualFontChoice.DEFAULT_BODY
        }
        val record = CustomTextStyleRecord(
            id = styleId,
            name = baseName,
            category = targetCategory,
            visualFont = fallbackVisual,
            customFontPath = targetFile.absolutePath
        )
        cache.upsertCustomTextStyles(listOf(record))
        cache.setActiveTextStyle(record.id)
        val langName = languageDisplayName(targetCategory)
        return TransferResult(
            success = true,
            message = "$langName ভাষায় \"$baseName\" ফন্ট ইমপোর্ট ও চালু হয়েছে",
            count = 1
        )
    }

    internal fun serializeFontStylesJson(
        category: StyleCategory,
        customStyles: List<CustomTextStyleRecord>,
        activeStyleId: String?
    ): String {
        val scopedCustom = customStyles.filter { it.category == category }
        val customArr = JSONArray()
        scopedCustom.forEach { s ->
            val obj = JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("category", category.name)
                put("visualFont", s.visualFont.name)
                put("prefix", s.prefix)
                put("suffix", s.suffix)
                put("separator", s.separator)
                if (s.combiningMarkCodePoint != null) {
                    put("combiningMarkCodePoint", s.combiningMarkCodePoint)
                }
            }
            val fontFile = s.customFontPath?.let { File(it) }
            if (fontFile != null && fontFile.exists() && fontFile.isFile && fontFile.length() <= MAX_SINGLE_FONT_BYTES) {
                val encoded = encodeBase64(fontFile.readBytes())
                obj.put("fontFileExtension", fontFile.extension.ifBlank { "ttf" })
                obj.put("fontDataBase64", encoded)
            }
            customArr.put(obj)
        }

        val builtInArr = JSONArray()
        TextStyleEngine.stylesForCategory(category)
            .filterNot { it.isCustom }
            .forEach { builtIn ->
                builtInArr.put(
                    JSONObject().apply {
                        put("id", builtIn.id)
                        put("name", builtIn.name)
                        put("visualFont", builtIn.visualFont.name)
                    }
                )
            }

        return JSONObject().apply {
            put("format", FONT_STYLES_FORMAT)
            put("version", 1)
            put("language", category.name)
            put("languageLabel", languageDisplayName(category))
            if (!activeStyleId.isNullOrBlank()) {
                put("activeStyleId", activeStyleId)
            }
            put("exportedAt", System.currentTimeMillis())
            put("customStyles", customArr)
            put("builtInStyles", builtInArr)
        }.toString(2)
    }

    internal fun parseFontStylesJson(
        rawJson: String,
        targetCategory: StyleCategory,
        customFontsDir: File
    ): FontStyleImportPayload {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return FontStyleImportPayload(emptyList(), null)

        val imported = mutableListOf<CustomTextStyleRecord>()
        var activeStyleId: String? = null

        val stylesArray: JSONArray? = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            val root = JSONObject(trimmed)
            val candidateActive = root.optString("activeStyleId").trim()
            if (candidateActive.isNotEmpty() && candidateActive != TextStyleEngine.NORMAL_STYLE_ID) {
                activeStyleId = candidateActive
            }
            root.optJSONArray("customStyles") ?: root.optJSONArray("styles")
        }

        if (stylesArray != null) {
            for (i in 0 until stylesArray.length()) {
                val obj = stylesArray.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue
                val id = obj.optString("id").trim()
                    .ifEmpty { "custom_${targetCategory.name.lowercase(Locale.US)}_${UUID.randomUUID().toString().take(8)}" }
                val visualFont = enumValues<VisualFontChoice>()
                    .firstOrNull { it.name == obj.optString("visualFont") }
                    ?: if (targetCategory == StyleCategory.BANGLA) VisualFontChoice.BANGLA_NOTO else VisualFontChoice.DEFAULT_BODY
                val mark = if (obj.has("combiningMarkCodePoint") && !obj.isNull("combiningMarkCodePoint")) {
                    obj.optInt("combiningMarkCodePoint").takeIf { it in 0x0300..0x036F }
                } else {
                    null
                }

                var restoredFontPath: String? = null
                val fontB64 = obj.optString("fontDataBase64")
                if (fontB64.isNotBlank()) {
                    val decoded = runCatching { decodeBase64(fontB64) }.getOrNull()
                    if (decoded != null && decoded.size <= MAX_SINGLE_FONT_BYTES && isValidFontBytes(decoded)) {
                        if (!customFontsDir.exists()) customFontsDir.mkdirs()
                        val ext = obj.optString("fontFileExtension", "ttf")
                            .lowercase(Locale.US)
                            .let { if (it == "otf") "otf" else "ttf" }
                        val safeFileName = id.replace(Regex("[^a-zA-Z0-9_-]"), "_") + ".$ext"
                        val outFile = File(customFontsDir, safeFileName)
                        outFile.writeBytes(decoded)
                        restoredFontPath = outFile.absolutePath
                    }
                }

                imported.add(
                    CustomTextStyleRecord(
                        id = id,
                        name = name,
                        category = targetCategory,
                        visualFont = visualFont,
                        prefix = obj.optString("prefix"),
                        suffix = obj.optString("suffix"),
                        separator = obj.optString("separator"),
                        combiningMarkCodePoint = mark,
                        customFontPath = restoredFontPath
                    )
                )
            }
        }

        return FontStyleImportPayload(
            importedStyles = imported,
            activeStyleIdToApply = activeStyleId
        )
    }

    internal fun isValidFontBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val isTrueType = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
        val isOpenType = b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code
        val isAppleTrue = b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code
        val isCollection = b0 == 't'.code && b1 == 't'.code && b2 == 'c'.code && b3 == 'f'.code
        return isTrueType || isOpenType || isAppleTrue || isCollection
    }

    // =========================================================================
    // 3. OFFLINE SHERPA-ONNX VOICE MODELS — EXPORT & IMPORT (.zip)
    // =========================================================================

    fun exportOfflineVoiceModelToUri(
        context: Context,
        uri: Uri,
        language: WordLanguage
    ): TransferResult {
        val modelManager = OfflineVoiceModelManager.get(context)
        if (!modelManager.isModelReady(language)) {
            return TransferResult(
                false,
                if (language == WordLanguage.BN) {
                    "আগে বাংলা অফলাইন ভয়েস মডেল ডাউনলোড বা ইমপোর্ট করুন"
                } else {
                    "Download or import the English offline voice model first"
                }
            )
        }
        return runCatching {
            val out = context.contentResolver.openOutputStream(uri)
                ?: return TransferResult(false, "ভয়েস মডেল ফাইল সেভ করা যায়নি")
            val exportedBytes = out.use { stream ->
                exportOfflineVoiceModelToStream(modelManager, language, stream)
            }
            val langLabel = if (language == WordLanguage.BN) "বাংলা" else "English"
            TransferResult(
                success = true,
                message = "$langLabel অফলাইন ভয়েস মডেল এক্সপোর্ট হয়েছে (${formatByteSize(exportedBytes)})",
                count = 4
            )
        }.getOrElse {
            TransferResult(false, "অফলাইন ভয়েস মডেল এক্সপোর্ট ব্যর্থ হয়েছে")
        }
    }

    internal fun exportOfflineVoiceModelToStream(
        modelManager: OfflineVoiceModelManager,
        language: WordLanguage,
        outputStream: OutputStream
    ): Long {
        val spec = OfflineVoiceModelManager.specFor(language)
        val dir = modelManager.modelDir(language)
        var totalWritten = 0L

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)

            // Write manifest metadata
            val manifestBytes = JSONObject().apply {
                put("format", "aa_keyboard_offline_voice")
                put("version", 1)
                put("language", language.name)
                put("folderName", spec.folderName)
                put("modelType", spec.modelType)
                put("exportedAt", System.currentTimeMillis())
            }.toString(2).toByteArray(Charsets.UTF_8)
            zip.putNextEntry(ZipEntry(VOICE_MANIFEST_FILE))
            zip.write(manifestBytes)
            zip.closeEntry()
            totalWritten += manifestBytes.size

            val buf = ByteArray(64 * 1024)
            for (fileSpec in spec.allFiles) {
                val src = File(dir, fileSpec.fileName)
                if (!src.exists() || !src.isFile) {
                    throw IllegalStateException("Missing voice model file: ${fileSpec.fileName}")
                }
                zip.putNextEntry(ZipEntry(fileSpec.fileName))
                FileInputStream(src).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        zip.write(buf, 0, read)
                        totalWritten += read
                    }
                }
                zip.closeEntry()
            }
            zip.finish()
        }
        return totalWritten
    }

    fun importOfflineVoiceModelFromUri(
        context: Context,
        uri: Uri,
        targetLanguage: WordLanguage
    ): TransferResult {
        val modelManager = OfflineVoiceModelManager.get(context)
        return runCatching {
            val input = context.contentResolver.openInputStream(uri)
                ?: return TransferResult(false, "ভয়েস মডেল ফাইল খোলা যায়নি")
            input.use { stream ->
                importOfflineVoiceModelFromStream(modelManager, targetLanguage, stream)
            }
        }.getOrElse {
            TransferResult(
                false,
                "অফলাইন ভয়েস মডেল ইমপোর্ট ব্যর্থ — বৈধ Sherpa-ONNX .zip ফাইল দিন"
            )
        }
    }

    /**
     * Safely imports a Sherpa-ONNX offline model ZIP archive into [targetLanguage]:
     * - Prevents Zip Slip (flattens entry name + canonical path check)
     * - Strictly allows ONLY non-executable .onnx weight files, tokens.txt, and manifest json
     * - Prevents Zip Bombs via total extracted byte limit
     * - Maps standard Sherpa-ONNX filenames (encoder*.onnx, decoder*.onnx, joiner*.onnx, tokens.txt)
     */
    internal fun importOfflineVoiceModelFromStream(
        modelManager: OfflineVoiceModelManager,
        targetLanguage: WordLanguage,
        inputStream: InputStream
    ): TransferResult {
        val spec = OfflineVoiceModelManager.specFor(targetLanguage)
        val stagingDir = File(
            modelManager.modelRootDir(),
            "staging_${targetLanguage.name.lowercase(Locale.US)}_${System.currentTimeMillis()}"
        )
        if (!stagingDir.exists() && !stagingDir.mkdirs()) {
            return TransferResult(false, "অস্থায়ী ফোল্ডার তৈরি করা যায়নি")
        }

        try {
            val stagingCanonical = stagingDir.canonicalPath
            var totalExtractedBytes = 0L
            val extractedFiles = mutableMapOf<String, File>()
            val buf = ByteArray(64 * 1024)

            ZipInputStream(BufferedInputStream(inputStream)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) {
                        zip.closeEntry()
                        continue
                    }
                    // Zip Slip protection: strip any directory path and reject unsafe names
                    val baseName = entry.name
                        .replace('\\', '/')
                        .substringAfterLast('/')
                        .trim()
                    val lower = baseName.lowercase(Locale.US)
                    val isAllowedDataFile = lower.endsWith(".onnx") ||
                        lower == "tokens.txt" ||
                        lower == VOICE_MANIFEST_FILE
                    if (baseName.isEmpty() || baseName.contains("..") || !isAllowedDataFile) {
                        zip.closeEntry()
                        continue
                    }

                    val targetName = resolveTargetVoiceFileName(baseName, spec)
                    if (targetName == null) {
                        zip.closeEntry()
                        continue
                    }

                    val outFile = File(stagingDir, targetName)
                    if (!outFile.canonicalPath.startsWith(stagingCanonical + File.separator)) {
                        zip.closeEntry()
                        continue
                    }

                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val read = zip.read(buf)
                            if (read <= 0) break
                            totalExtractedBytes += read
                            if (totalExtractedBytes > MAX_VOICE_ZIP_EXTRACT_BYTES) {
                                return TransferResult(false, "ফাইলের সাইজ অনুমোদিত সীমার চেয়ে বড়")
                            }
                            fos.write(buf, 0, read)
                        }
                        fos.flush()
                    }
                    extractedFiles[targetName] = outFile
                    zip.closeEntry()
                }
            }

            // Validate all 4 required Sherpa-ONNX model files exist and meet minimum valid size
            val missingOrInvalid = spec.allFiles.filter { fileSpec ->
                val f = extractedFiles[fileSpec.fileName]
                f == null || !f.exists() || f.length() < OfflineVoiceModelManager.minimumValidSize(fileSpec)
            }
            if (missingOrInvalid.isNotEmpty()) {
                return TransferResult(
                    false,
                    "ভয়েস .zip ফাইলে প্রয়োজনীয় মডেল ফাইল (encoder, decoder, joiner, tokens.txt) সম্পূর্ণ নেই"
                )
            }

            // Cancel any in-flight network download for this language and swap atomically
            modelManager.cancelDownload(targetLanguage)
            val finalDir = modelManager.modelDir(targetLanguage)
            if (!finalDir.exists() && !finalDir.mkdirs()) {
                return TransferResult(false, "মডেল ফোল্ডার তৈরি করা যায়নি")
            }

            for (fileSpec in spec.allFiles) {
                val src = extractedFiles.getValue(fileSpec.fileName)
                val dest = File(finalDir, fileSpec.fileName)
                if (dest.exists()) dest.delete()
                if (!src.renameTo(dest)) {
                    src.copyTo(dest, overwrite = true)
                    src.delete()
                }
            }

            modelManager.refreshStates()
            val langLabel = if (targetLanguage == WordLanguage.BN) "বাংলা" else "English"
            return TransferResult(
                success = true,
                message = "$langLabel অফলাইন ভয়েস মডেল ইমপোর্ট হয়েছে — ইন্টারনেট ছাড়াই প্রস্তুত!",
                count = 4
            )
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    private fun resolveTargetVoiceFileName(
        entryBaseName: String,
        spec: com.example.ime.OfflineVoiceModelSpec
    ): String? {
        val lower = entryBaseName.lowercase(Locale.US)
        return when {
            lower == spec.encoderFile.fileName.lowercase(Locale.US) -> spec.encoderFile.fileName
            lower == spec.decoderFile.fileName.lowercase(Locale.US) -> spec.decoderFile.fileName
            lower == spec.joinerFile.fileName.lowercase(Locale.US) -> spec.joinerFile.fileName
            lower == spec.tokensFile.fileName.lowercase(Locale.US) -> spec.tokensFile.fileName
            lower.endsWith(".onnx") && lower.contains("encoder") -> spec.encoderFile.fileName
            lower.endsWith(".onnx") && lower.contains("decoder") -> spec.decoderFile.fileName
            lower.endsWith(".onnx") && lower.contains("joiner") -> spec.joinerFile.fileName
            lower == "tokens.txt" -> spec.tokensFile.fileName
            else -> null
        }
    }

    // =========================================================================
    // HELPERS
    // =========================================================================

    fun languageDisplayName(category: StyleCategory): String = when (category) {
        StyleCategory.ENGLISH -> "English"
        StyleCategory.BANGLA -> "বাংলা"
        StyleCategory.OTHER -> "অন্যান্য"
    }

    fun suggestedFontExportFileName(category: StyleCategory): String = when (category) {
        StyleCategory.ENGLISH -> "aa_keyboard_font_styles_english.json"
        StyleCategory.BANGLA -> "aa_keyboard_font_styles_bangla.json"
        StyleCategory.OTHER -> "aa_keyboard_font_styles_other.json"
    }

    fun suggestedVoiceExportFileName(language: WordLanguage): String = when (language) {
        WordLanguage.BN -> "aa_keyboard_offline_voice_bangla.zip"
        WordLanguage.EN -> "aa_keyboard_offline_voice_english.zip"
    }

    private fun readLimitedBytes(context: Context, uri: Uri, maxBytes: Long): ByteArray? {
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull() ?: uri.lastPathSegment
    }

    private fun encodeBase64(bytes: ByteArray): String {
        return try {
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Throwable) {
            java.util.Base64.getEncoder().encodeToString(bytes)
        }
    }

    private fun decodeBase64(encoded: String): ByteArray {
        return try {
            Base64.decode(encoded, Base64.DEFAULT)
        } catch (_: Throwable) {
            java.util.Base64.getDecoder().decode(encoded)
        }
    }

    private fun formatByteSize(bytes: Long): String {
        val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}
