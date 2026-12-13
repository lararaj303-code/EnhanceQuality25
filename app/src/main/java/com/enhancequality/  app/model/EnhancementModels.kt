package com.enhancequality.app.model

import android.net.Uri

enum class AiModelOption(
    val displayName: String,
    val assetFileName: String,
    val scaleFactor: Int,
    val description: String
) {
    REAL_ESRGAN_X4_PLUS(
        displayName = "Real-ESRGAN x4plus",
        assetFileName = "models/realesrgan_x4plus.onnx",
        scaleFactor = 4,
        description = "Reconstrução neural 4x de detalhes, texturas e vídeos comprimidos"
    )
}

enum class ExportResolution(val label: String, val targetHeight: Int?) {
    ORIGINAL("Original", null),
    RES_720P("720p", 720),
    RES_1080P("1080p", 1080),
    RES_1440P("1440p", 1440),
    RES_2160P("2160p (4K)", 2160)
}

enum class ExportFps(val label: String, val fps: Int) {
    FPS_24("24 FPS", 24),
    FPS_30("30 FPS", 30),
    FPS_60("60 FPS", 60),
    FPS_90("90 FPS", 90)
}

enum class VideoCodecOption(val mimeType: String, val label: String) {
    H264("video/avc", "MP4 - H.264"),
    H265("video/hevc", "MP4 - H.265 (HEVC)")
}

enum class PreviewCompareMode {
    BEFORE,
    AFTER,
    SPLIT_50_50
}

data class ManualQualitySettings(
    val sharpening: Float = 25f,
    val detailRecovery: Float = 55f,
    val structure: Float = 45f,
    val noiseReduction: Float = 30f,
    val textureEnhancement: Float = 50f,
    val aiEnhancementStrength: Float = 75f,
    val deblocking: Float = 35f,
    val colorPreservation: Float = 90f
)

data class VideoAnalysisReport(
    val noiseLevel: Float = 0f,
    val detailLoss: Float = 0f,
    val sharpnessScore: Float = 0f,
    val compressionLevel: Float = 0f,
    val overallQualityScore: Float = 0f,
    val textureAndEdgeScore: Float = 0f,
    val summary: String = "Aguardando análise de vídeo"
)

data class ExportConfig(
    val resolution: ExportResolution = ExportResolution.RES_1080P,
    val fps: ExportFps = ExportFps.FPS_30,
    val codec: VideoCodecOption = VideoCodecOption.H264
)

data class VideoMetadata(
    val uri: Uri,
    val displayName: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val sourceFps: Float,
    val sizeBytes: Long
)

data class EnhancementUiState(
    val selectedVideo: VideoMetadata? = null,
    val processedPreviewUri: Uri? = null,
    val selectedModel: AiModelOption = AiModelOption.REAL_ESRGAN_X4_PLUS,
    val activeBackendLabel: String = "Backend: Aguardando inicialização",
    val activeTileSize: Int = 256,
    val isManualPanelExpanded: Boolean = true,
    val manualSettings: ManualQualitySettings = ManualQualitySettings(),
    val analysisReport: VideoAnalysisReport? = null,
    val previewMode: PreviewCompareMode = PreviewCompareMode.SPLIT_50_50,
    val exportConfig: ExportConfig = ExportConfig(),
    val supportedCodecs: List<VideoCodecOption> = listOf(VideoCodecOption.H264),
    val compatibilityNotes: List<String> = emptyList(),
    val isAnalyzing: Boolean = false,
    val isProcessing: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String = "Pronto para importar vídeo",
    val lastExportedPath: String? = null
)
