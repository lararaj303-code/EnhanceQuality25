package com.enhancequality.app.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.enhancequality.app.ai.RealEsrganEngine
import com.enhancequality.app.analysis.VideoAnalyzer
import com.enhancequality.app.media.MediaCapabilityChecker
import com.enhancequality.app.model.AiModelOption
import com.enhancequality.app.model.EnhancementUiState
import com.enhancequality.app.model.ExportConfig
import com.enhancequality.app.model.ExportFps
import com.enhancequality.app.model.ExportResolution
import com.enhancequality.app.model.ManualQualitySettings
import com.enhancequality.app.model.PreviewCompareMode
import com.enhancequality.app.model.VideoCodecOption
import com.enhancequality.app.processing.VideoProcessorEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class EnhancementViewModel(application: Application) : AndroidViewModel(application) {

    private val capabilityChecker = MediaCapabilityChecker(application)
    private val videoAnalyzer = VideoAnalyzer(application)
    private val aiEngine = RealEsrganEngine(application)
    private val processorEngine = VideoProcessorEngine(application, aiEngine)

    private val _uiState = MutableStateFlow(EnhancementUiState())
    val uiState: StateFlow<EnhancementUiState> = _uiState.asStateFlow()

    private var previewJob: Job? = null

    init {
        viewModelScope.launch {
            val codecs = capabilityChecker.detectSupportedEncoders()
            val (backend, tileSize) = aiEngine.initialize(AiModelOption.REAL_ESRGAN_X4_PLUS)
            val notes = buildCompatibilityNotes(codecs, backend, tileSize)
            val defaultCodec = if (codecs.contains(VideoCodecOption.H264)) {
                VideoCodecOption.H264
            } else {
                codecs.first()
            }

            _uiState.update {
                it.copy(
                    supportedCodecs = codecs,
                    exportConfig = it.exportConfig.copy(codec = defaultCodec),
                    activeBackendLabel = backend,
                    activeTileSize = tileSize,
                    compatibilityNotes = notes,
                    statusMessage = "Pronto para selecionar vídeo"
                )
            }
        }
    }

    private fun buildCompatibilityNotes(
        codecs: List<VideoCodecOption>,
        backend: String,
        tileSize: Int
    ): List<String> {
        val list = mutableListOf<String>()
        list.add(backend)
        list.add("Bloco de processamento (Tile): ${tileSize}px (seguro para memória)")
        val codecLabels = codecs.joinToString(", ") { it.label }
        list.add("Codecs suportados no aparelho: $codecLabels")
        return list
    }

    fun onVideoSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAnalyzing = true,
                    processedPreviewUri = null,
                    lastExportedPath = null,
                    statusMessage = "Lendo informações do vídeo..."
                )
            }

            val metadata = capabilityChecker.readVideoMetadata(uri)
            _uiState.update {
                it.copy(
                    selectedVideo = metadata,
                    statusMessage = "Analisando qualidade, ruído e compressão..."
                )
            }

            val report = videoAnalyzer.analyzeVideo(uri, metadata)
            _uiState.update {
                it.copy(
                    isAnalyzing = false,
                    analysisReport = report,
                    statusMessage = "Análise concluída. Ajuste os parâmetros ou exporte."
                )
            }

            refreshPreview()
        }
    }

    fun toggleManualPanel() {
        _uiState.update { it.copy(isManualPanelExpanded = !it.isManualPanelExpanded) }
    }

    fun updateManualSettings(transform: (ManualQualitySettings) -> ManualQualitySettings) {
        _uiState.update {
            it.copy(manualSettings = transform(it.manualSettings))
        }
        schedulePreviewRefresh()
    }

    fun resetManualSettings() {
        _uiState.update {
            it.copy(
                manualSettings = ManualQualitySettings(),
                statusMessage = "Controles manuais redefinidos para o padrão"
            )
        }
        schedulePreviewRefresh()
    }

    fun setPreviewMode(mode: PreviewCompareMode) {
        _uiState.update { it.copy(previewMode = mode) }
    }

    fun updateExportConfig(transform: (ExportConfig) -> ExportConfig) {
        _uiState.update {
            it.copy(exportConfig = transform(it.exportConfig))
        }
    }

    fun setResolution(resolution: ExportResolution) {
        updateExportConfig { it.copy(resolution = resolution) }
    }

    fun setFps(fps: ExportFps) {
        updateExportConfig { it.copy(fps = fps) }
    }

    fun setCodec(codec: VideoCodecOption) {
        updateExportConfig { it.copy(codec = codec) }
    }

    fun refreshPreview() {
        val current = _uiState.value
        val video = current.selectedVideo ?: return
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            val previewUri = processorEngine.generatePreviewFrame(
                sourceUri = video.uri,
                metadata = video,
                settings = current.manualSettings,
                modelOption = current.selectedModel
            )
            if (previewUri != null) {
                _uiState.update { it.copy(processedPreviewUri = previewUri) }
            }
        }
    }

    private fun schedulePreviewRefresh() {
        if (_uiState.value.selectedVideo == null) return
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            kotlinx.coroutines.delay(250L)
            refreshPreview()
        }
    }

    fun exportVideo() {
        val current = _uiState.value
        val video = current.selectedVideo
        if (video == null) {
            _uiState.update { it.copy(statusMessage = "Selecione um vídeo antes de exportar.") }
            return
        }
        if (current.isProcessing) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessing = true,
                    progress = 0.02f,
                    lastExportedPath = null,
                    statusMessage = "Iniciando processamento do vídeo..."
                )
            }

            try {
                val savedPath = processorEngine.exportEnhancedVideo(
                    sourceUri = video.uri,
                    metadata = video,
                    settings = current.manualSettings,
                    exportConfig = current.exportConfig,
                    modelOption = current.selectedModel,
                    onProgress = { prog, msg ->
                        _uiState.update {
                            it.copy(
                                progress = prog.coerceIn(0f, 1f),
                                statusMessage = msg
                            )
                        }
                    }
                )
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        progress = 1f,
                        lastExportedPath = savedPath,
                        statusMessage = "Salvo em: $savedPath"
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        progress = 0f,
                        statusMessage = "Falha na exportação: ${e.message ?: "erro inesperado"}"
                    )
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        aiEngine.close()
    }
}
