package jai.novel.explainer.data.tts

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

enum class KokoroDownloadStage {
    NOT_DOWNLOADED,
    DOWNLOADING,
    EXTRACTING,
    READY,
    ERROR
}

data class KokoroModelState(
    val activeModelId: String = VoiceCatalog.DEFAULT_KOKORO_MODEL_ID,
    val stage: KokoroDownloadStage = KokoroDownloadStage.NOT_DOWNLOADED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val extractedFiles: Int = 0,
    val statusMessage: String = "Not downloaded yet",
    val modelDirPath: String? = null,
    val installedModelIds: Set<String> = emptySet(),
    val error: String? = null
) {
    val progressFraction: Float
        get() = when {
            stage == KokoroDownloadStage.READY -> 1f
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val downloadedMb: Float get() = downloadedBytes / (1024f * 1024f)
    val totalMb: Float get() = totalBytes / (1024f * 1024f)
    val speedMbPerSec: Float get() = speedBytesPerSec / (1024f * 1024f)
}

/**
 * Downloads, extracts, tracks, and manages multiple on-device sherpa-onnx neural TTS models
 * (Kokoro English v0.19 with 11 speakers, Piper Amy lightweight, etc.) with live progress.
 */
class KokoroModelManager(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val modelsParent: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val _state = MutableStateFlow(inspectExistingState(VoiceCatalog.DEFAULT_KOKORO_MODEL_ID))
    val state: StateFlow<KokoroModelState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var activeCall: okhttp3.Call? = null

    @Volatile
    private var cancelRequested: Boolean = false

    fun modelDirFor(modelId: String): File {
        val spec = VoiceCatalog.modelById(modelId)
        return File(modelsParent, spec.extractedDirName)
    }

    fun isModelReady(modelId: String = _state.value.activeModelId): Boolean {
        return isModelComplete(modelDirFor(modelId))
    }

    fun getModelDir(modelId: String = _state.value.activeModelId): File? {
        val dir = modelDirFor(modelId)
        return if (isModelComplete(dir)) dir else null
    }

    fun getInstalledModelIds(): Set<String> {
        return VoiceCatalog.downloadableModels
            .filter { isModelComplete(File(modelsParent, it.extractedDirName)) }
            .map { it.id }
            .toSet()
    }

    fun selectModel(modelId: String) {
        val normalizedId = VoiceCatalog.normalizeModelId(modelId)
        if (_state.value.stage != KokoroDownloadStage.DOWNLOADING &&
            _state.value.stage != KokoroDownloadStage.EXTRACTING &&
            (_state.value.activeModelId != normalizedId || _state.value.stage == KokoroDownloadStage.ERROR)
        ) {
            _state.value = inspectExistingState(normalizedId)
        }
    }

    private fun inspectExistingState(modelId: String): KokoroModelState {
        val spec = VoiceCatalog.modelById(modelId)
        val dir = File(modelsParent, spec.extractedDirName)
        val installed = getInstalledModelIds()
        return if (isModelComplete(dir)) {
            val sizeBytes = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            KokoroModelState(
                activeModelId = spec.id,
                stage = KokoroDownloadStage.READY,
                downloadedBytes = sizeBytes,
                totalBytes = sizeBytes,
                statusMessage = "${spec.displayName} ready on device (${String.format("%.0f", sizeBytes / (1024f * 1024f))} MB)",
                modelDirPath = dir.absolutePath,
                installedModelIds = installed
            )
        } else {
            KokoroModelState(
                activeModelId = spec.id,
                stage = KokoroDownloadStage.NOT_DOWNLOADED,
                statusMessage = "Not downloaded yet (${spec.approxSizeLabel})",
                installedModelIds = installed
            )
        }
    }

    suspend fun downloadAndInstall(modelId: String = _state.value.activeModelId): Result<File> =
        withContext(Dispatchers.IO) {
            val spec = VoiceCatalog.modelById(modelId)
            val modelRoot = File(modelsParent, spec.extractedDirName)
            val archiveFile = File(modelsParent, spec.archiveName)

            if (isModelComplete(modelRoot)) {
                _state.value = inspectExistingState(spec.id)
                return@withContext Result.success(modelRoot)
            }

            activeJob = coroutineContext[Job]
            cancelRequested = false
            runCatching {
                if (archiveFile.exists()) archiveFile.delete()

                _state.value = KokoroModelState(
                    activeModelId = spec.id,
                    stage = KokoroDownloadStage.DOWNLOADING,
                    statusMessage = "Connecting to ${spec.displayName} release…",
                    installedModelIds = getInstalledModelIds()
                )

                val request = Request.Builder().url(spec.downloadUrl).build()
                val call = httpClient.newCall(request)
                activeCall = call
                call.execute().use { response ->
                    if (cancelRequested || activeJob?.isCancelled == true) {
                        throw CancellationException("Download cancelled")
                    }
                    if (!response.isSuccessful) {
                        throw IOException("Download failed (HTTP ${response.code}).")
                    }
                    val body = response.body ?: throw IOException("Empty download response.")
                    val totalBytes = body.contentLength().coerceAtLeast(0L)

                    body.byteStream().use { input ->
                        FileOutputStream(archiveFile).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var downloaded = 0L
                            var lastReportTime = System.currentTimeMillis()
                            var lastReportBytes = 0L

                            while (true) {
                                if (cancelRequested || activeJob?.isCancelled == true) {
                                    throw CancellationException("Download cancelled")
                                }
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read

                                val now = System.currentTimeMillis()
                                val elapsed = now - lastReportTime
                                if (elapsed >= 220L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                    val deltaBytes = downloaded - lastReportBytes
                                    val speed = if (elapsed > 0L) (deltaBytes * 1000L) / elapsed else 0L
                                    lastReportTime = now
                                    lastReportBytes = downloaded

                                    val pct = if (totalBytes > 0L) {
                                        "${((downloaded * 100L) / totalBytes).coerceIn(0, 100)}%"
                                    } else {
                                        "${String.format("%.1f", downloaded / (1024f * 1024f))} MB"
                                    }
                                    if (!cancelRequested) {
                                        _state.value = _state.value.copy(
                                            activeModelId = spec.id,
                                            stage = KokoroDownloadStage.DOWNLOADING,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes,
                                            speedBytesPerSec = speed,
                                            statusMessage = "Downloading ${spec.displayName} ($pct)…"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                activeCall = null

                if (cancelRequested || activeJob?.isCancelled == true) {
                    throw CancellationException("Download cancelled")
                }

                _state.value = _state.value.copy(
                    stage = KokoroDownloadStage.EXTRACTING,
                    speedBytesPerSec = 0L,
                    extractedFiles = 0,
                    statusMessage = "Extracting ${spec.displayName} on device…"
                )

                var extractedCount = 0
                BufferedInputStream(FileInputStream(archiveFile)).use { bis ->
                    BZip2CompressorInputStream(bis, true).use { bzis ->
                        TarArchiveInputStream(bzis).use { tar ->
                            while (true) {
                                if (cancelRequested || activeJob?.isCancelled == true) {
                                    throw CancellationException("Extraction cancelled")
                                }
                                val entry = tar.nextEntry ?: break
                                val outFile = File(modelsParent, entry.name)
                                if (!outFile.canonicalPath.startsWith(modelsParent.canonicalPath)) {
                                    throw SecurityException("Blocked unsafe archive entry: ${entry.name}")
                                }
                                if (entry.isDirectory) {
                                    outFile.mkdirs()
                                } else {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { out -> tar.copyTo(out) }
                                    extractedCount++
                                    if (extractedCount % 5 == 0) {
                                        _state.value = _state.value.copy(
                                            extractedFiles = extractedCount,
                                            statusMessage = "Extracting files ($extractedCount extracted)…"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                archiveFile.delete()
                val readyState = inspectExistingState(spec.id)
                if (readyState.stage != KokoroDownloadStage.READY) {
                    throw IOException("Extraction finished, but model files were incomplete.")
                }
                _state.value = readyState
                modelRoot
            }.onFailure { err ->
                activeCall = null
                archiveFile.delete()
                if (cancelRequested || err is CancellationException) {
                    _state.value = inspectExistingState(spec.id).copy(
                        statusMessage = "Download cancelled."
                    )
                } else {
                    _state.value = KokoroModelState(
                        activeModelId = spec.id,
                        stage = KokoroDownloadStage.ERROR,
                        statusMessage = err.message ?: "Download failed.",
                        installedModelIds = getInstalledModelIds(),
                        error = err.message
                    )
                }
            }
        }

    fun cancelDownload() {
        cancelRequested = true
        runCatching { activeCall?.cancel() }
        activeCall = null
        activeJob?.cancel()
        activeJob = null
        val activeId = _state.value.activeModelId
        _state.value = inspectExistingState(activeId).copy(
            statusMessage = "Download cancelled."
        )
    }

    fun deleteModel(modelId: String = _state.value.activeModelId) {
        cancelDownload()
        val spec = VoiceCatalog.modelById(modelId)
        File(modelsParent, spec.archiveName).delete()
        File(modelsParent, spec.extractedDirName).deleteRecursively()
        _state.value = inspectExistingState(_state.value.activeModelId)
    }

    /**
     * Finds leftover model directories/archives on disk that are no longer in the curated
     * catalog (for example old v0.19 or duplicate FP32 downloads) so users can reclaim space.
     */
    fun getUnusedModelEntries(): List<Pair<File, Long>> {
        val knownNames = buildSet {
            VoiceCatalog.downloadableModels.forEach {
                add(it.extractedDirName)
                add(it.archiveName)
            }
        }
        return modelsParent.listFiles().orEmpty()
            .filter { it.name !in knownNames }
            .map { file ->
                val bytes = if (file.isDirectory) {
                    file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
                } else {
                    file.length()
                }
                file to bytes
            }
            .filter { it.second > 0L }
    }

    fun deleteUnusedModelEntries(): Long {
        val entries = getUnusedModelEntries()
        var reclaimed = 0L
        entries.forEach { (file, bytes) ->
            val deleted = if (file.isDirectory) file.deleteRecursively() else file.delete()
            if (deleted) reclaimed += bytes
        }
        _state.value = inspectExistingState(_state.value.activeModelId)
        return reclaimed
    }

    private fun isModelComplete(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val files = dir.walkTopDown().filter { it.isFile }.toList()
        if (dir.name.contains("supertonic", ignoreCase = true)) {
            val hasVector = files.any { it.name.startsWith("vector_estimator") && it.name.endsWith(".onnx", true) && it.length() > 1_000_000L }
            val hasVocoder = files.any { it.name.startsWith("vocoder") && it.name.endsWith(".onnx", true) && it.length() > 1_000_000L }
            val hasMeta = files.any { it.name.equals("tts.json", true) } && files.any { it.name.equals("voice.bin", true) }
            return hasVector && hasVocoder && hasMeta
        }
        val hasOnnx = files.any { it.name.endsWith(".onnx", ignoreCase = true) && it.length() > 1_000_000L }
        val hasTokens = files.any { it.name.equals("tokens.txt", ignoreCase = true) }
        return hasOnnx && hasTokens
    }
}
