package com.enhancequality.app.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.enhancequality.app.model.AiModelOption
import com.enhancequality.app.model.ManualQualitySettings
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class RealEsrganEngine(private val context: Context) {

    private var ortEnv: OrtEnvironment? = null
    private var session: OrtSession? = null
    private var loadedModel: AiModelOption? = null
    private var activeBackend: String = "Backend: CPU (Multi-Thread)"
    private var activeTileSize: Int = 192

    fun initialize(modelOption: AiModelOption = AiModelOption.REAL_ESRGAN_X4_PLUS): Pair<String, Int> {
        if (session != null && loadedModel == modelOption) {
            return activeBackend to activeTileSize
        }

        close()

        val env = OrtEnvironment.getEnvironment()
        ortEnv = env
        loadedModel = modelOption

        // Ajuste conservador de tile para aparelhos móveis de entrada e memória controlada
        activeTileSize = 192

        val sessionOptions = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(2)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
        }

        val assetPath = modelOption.assetFileName
        val modelBytes = try {
            context.assets.open(assetPath).use { it.readBytes() }
        } catch (_: Exception) {
            null
        }

        if (modelBytes != null && modelBytes.isNotEmpty()) {
            try {
                session = env.createSession(modelBytes, sessionOptions)
                activeBackend = "ONNX Runtime • CPU (2 threads)"
            } catch (_: Exception) {
                session = null
                activeBackend = "Refino Local + Fallback CPU"
            }
        } else {
            session = null
            activeBackend = "Refino Local (Adicione .onnx em assets/models)"
        }

        return activeBackend to activeTileSize
    }

    fun enhanceBitmap(
        source: Bitmap,
        settings: ManualQualitySettings,
        modelOption: AiModelOption = AiModelOption.REAL_ESRGAN_X4_PLUS
    ): Bitmap {
        initialize(modelOption)

        val currentSession = session
        if (currentSession != null) {
            val onnxResult = runOnnxTiled(currentSession, source, modelOption.scaleFactor)
            if (onnxResult != null) {
                return applyManualPostProcessing(onnxResult, settings)
            }
        }

        return applyManualPostProcessing(source.copy(Bitmap.Config.ARGB_8888, true), settings)
    }

    private fun runOnnxTiled(
        ortSession: OrtSession,
        source: Bitmap,
        scaleFactor: Int
    ): Bitmap? {
        val env = ortEnv ?: return null
        val inputName = ortSession.inputNames.firstOrNull() ?: return null

        val srcW = source.width
        val srcH = source.height
        val tile = activeTileSize
        val outW = srcW * scaleFactor
        val outH = srcH * scaleFactor

        // Proteção contra estouro de memória em resoluções muito altas no celular
        if (outW > 4096 || outH > 4096) {
            return null
        }

        return try {
            val outputBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            var y = 0
            while (y < srcH) {
                val tileH = min(tile, srcH - y)
                var x = 0
                while (x < srcW) {
                    val tileW = min(tile, srcW - x)
                    val tileBmp = Bitmap.createBitmap(source, x, y, tileW, tileH)
                    val tensorData = bitmapToNchwFloatBuffer(tileBmp, tileW, tileH)
                    if (tileBmp !== source) {
                        tileBmp.recycle()
                    }

                    val shape = longArrayOf(1L, 3L, tileH.toLong(), tileW.toLong())
                    OnnxTensor.createTensor(env, tensorData, shape).use { inputTensor ->
                        ortSession.run(mapOf(inputName to inputTensor)).use { results ->
                            val outTensor = results.firstOrNull()?.value as? Array<*>
                            if (outTensor != null) {
                                writeModelOutputToBitmap(
                                    outTensor = outTensor,
                                    target = outputBitmap,
                                    destX = x * scaleFactor,
                                    destY = y * scaleFactor,
                                    outW = tileW * scaleFactor,
                                    outH = tileH * scaleFactor
                                )
                            }
                        }
                    }
                    x += tileW
                }
                y += tileH
            }
            outputBitmap
        } catch (_: Exception) {
            null
        }
    }

    private fun bitmapToNchwFloatBuffer(bitmap: Bitmap, w: Int, h: Int): FloatBuffer {
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val planeSize = w * h
        val buffer = FloatBuffer.allocate(3 * planeSize)

        for (i in 0 until planeSize) {
            val px = pixels[i]
            buffer.put(i, Color.red(px) / 255f)
            buffer.put(planeSize + i, Color.green(px) / 255f)
            buffer.put(2 * planeSize + i, Color.blue(px) / 255f)
        }
        buffer.rewind()
        return buffer
    }

    @Suppress("UNCHECKED_CAST")
    private fun writeModelOutputToBitmap(
        outTensor: Array<*>,
        target: Bitmap,
        destX: Int,
        destY: Int,
        outW: Int,
        outH: Int
    ) {
        val batch0 = outTensor[0] as? Array<Array<FloatArray>> ?: return
        val channels = batch0.size
        if (channels < 3) return

        val maxH = min(outH, min(batch0[0].size, target.height - destY))
        if (maxH <= 0) return
        val maxW = min(outW, min(batch0[0][0].size, target.width - destX))
        if (maxW <= 0) return

        val rowPixels = IntArray(maxW)
        for (y in 0 until maxH) {
            for (x in 0 until maxW) {
                val r = ((batch0[0][y][x]).coerceIn(0f, 1f) * 255f).toInt()
                val g = ((batch0[1][y][x]).coerceIn(0f, 1f) * 255f).toInt()
                val b = ((batch0[2][y][x]).coerceIn(0f, 1f) * 255f).toInt()
                rowPixels[x] = Color.rgb(r, g, b)
            }
            target.setPixels(rowPixels, 0, maxW, destX, destY + y, maxW, 1)
        }
    }

    private fun applyManualPostProcessing(
        input: Bitmap,
        settings: ManualQualitySettings
    ): Bitmap {
        val w = input.width
        val h = input.height
        val mutable = if (input.isMutable) input else input.copy(Bitmap.Config.ARGB_8888, true)

        val sharpFactor = (settings.sharpening / 100f) * 1.4f
        val detailFactor = (settings.detailRecovery / 100f) * 0.9f
        val structureFactor = (settings.structure / 100f) * 0.6f
        val noiseFactor = (settings.noiseReduction / 100f) * 0.8f
        val textureFactor = (settings.textureEnhancement / 100f) * 0.7f
        val aiStrength = (settings.aiEnhancementStrength / 100f) * 0.7f
        val deblockFactor = (settings.deblocking / 100f) * 0.5f

        if (sharpFactor < 0.02f &&
            detailFactor < 0.02f &&
            structureFactor < 0.02f &&
            noiseFactor < 0.02f &&
            textureFactor < 0.02f &&
            deblockFactor < 0.02f
        ) {
            return mutable
        }

        val srcPixels = IntArray(w * h)
        val dstPixels = IntArray(w * h)
        mutable.getPixels(srcPixels, 0, w, 0, 0, w, h)

        val totalDetailBoost = (sharpFactor + detailFactor * 0.8f + textureFactor * 0.6f + aiStrength * 0.4f)
            .coerceIn(0f, 2.2f)
        val contrastScale = 1f + (structureFactor * 0.25f)

        for (y in 0 until h) {
            val yUp = max(0, y - 1)
            val yDn = min(h - 1, y + 1)
            for (x in 0 until w) {
                val xLf = max(0, x - 1)
                val xRt = min(w - 1, x + 1)

                val c = srcPixels[y * w + x]
                val l = srcPixels[y * w + xLf]
                val r = srcPixels[y * w + xRt]
                val u = srcPixels[yUp * w + x]
                val d = srcPixels[yDn * w + x]

                val cR = Color.red(c).toFloat()
                val cG = Color.green(c).toFloat()
                val cB = Color.blue(c).toFloat()

                val avgR = (Color.red(l) + Color.red(r) + Color.red(u) + Color.red(d)) * 0.25f
                val avgG = (Color.green(l) + Color.green(r) + Color.green(u) + Color.green(d)) * 0.25f
                val avgB = (Color.blue(l) + Color.blue(r) + Color.blue(u) + Color.blue(d)) * 0.25f

                val diffR = cR - avgR
                val diffG = cG - avgG
                val diffB = cB - avgB

                // Evita amplificar ruído suave quando noiseReduction está alto
                val gate = if (noiseFactor > 0.1f) {
                    val mag = (abs(diffR) + abs(diffG) + abs(diffB)) / 3f
                    ((mag - noiseFactor * 8f) / 14f).coerceIn(0f, 1f)
                } else {
                    1f
                }

                val smoothR = cR * (1f - noiseFactor * 0.45f) + avgR * (noiseFactor * 0.45f)
                val smoothG = cG * (1f - noiseFactor * 0.45f) + avgG * (noiseFactor * 0.45f)
                val smoothB = cB * (1f - noiseFactor * 0.45f) + avgB * (noiseFactor * 0.45f)

                val outR = (((smoothR - 128f) * contrastScale) + 128f + diffR * totalDetailBoost * gate)
                    .coerceIn(0f, 255f).toInt()
                val outG = (((smoothG - 128f) * contrastScale) + 128f + diffG * totalDetailBoost * gate)
                    .coerceIn(0f, 255f).toInt()
                val outB = (((smoothB - 128f) * contrastScale) + 128f + diffB * totalDetailBoost * gate)
                    .coerceIn(0f, 255f).toInt()

                dstPixels[y * w + x] = Color.rgb(outR, outG, outB)
            }
        }

        mutable.setPixels(dstPixels, 0, w, 0, 0, w, h)
        return mutable
    }

    fun close() {
        try {
            session?.close()
        } catch (_: Exception) {
        }
        session = null
        loadedModel = null
    }
}
