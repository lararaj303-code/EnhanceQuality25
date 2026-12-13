package com.enhancequality.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class VideoEnhanceRepository(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun enhanceAndSaveToGallery(
        sourceUri: Uri,
        apiUrl: String = "https://api.exemplo.com/enhance",
        apiKey: String = "SUA_CHAVE_API"
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val tempInput = copyUriToTempFile(sourceUri, "input_video.mp4")
                ?: return@withContext Result.failure(IllegalStateException("Não foi possível ler o vídeo selecionado."))

            val requestBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "video",
                    tempInput.name,
                    tempInput.asRequestBody("video/mp4".toMediaTypeOrNull())
                )
                .build()

            val request = Request.Builder()
                .url(apiUrl)
                .addHeader("Authorization", "Bearer $apiKey")
                .post(requestBody)
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    tempInput.delete()
                    return@withContext Result.failure(
                        IllegalStateException("Falha na API: código ${response.code}")
                    )
                }

                val responseBody = response.body
                    ?: return@withContext Result.failure(IllegalStateException("Resposta vazia da API."))

                val tempOutput = File(context.cacheDir, "enhanced_${System.currentTimeMillis()}.mp4")
                FileOutputStream(tempOutput).use { out ->
                    responseBody.byteStream().copyTo(out)
                }

                val savedUri = saveMp4ToGallery(tempOutput, "ENHANCED_${System.currentTimeMillis()}.mp4")
                tempInput.delete()
                tempOutput.delete()

                if (savedUri != null) {
                    Result.success(savedUri)
                } else {
                    Result.failure(IllegalStateException("Não foi possível gravar o vídeo na galeria."))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun copyUriToTempFile(uri: Uri, fileName: String): File? {
        val inputStream = context.contentResolver.openInputStream(uri) ?: return null
        val outFile = File(context.cacheDir, fileName)
        inputStream.use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output)
            }
        }
        return outFile
    }

    private fun saveMp4ToGallery(sourceFile: File, displayName: String): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/EnhanceQuality25")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }

        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val itemUri = resolver.insert(collection, values) ?: return null

        return try {
            resolver.openOutputStream(itemUri)?.use { outputStream ->
                sourceFile.inputStream().use { inputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            itemUri
        } catch (e: Exception) {
            resolver.delete(itemUri, null, null)
            null
        }
    }
}
