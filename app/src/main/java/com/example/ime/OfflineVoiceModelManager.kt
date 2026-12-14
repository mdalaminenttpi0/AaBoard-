package com.example.ime

import android.content.Context
import android.util.Log
import com.example.data.WordLanguage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

data class OfflineModelFileSpec(
    val fileName: String,
    val downloadUrl: String,
    val expectedBytes: Long
)

data class OfflineVoiceModelSpec(
    val language: WordLanguage,
    val folderName: String,
    val displayName: String,
    val subtitle: String,
    val modelType: String,
    val encoderFile: OfflineModelFileSpec,
    val decoderFile: OfflineModelFileSpec,
    val joinerFile: OfflineModelFileSpec,
    val tokensFile: OfflineModelFileSpec
) {
    val allFiles: List<OfflineModelFileSpec>
        get() = listOf(encoderFile, decoderFile, joinerFile, tokensFile)

    val totalExpectedBytes: Long
        get() = allFiles.sumOf { it.expectedBytes }

    val sizeLabel: String
        get() = formatMb(totalExpectedBytes)
}

data class OfflineVoiceModelPaths(
    val encoderPath: String,
    val decoderPath: String,
    val joinerPath: String,
    val tokensPath: String,
    val modelType: String
)

sealed interface OfflineModelDownloadState {
    data object NotDownloaded : OfflineModelDownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val currentFileName: String
    ) : OfflineModelDownloadState {
        val percent: Int get() = (progress * 100f).toInt().coerceIn(0, 100)
        val detailLabel: String get() = "${formatMb(downloadedBytes)} / ${formatMb(totalBytes)} ($percent%)"
    }
    data class Ready(val totalBytesOnDisk: Long) : OfflineModelDownloadState {
        val sizeLabel: String get() = formatMb(totalBytesOnDisk)
    }
    data class Error(val message: String) : OfflineModelDownloadState
}

internal fun formatMb(bytes: Long): String {
    val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}

/**
 * Manages self-contained offline Sherpa-ONNX streaming Zipformer ASR model weights
 * stored inside [Context.getFilesDir]/offline_voice_models/<lang>.
 *
 * Only non-executable ONNX weight files and tokens.txt are downloaded at runtime;
 * native JNI runtime libraries are bundled statically in the APK at build time.
 */
class OfflineVoiceModelManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<WordLanguage, Job>()

    private val _states = MutableStateFlow(computeInitialStates())
    val states: StateFlow<Map<WordLanguage, OfflineModelDownloadState>> = _states.asStateFlow()

    fun modelRootDir(): File = File(appContext.filesDir, ROOT_DIR_NAME)

    fun modelDir(language: WordLanguage): File = File(modelRootDir(), specFor(language).folderName)

    fun isModelReady(language: WordLanguage): Boolean {
        val spec = specFor(language)
        val dir = modelDir(language)
        return spec.allFiles.all { fileSpec ->
            val file = File(dir, fileSpec.fileName)
            file.exists() && file.isFile && file.length() >= minimumValidSize(fileSpec)
        }
    }

    fun getModelPaths(language: WordLanguage): OfflineVoiceModelPaths? {
        if (!isModelReady(language)) return null
        val spec = specFor(language)
        val dir = modelDir(language)
        return OfflineVoiceModelPaths(
            encoderPath = File(dir, spec.encoderFile.fileName).absolutePath,
            decoderPath = File(dir, spec.decoderFile.fileName).absolutePath,
            joinerPath = File(dir, spec.joinerFile.fileName).absolutePath,
            tokensPath = File(dir, spec.tokensFile.fileName).absolutePath,
            modelType = spec.modelType
        )
    }

    fun refreshStates() {
        _states.update { current ->
            WordLanguage.entries.associateWith { lang ->
                val existing = current[lang]
                if (existing is OfflineModelDownloadState.Downloading && activeJobs[lang]?.isActive == true) {
                    existing
                } else if (isModelReady(lang)) {
                    OfflineModelDownloadState.Ready(computeBytesOnDisk(lang))
                } else {
                    OfflineModelDownloadState.NotDownloaded
                }
            }
        }
    }

    fun downloadModel(
        language: WordLanguage,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        if (isModelReady(language)) {
            _states.update { it + (language to OfflineModelDownloadState.Ready(computeBytesOnDisk(language))) }
            onComplete?.invoke(true)
            return
        }
        if (activeJobs[language]?.isActive == true) {
            return
        }

        val spec = specFor(language)
        val job = scope.launch {
            try {
                downloadSpecFiles(spec)
                val ready = isModelReady(language)
                if (ready) {
                    _states.update { it + (language to OfflineModelDownloadState.Ready(computeBytesOnDisk(language))) }
                    onComplete?.invoke(true)
                } else {
                    _states.update {
                        it + (language to OfflineModelDownloadState.Error("মডেল ফাইল যাচাই করা যায়নি — আবার চেষ্টা করুন"))
                    }
                    onComplete?.invoke(false)
                }
            } catch (ce: CancellationException) {
                cleanupTempFiles(language)
                _states.update {
                    it + (language to if (isModelReady(language)) {
                        OfflineModelDownloadState.Ready(computeBytesOnDisk(language))
                    } else {
                        OfflineModelDownloadState.NotDownloaded
                    })
                }
                onComplete?.invoke(false)
                throw ce
            } catch (e: Exception) {
                Log.w(TAG, "Offline model download failed for $language", e)
                cleanupTempFiles(language)
                val msg = when {
                    e is java.net.UnknownHostException -> "ইন্টারনেট সংযোগ নেই — প্রথমবার মডেল ডাউনলোডের জন্য ইন্টারনেট চালু করুন"
                    e is java.net.SocketTimeoutException -> "ডাউনলোড টাইমআউট হয়েছে — আবার চেষ্টা করুন"
                    else -> "মডেল ডাউনলোড ব্যর্থ হয়েছে — আবার চেষ্টা করুন"
                }
                _states.update { it + (language to OfflineModelDownloadState.Error(msg)) }
                onComplete?.invoke(false)
            } finally {
                activeJobs.remove(language)
            }
        }
        activeJobs[language] = job
    }

    fun cancelDownload(language: WordLanguage) {
        activeJobs.remove(language)?.cancel()
        cleanupTempFiles(language)
        refreshStates()
    }

    fun deleteModel(language: WordLanguage) {
        activeJobs.remove(language)?.cancel()
        runCatching {
            val dir = modelDir(language)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
        }
        _states.update { it + (language to OfflineModelDownloadState.NotDownloaded) }
    }

    private suspend fun downloadSpecFiles(spec: OfflineVoiceModelSpec) = withContext(Dispatchers.IO) {
        val dir = modelDir(spec.language)
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Could not create model directory: ${dir.absolutePath}")
        }

        val totalExpected = spec.totalExpectedBytes.coerceAtLeast(1L)
        var completedBytes = 0L

        for (fileSpec in spec.allFiles) {
            coroutineContext.ensureActive()
            val targetFile = File(dir, fileSpec.fileName)
            if (targetFile.exists() && targetFile.length() >= minimumValidSize(fileSpec)) {
                completedBytes += targetFile.length()
                emitProgress(
                    language = spec.language,
                    downloadedBytes = completedBytes,
                    totalBytes = totalExpected,
                    currentFileName = fileSpec.fileName
                )
                continue
            }

            val partFile = File(dir, "${fileSpec.fileName}.part")
            if (partFile.exists()) partFile.delete()

            emitProgress(
                language = spec.language,
                downloadedBytes = completedBytes,
                totalBytes = totalExpected,
                currentFileName = fileSpec.fileName
            )

            val downloadedForFile = downloadSingleFileWithRedirects(
                urlString = fileSpec.downloadUrl,
                destinationPart = partFile
            ) { bytesSoFar ->
                emitProgress(
                    language = spec.language,
                    downloadedBytes = completedBytes + bytesSoFar,
                    totalBytes = totalExpected,
                    currentFileName = fileSpec.fileName
                )
            }

            if (downloadedForFile < minimumValidSize(fileSpec)) {
                partFile.delete()
                throw IOException("Incomplete download for ${fileSpec.fileName}: $downloadedForFile bytes")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            completedBytes += targetFile.length()
        }
    }

    private suspend fun downloadSingleFileWithRedirects(
        urlString: String,
        destinationPart: File,
        onBytesProgress: (Long) -> Unit
    ): Long {
        var currentUrl = urlString
        var redirects = 0
        var connection: HttpURLConnection? = null

        try {
            while (redirects < MAX_REDIRECTS) {
                coroutineContext.ensureActive()
                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "AAKeyboard-OfflineASR/1.0")
                }
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (location.isNullOrBlank()) {
                        throw IOException("Redirect without Location header for $currentUrl")
                    }
                    currentUrl = URL(URL(currentUrl), location).toString()
                    redirects++
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    conn.disconnect()
                    throw IOException("HTTP $code downloading $currentUrl")
                }
                connection = conn
                break
            }

            val activeConn = connection ?: throw IOException("Too many redirects downloading $urlString")
            val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
            var totalRead = 0L
            var lastEmitTime = 0L

            activeConn.inputStream.use { input ->
                FileOutputStream(destinationPart).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        totalRead += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= 140L) {
                            lastEmitTime = now
                            onBytesProgress(totalRead)
                        }
                    }
                    output.flush()
                }
            }
            onBytesProgress(totalRead)
            return totalRead
        } finally {
            connection?.disconnect()
        }
    }

    private fun emitProgress(
        language: WordLanguage,
        downloadedBytes: Long,
        totalBytes: Long,
        currentFileName: String
    ) {
        val safeTotal = totalBytes.coerceAtLeast(downloadedBytes).coerceAtLeast(1L)
        val fraction = (downloadedBytes.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        _states.update {
            it + (language to OfflineModelDownloadState.Downloading(
                progress = fraction,
                downloadedBytes = downloadedBytes,
                totalBytes = safeTotal,
                currentFileName = currentFileName
            ))
        }
    }

    private fun cleanupTempFiles(language: WordLanguage) {
        runCatching {
            val dir = modelDir(language)
            dir.listFiles()?.filter { it.name.endsWith(".part") }?.forEach { it.delete() }
        }
    }

    private fun computeBytesOnDisk(language: WordLanguage): Long {
        val spec = specFor(language)
        val dir = modelDir(language)
        return spec.allFiles.sumOf { fileSpec ->
            File(dir, fileSpec.fileName).takeIf { it.exists() }?.length() ?: 0L
        }
    }

    private fun computeInitialStates(): Map<WordLanguage, OfflineModelDownloadState> {
        return WordLanguage.entries.associateWith { lang ->
            if (isModelReady(lang)) {
                OfflineModelDownloadState.Ready(computeBytesOnDisk(lang))
            } else {
                OfflineModelDownloadState.NotDownloaded
            }
        }
    }

    companion object {
        private const val TAG = "OfflineVoiceModelMgr"
        private const val ROOT_DIR_NAME = "offline_voice_models"
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 45_000
        private const val DOWNLOAD_BUFFER_SIZE = 32 * 1024
        private const val MAX_REDIRECTS = 6

        @Volatile
        private var instance: OfflineVoiceModelManager? = null

        fun get(context: Context): OfflineVoiceModelManager {
            return instance ?: synchronized(this) {
                instance ?: OfflineVoiceModelManager(context.applicationContext).also { instance = it }
            }
        }

        val BANGLA_MODEL_SPEC = OfflineVoiceModelSpec(
            language = WordLanguage.BN,
            folderName = "bn_zipformer2_int8",
            displayName = "বাংলা অফলাইন ভয়েস মডেল",
            subtitle = "Vosk Streaming Zipformer2 (int8) • ইন্টারনেট ও Google ছাড়াই বাংলা ভয়েস টাইপিং",
            modelType = "zipformer2",
            encoderFile = OfflineModelFileSpec(
                fileName = "encoder.int8.onnx",
                downloadUrl = "https://huggingface.co/bbbipul/vosk-small-streaming-bn-int8/resolve/main/encoder.int8.onnx",
                expectedBytes = 26_214_060L
            ),
            decoderFile = OfflineModelFileSpec(
                fileName = "decoder.onnx",
                downloadUrl = "https://huggingface.co/bbbipul/vosk-small-streaming-bn-int8/resolve/main/decoder.onnx",
                expectedBytes = 2_093_080L
            ),
            joinerFile = OfflineModelFileSpec(
                fileName = "joiner.int8.onnx",
                downloadUrl = "https://huggingface.co/bbbipul/vosk-small-streaming-bn-int8/resolve/main/joiner.int8.onnx",
                expectedBytes = 259_417L
            ),
            tokensFile = OfflineModelFileSpec(
                fileName = "tokens.txt",
                downloadUrl = "https://huggingface.co/bbbipul/vosk-small-streaming-bn-int8/resolve/main/tokens.txt",
                expectedBytes = 6_252L
            )
        )

        val ENGLISH_MODEL_SPEC = OfflineVoiceModelSpec(
            language = WordLanguage.EN,
            folderName = "en_zipformer_20m_int8",
            displayName = "English Offline Voice Model",
            subtitle = "Sherpa Streaming Zipformer-20M (int8) • 100% offline English speech-to-text",
            modelType = "zipformer",
            encoderFile = OfflineModelFileSpec(
                fileName = "encoder-epoch-99-avg-1.int8.onnx",
                downloadUrl = "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17/resolve/main/encoder-epoch-99-avg-1.int8.onnx",
                expectedBytes = 42_845_182L
            ),
            decoderFile = OfflineModelFileSpec(
                fileName = "decoder-epoch-99-avg-1.onnx",
                downloadUrl = "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17/resolve/main/decoder-epoch-99-avg-1.onnx",
                expectedBytes = 2_092_272L
            ),
            joinerFile = OfflineModelFileSpec(
                fileName = "joiner-epoch-99-avg-1.int8.onnx",
                downloadUrl = "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17/resolve/main/joiner-epoch-99-avg-1.int8.onnx",
                expectedBytes = 259_572L
            ),
            tokensFile = OfflineModelFileSpec(
                fileName = "tokens.txt",
                downloadUrl = "https://huggingface.co/csukuangfj/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17/resolve/main/tokens.txt",
                expectedBytes = 5_048L
            )
        )

        fun specFor(language: WordLanguage): OfflineVoiceModelSpec {
            return when (language) {
                WordLanguage.BN -> BANGLA_MODEL_SPEC
                WordLanguage.EN -> ENGLISH_MODEL_SPEC
            }
        }

        internal fun minimumValidSize(fileSpec: OfflineModelFileSpec): Long {
            // Allow minor size variance while rejecting empty/HTML error pages
            return if (fileSpec.fileName.endsWith(".txt")) {
                512L
            } else {
                (fileSpec.expectedBytes * 0.5).toLong().coerceAtLeast(10_000L)
            }
        }
    }
}
