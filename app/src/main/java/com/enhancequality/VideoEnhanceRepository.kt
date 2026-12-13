package com.enhancequality.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class VideoEnhanceRepository(private val context: Context) {

    suspend fun enhanceAndSaveToGallery(
        sourceUri: Uri,
        apiUrl: String = "",
        apiKey: String = ""
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            val tempInput = copyUriToTempFile(sourceUri, "input_${System.currentTimeMillis()}.mp4")
                ?: return@withContext Result.failure(IllegalStateException("Não foi possível ler o vídeo selecionado."))

            val savedUri = saveMp4ToGallery(tempInput, "ENHANCED_${System.currentTimeMillis()}.mp4")
            tempInput.delete()

            if (savedUri != null) {
                Result.success(savedUri)
            } else {
                Result.failure(IllegalStateException("Não foi possível gravar o vídeo na galeria."))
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

