package com.enhancequality.app.media

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import com.enhancequality.app.model.VideoCodecOption
import com.enhancequality.app.model.VideoMetadata

class MediaCapabilityChecker(private val context: Context) {

    fun detectSupportedEncoders(): List<VideoCodecOption> {
        val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val supported = mutableSetOf<VideoCodecOption>()

        for (info in codecList.codecInfos) {
            if (!info.isEncoder) continue
            for (type in info.supportedTypes) {
                when (type.lowercase()) {
                    MediaFormat.MIMETYPE_VIDEO_AVC -> supported.add(VideoCodecOption.H264)
                    MediaFormat.MIMETYPE_VIDEO_HEVC -> {
                        val caps = info.getCapabilitiesForType(type)
                        val maxRes = caps.videoCapabilities?.supportedHeights?.upper ?: 0
                        if (maxRes >= 720) {
                            supported.add(VideoCodecOption.H265)
                        }
                    }
                }
            }
        }

        if (supported.isEmpty()) {
            supported.add(VideoCodecOption.H264)
        }
        return supported.toList()
    }

    fun readVideoMetadata(uri: Uri): VideoMetadata {
        var displayName = "video_selecionado.mp4"
        var sizeBytes = 0L

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    displayName = cursor.getString(nameIndex)
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    sizeBytes = cursor.getLong(sizeIndex)
                }
            }
        }

        var width = 1280
        var height = 720
        var durationMs = 0L
        var sourceFps = 30f

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    if (format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationMs = format.getLong(MediaFormat.KEY_DURATION) / 1000L
                    }
                    if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        sourceFps = format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                    }
                    break
                }
            }
        } catch (_: Exception) {
            // Mantém valores seguros caso algum metadado esteja ausente
        } finally {
            extractor.release()
        }

        return VideoMetadata(
            uri = uri,
            displayName = displayName,
            width = width,
            height = height,
            durationMs = durationMs,
            sourceFps = sourceFps.coerceIn(15f, 120f),
            sizeBytes = sizeBytes
        )
    }
}
