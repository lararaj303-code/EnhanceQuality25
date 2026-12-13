package com.enhancequality.app.processing

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.enhancequality.app.ai.RealEsrganEngine
import com.enhancequality.app.model.AiModelOption
import com.enhancequality.app.model.ExportConfig
import com.enhancequality.app.model.ManualQualitySettings
import com.enhancequality.app.model.VideoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

class VideoProcessorEngine(
    private val context: Context,
    private val aiEngine: RealEsrganEngine
) {

    suspend fun generatePreviewFrame(
        sourceUri: Uri,
        metadata: VideoMetadata,
        settings: ManualQualitySettings,
        modelOption: AiModelOption,
        timeFraction: Float = 0.25f
    ): Uri? = withContext(Dispatchers.Default) {
        val retriever = MediaMetadataRetriever()
        var rawFrame: Bitmap? = null
        try {
            retriever.setDataSource(context, sourceUri)
            val durationUs = max(metadata.durationMs * 1000L, 1_000_000L)
            val timeUs = (durationUs * timeFraction.coerceIn(0.05f, 0.9f)).toLong()
            rawFrame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(timeUs)
            if (rawFrame == null) return@withContext null

            val maxPreviewDim = 640
            val scale = min(
                maxPreviewDim.toFloat() / max(rawFrame.width, 1),
                maxPreviewDim.toFloat() / max(rawFrame.height, 1)
            ).coerceAtMost(1f)

            val smallInput = if (scale < 1f) {
                val w = max(64, (rawFrame.width * scale).toInt())
                val h = max(64, (rawFrame.height * scale).toInt())
                Bitmap.createScaledBitmap(rawFrame, w, h, true).also {
                    if (it !== rawFrame) rawFrame.recycle()
                }
            } else {
                rawFrame
            }

            val enhanced = aiEngine.enhanceBitmap(smallInput, settings, modelOption)
            if (enhanced !== smallInput) {
                smallInput.recycle()
            }

            val previewFile = File(context.cacheDir, "preview_enhanced.png")
            FileOutputStream(previewFile).use { out ->
                enhanced.compress(Bitmap.CompressFormat.PNG, 92, out)
            }
            enhanced.recycle()

            Uri.fromFile(previewFile)
        } catch (_: Exception) {
            rawFrame?.recycle()
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun exportEnhancedVideo(
        sourceUri: Uri,
        metadata: VideoMetadata,
        settings: ManualQualitySettings,
        exportConfig: ExportConfig,
        modelOption: AiModelOption,
        onProgress: (Float, String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        aiEngine.initialize(modelOption)

        val (outW, outH) = resolveTargetDimensions(metadata.width, metadata.height, exportConfig)
        val targetFps = exportConfig.fps.fps
        val mimeType = exportConfig.codec.mimeType

        val tempOutFile = File(context.cacheDir, "enhance_quality_25_temp.mp4")
        if (tempOutFile.exists()) {
            tempOutFile.delete()
        }

        val retriever = MediaMetadataRetriever()
        var muxer: MediaMuxer? = null
        var encoder: MediaCodec? = null

        try {
            retriever.setDataSource(context, sourceUri)
            val durationMs = max(metadata.durationMs, 1000L)
            val totalFrames = max(1, ((durationMs / 1000.0) * targetFps).toInt())
            val frameIntervalUs = 1_000_000L / targetFps

            val format = MediaFormat.createVideoFormat(mimeType, outW, outH).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible
                )
                setInteger(MediaFormat.KEY_BIT_RATE, estimateBitrate(outW, outH, targetFps))
                setInteger(MediaFormat.KEY_FRAME_RATE, targetFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            encoder = MediaCodec.createEncoderByType(mimeType).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            muxer = MediaMuxer(tempOutFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var videoTrackIndex = -1
            var muxerStarted = false

            val bufferInfo = MediaCodec.BufferInfo()
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)

            for (frameIndex in 0 until totalFrames) {
                val presentationTimeUs = frameIndex * frameIntervalUs
                val progress = (frameIndex.toFloat() / totalFrames.toFloat()) * 0.9f
                onProgress(
                    progress,
                    "Processando quadro ${frameIndex + 1} de $totalFrames (${outW}x${outH} @ ${targetFps} FPS)..."
                )

                val rawFrame = retriever.getFrameAtTime(
                    presentationTimeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST
                )

                val frameBitmap = if (rawFrame != null) {
                    val procInput = scaleDownForMobileAi(rawFrame, 320)
                    if (procInput !== rawFrame) rawFrame.recycle()
                    val enhanced = aiEngine.enhanceBitmap(procInput, settings, modelOption)
                    if (enhanced !== procInput) procInput.recycle()

                    val fitted = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(fitted)
                    canvas.drawBitmap(
                        enhanced,
                        null,
                        android.graphics.Rect(0, 0, outW, outH),
                        paint
                    )
                    if (enhanced !== fitted) enhanced.recycle()
                    fitted
                } else {
                    Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                }

                val nv12 = argbToNv12(frameBitmap, outW, outH)
                frameBitmap.recycle()

                val inputBufferIndex = encoder.dequeueInputBuffer(10_000L)
                if (inputBufferIndex >= 0) {
                    val inputBuffer: ByteBuffer? = encoder.getInputBuffer(inputBufferIndex)
                    if (inputBuffer != null) {
                        inputBuffer.clear()
                        val copyLen = min(nv12.size, inputBuffer.remaining())
                        inputBuffer.put(nv12, 0, copyLen)
                        encoder.queueInputBuffer(
                            inputBufferIndex,
                            0,
                            copyLen,
                            presentationTimeUs,
                            0
                        )
                    }
                }

                drainEncoder(
                    encoder = encoder,
                    muxer = muxer,
                    bufferInfo = bufferInfo,
                    endOfStream = false,
                    onTrackReady = { track ->
                        videoTrackIndex = track
                        muxer.start()
                        muxerStarted = true
                    },
                    getTrackIndex = { videoTrackIndex },
                    isMuxerStarted = { muxerStarted }
                )
            }

            val eosIndex = encoder.dequeueInputBuffer(10_000L)
            if (eosIndex >= 0) {
                encoder.queueInputBuffer(eosIndex, 0, 0, totalFrames * frameIntervalUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }

            drainEncoder(
                encoder = encoder,
                muxer = muxer,
                bufferInfo = bufferInfo,
                endOfStream = true,
                onTrackReady = { track ->
                    videoTrackIndex = track
                    muxer.start()
                    muxerStarted = true
                },
                getTrackIndex = { videoTrackIndex },
                isMuxerStarted = { muxerStarted }
            )

            onProgress(0.95f, "Salvando vídeo na galeria...")
            val savedPath = saveVideoToMediaStore(tempOutFile, metadata.displayName)
            onProgress(1f, "Exportação concluída com sucesso!")
            return@withContext savedPath
        } finally {
            try {
                encoder?.stop()
                encoder?.release()
            } catch (_: Exception) {
            }
            try {
                if (muxer != null) {
                    muxer.stop()
                    muxer.release()
                }
            } catch (_: Exception) {
            }
            try {
                retriever.release()
            } catch (_: Exception) {
            }
            if (tempOutFile.exists()) {
                tempOutFile.delete()
            }
        }
    }

    private fun drainEncoder(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        bufferInfo: MediaCodec.BufferInfo,
        endOfStream: Boolean,
        onTrackReady: (Int) -> Unit,
        getTrackIndex: () -> Int,
        isMuxerStarted: () -> Boolean
    ) {
        while (true) {
            val outIndex = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
            when {
                outIndex == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (isMuxerStarted()) {
                        throw IllegalStateException("Formato do encoder mudou após iniciar o muxer.")
                    }
                    val newFormat = encoder.outputFormat
                    val track = muxer.addTrack(newFormat)
                    onTrackReady(track)
                }
                outIndex >= 0 -> {
                    val encodedData = encoder.getOutputBuffer(outIndex)
                    if (encodedData != null && bufferInfo.size > 0 && isMuxerStarted()) {
                        encodedData.position(bufferInfo.offset)
                        encodedData.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(getTrackIndex(), encodedData, bufferInfo)
                    }
                    encoder.releaseOutputBuffer(outIndex, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break
                    }
                }
            }
        }
    }

    private fun scaleDownForMobileAi(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val w = max(64, (bitmap.width * ratio).toInt())
        val h = max(64, (bitmap.height * ratio).toInt())
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun resolveTargetDimensions(
        srcW: Int,
        srcH: Int,
        config: ExportConfig
    ): Pair<Int, Int> {
        val safeW = max(2, srcW)
        val safeH = max(2, srcH)
        val targetH = config.resolution.targetHeight ?: safeH
        val ratio = targetH.toFloat() / safeH.toFloat()
        val rawW = max(16, (safeW * ratio).toInt())
        val rawH = max(16, targetH)
        // Encoders de vídeo exigem dimensões pares (múltiplos de 2)
        val evenW = if (rawW % 2 == 0) rawW else rawW - 1
        val evenH = if (rawH % 2 == 0) rawH else rawH - 1
        return evenW to evenH
    }

    private fun estimateBitrate(width: Int, height: Int, fps: Int): Int {
        val pixelsPerSec = width.toLong() * height.toLong() * fps.toLong()
        val bps = (pixelsPerSec * 0.14).toLong().coerceIn(1_500_000L, 45_000_000L)
        return bps.toInt()
    }

    private fun argbToNv12(bitmap: Bitmap, width: Int, height: Int): ByteArray {
        val argb = IntArray(width * height)
        bitmap.getPixels(argb, 0, width, 0, 0, width, height)

        val ySize = width * height
        val uvSize = (width * height) / 2
        val out = ByteArray(ySize + uvSize)

        var uvIndex = ySize
        for (j in 0 until height) {
            for (i in 0 until width) {
                val px = argb[j * width + i]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF

                val y = ((66 * r + 129 * g + 25 * b + 128) shr 8) + 16
                out[j * width + i] = y.coerceIn(0, 255).toByte()

                if (j % 2 == 0 && i % 2 == 0) {
                    val u = ((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128
                    val v = ((112 * r - 94 * g - 18 * b + 128) shr 8) + 128
                    if (uvIndex + 1 < out.size) {
                        out[uvIndex++] = u.coerceIn(0, 255).toByte()
                        out[uvIndex++] = v.coerceIn(0, 255).toByte()
                    }
                }
            }
        }
        return out
    }

    private fun saveVideoToMediaStore(sourceFile: File, originalName: String): String {
        val baseName = originalName.substringBeforeLast(".").ifBlank { "video" }
        val fileName = "ENHANCE_25_${baseName}_${System.currentTimeMillis()}.mp4"

        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/EnhanceQuality25")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("Não foi possível criar entrada no MediaStore.")

        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Falha ao abrir saída para o vídeo exportado.")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            return "${Environment.DIRECTORY_MOVIES}/EnhanceQuality25/$fileName"
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    fun copySampleFromUriIfNeeded(uri: Uri): Uri {
        return try {
            val mime = context.contentResolver.getType(uri)
            if (mime != null) uri else uri
        } catch (_: Exception) {
            uri
        }
    }
}
