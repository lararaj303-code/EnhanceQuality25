package com.enhancequality.app.analysis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.enhancequality.app.model.VideoAnalysisReport
import com.enhancequality.app.model.VideoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class VideoAnalyzer(private val context: Context) {

    suspend fun analyzeVideo(
        uri: Uri,
        metadata: VideoMetadata
    ): VideoAnalysisReport = withContext(Dispatchers.Default) {
        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Bitmap>()

        try {
            retriever.setDataSource(context, uri)
            val durationUs = max(metadata.durationMs * 1000L, 1_000_000L)
            val sampleFractions = listOf(0.15f, 0.50f, 0.82f)

            for (fraction in sampleFractions) {
                val timeUs = (durationUs * fraction).toLong()
                val rawFrame = retriever.getFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: retriever.getFrameAtTime(timeUs)

                if (rawFrame != null) {
                    val scaled = Bitmap.createScaledBitmap(rawFrame, 240, 135, true)
                    if (scaled !== rawFrame) {
                        rawFrame.recycle()
                    }
                    frames.add(scaled)
                }
            }
        } catch (_: Exception) {
            // Fallback caso o frame não possa ser extraído
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        if (frames.isEmpty()) {
            val resFactor = ((metadata.width * metadata.height).toFloat() / (1920f * 1080f))
                .coerceIn(0.25f, 1.2f)
            val estimatedSharpness = (resFactor * 55f).coerceIn(20f, 80f)
            return@withContext VideoAnalysisReport(
                noiseLevel = 35f,
                detailLoss = (100f - estimatedSharpness).coerceIn(20f, 80f),
                sharpnessScore = estimatedSharpness,
                compressionLevel = 40f,
                overallQualityScore = (estimatedSharpness * 0.7f + 20f).coerceIn(25f, 85f),
                textureAndEdgeScore = estimatedSharpness,
                summary = "Análise estimada por resolução (${metadata.width}x${metadata.height}) e taxa de quadros."
            )
        }

        var totalLaplacian = 0.0
        var totalNoise = 0.0
        var totalBlockiness = 0.0
        var count = 0

        for (bmp in frames) {
            val w = bmp.width
            val h = bmp.height
            val lum = FloatArray(w * h)

            for (y in 0 until h) {
                for (x in 0 until w) {
                    val px = bmp.getPixel(x, y)
                    lum[y * w + x] = 0.299f * Color.red(px) +
                        0.587f * Color.green(px) +
                        0.114f * Color.blue(px)
                }
            }

            // Nitidez via variação de segunda derivada (estilo Laplaciano simplificado)
            var frameLap = 0.0
            var frameNoise = 0.0
            var lapSamples = 0

            for (y in 1 until h - 1) {
                for (x in 1 until w - 1) {
                    val center = lum[y * w + x]
                    val lap = abs(
                        4f * center -
                            lum[(y - 1) * w + x] -
                            lum[(y + 1) * w + x] -
                            lum[y * w + (x - 1)] -
                            lum[y * w + (x + 1)]
                    )
                    frameLap += lap
                    lapSamples++

                    // Ruído local em áreas de baixo gradiente
                    val localDiff = (abs(center - lum[y * w + (x - 1)]) +
                        abs(center - lum[(y - 1) * w + x])) * 0.5f
                    if (localDiff < 12f) {
                        frameNoise += localDiff
                    }
                }
            }

            // Detecção de blocos de compressão (bordas de grade 8x8)
            var blockDiffSum = 0.0
            var nonBlockDiffSum = 0.0
            var blockPairs = 0
            var nonBlockPairs = 0

            for (y in 1 until h - 1) {
                for (x in 8 until w - 1) {
                    val diff = abs(lum[y * w + x] - lum[y * w + (x - 1)])
                    if (x % 8 == 0) {
                        blockDiffSum += diff
                        blockPairs++
                    } else {
                        nonBlockDiffSum += diff
                        nonBlockPairs++
                    }
                }
            }

            val avgLap = if (lapSamples > 0) frameLap / lapSamples else 0.0
            val avgNoise = if (lapSamples > 0) (frameNoise / lapSamples) * 5.0 else 0.0
            val avgBlock = if (blockPairs > 0) blockDiffSum / blockPairs else 0.0
            val avgNonBlock = if (nonBlockPairs > 0) nonBlockDiffSum / nonBlockPairs else 1.0
            val blockRatio = max(0.0, (avgBlock / max(avgNonBlock, 0.5)) - 0.85) * 90.0

            totalLaplacian += avgLap
            totalNoise += avgNoise
            totalBlockiness += blockRatio
            count++
            bmp.recycle()
        }

        val sharpness = ((totalLaplacian / max(count, 1)) * 2.4).coerceIn(5.0, 98.0).toFloat()
        val noise = (totalNoise / max(count, 1)).coerceIn(4.0, 95.0).toFloat()
        val compression = (totalBlockiness / max(count, 1)).coerceIn(5.0, 95.0).toFloat()
        val detailLoss = ((100f - sharpness) * 0.65f + compression * 0.35f).coerceIn(5f, 96f)
        val textureEdge = (sharpness * 0.75f + (100f - detailLoss) * 0.25f).coerceIn(5f, 98f)
        val overall = (
            sharpness * 0.40f +
                (100f - noise) * 0.25f +
                (100f - compression) * 0.20f +
                (100f - detailLoss) * 0.15f
            ).coerceIn(8f, 97f)

        val summary = buildString {
            append(
                when {
                    overall >= 75f -> "Qualidade base boa, com margem para refino de detalhes e bordas."
                    overall >= 45f -> "Qualidade intermediária com sinais de compressão ou suavização."
                    else -> "Perda visível de nitidez, texturas ou artefatos de compressão; ganho alto com IA."
                }
            )
            append(" (${metadata.width}x${metadata.height}, ${metadata.sourceFps.toInt()} FPS)")
        }

        VideoAnalysisReport(
            noiseLevel = noise,
            detailLoss = detailLoss,
            sharpnessScore = sharpness,
            compressionLevel = compression,
            overallQualityScore = overall,
            textureAndEdgeScore = textureEdge,
            summary = summary
        )
    }
}
