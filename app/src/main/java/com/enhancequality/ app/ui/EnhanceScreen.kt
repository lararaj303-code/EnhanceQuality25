package com.enhancequality.app.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.enhancequality.app.model.EnhancementUiState
import com.enhancequality.app.model.ExportFps
import com.enhancequality.app.model.ExportResolution
import com.enhancequality.app.model.ManualQualitySettings
import com.enhancequality.app.model.PreviewCompareMode
import com.enhancequality.app.model.VideoAnalysisReport
import com.enhancequality.app.viewmodel.EnhancementViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EnhanceScreen(
    viewModel: EnhancementViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onVideoSelected(uri)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "ENHANCE QUALITY 2.5",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${uiState.selectedModel.displayName} • ${uiState.activeBackendLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                VideoSelectionCard(
                    uiState = uiState,
                    onPickVideo = { videoPickerLauncher.launch("video/*") }
                )
            }

            item {
                PreviewComparisonCard(
                    uiState = uiState,
                    onModeSelected = { viewModel.setPreviewMode(it) },
                    onRefreshPreview = { viewModel.refreshPreview() }
                )
            }

            if (uiState.analysisReport != null || uiState.isAnalyzing) {
                item {
                    QualityAnalysisCard(
                        report = uiState.analysisReport,
                        isAnalyzing = uiState.isAnalyzing
                    )
                }
            }

            item {
                ManualControlsCard(
                    expanded = uiState.isManualPanelExpanded,
                    settings = uiState.manualSettings,
                    onToggleExpand = { viewModel.toggleManualPanel() },
                    onReset = { viewModel.resetManualSettings() },
                    onUpdate = { viewModel.updateManualSettings(it) }
                )
            }

            item {
                ExportConfigCard(
                    uiState = uiState,
                    onSelectResolution = { viewModel.setResolution(it) },
                    onSelectFps = { viewModel.setFps(it) },
                    onSelectCodec = { viewModel.setCodec(it) },
                    onExport = { viewModel.exportVideo() }
                )
            }

            if (uiState.compatibilityNotes.isNotEmpty()) {
                item {
                    CompatibilityCard(notes = uiState.compatibilityNotes)
                }
            }
        }
    }
}

@Composable
private fun VideoSelectionCard(
    uiState: EnhancementUiState,
    onPickVideo: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Vídeo de Entrada",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Button(
                    onClick = onPickVideo,
                    enabled = !uiState.isProcessing
                ) {
                    Text(if (uiState.selectedVideo == null) "Escolher vídeo" else "Trocar")
                }
            }

            val video = uiState.selectedVideo
            if (video != null) {
                Text(
                    text = video.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "Resolução: ${video.width}x${video.height} • FPS base: ${video.sourceFps.roundToInt()} • Duração: ${video.durationMs / 1000}s",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Selecione um vídeo da galeria ou armazenamento para analisar, pré-visualizar e exportar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewComparisonCard(
    uiState: EnhancementUiState,
    onModeSelected: (PreviewCompareMode) -> Unit,
    onRefreshPreview: () -> Unit
) {
    val context = LocalContext.current
    var afterBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(uiState.processedPreviewUri, uiState.manualSettings, uiState.selectedVideo) {
        val previewUri = uiState.processedPreviewUri
        if (previewUri == null) {
            afterBitmap = null
        } else {
            afterBitmap = withContext(Dispatchers.IO) {
                try {
                    val path = previewUri.path
                    if (path != null) {
                        val file = File(path)
                        if (file.exists()) {
                            BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                        } else null
                    } else {
                        context.contentResolver.openInputStream(previewUri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)?.asImageBitmap()
                        }
                    }
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Prévia Antes / Depois",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(
                    onClick = onRefreshPreview,
                    enabled = uiState.selectedVideo != null && !uiState.isProcessing
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Atualizar prévia")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.previewMode == PreviewCompareMode.BEFORE,
                    onClick = { onModeSelected(PreviewCompareMode.BEFORE) },
                    label = { Text("Antes") }
                )
                FilterChip(
                    selected = uiState.previewMode == PreviewCompareMode.SPLIT_50_50,
                    onClick = { onModeSelected(PreviewCompareMode.SPLIT_50_50) },
                    label = { Text("Dividido 50/50") }
                )
                FilterChip(
                    selected = uiState.previewMode == PreviewCompareMode.AFTER,
                    onClick = { onModeSelected(PreviewCompareMode.AFTER) },
                    label = { Text("Depois (IA)") }
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val bmp = afterBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = "Prévia processada",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    if (uiState.previewMode == PreviewCompareMode.SPLIT_50_50) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val midX = size.width * 0.5f
                            drawLine(
                                color = Color.White,
                                start = Offset(midX, 0f),
                                end = Offset(midX, size.height),
                                strokeWidth = 3f
                            )
                        }
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        val modeText = when (uiState.previewMode) {
                            PreviewCompareMode.BEFORE -> "Modo: Original / Base"
                            PreviewCompareMode.AFTER -> "Modo: Pós-processamento + IA"
                            PreviewCompareMode.SPLIT_50_50 -> "Modo: Comparação 50/50"
                        }
                        Text(
                            text = modeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                } else {
                    Text(
                        text = if (uiState.selectedVideo == null) {
                            "A prévia aparecerá após selecionar um vídeo"
                        } else {
                            "Gerando quadro de prévia..."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun QualityAnalysisCard(
    report: VideoAnalysisReport?,
    isAnalyzing: Boolean
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Analytics,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Análise Inteligente de Qualidade",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (isAnalyzing || report == null) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = "Examinando quadros para avaliar ruído, nitidez e compressão...",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = report.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                MetricRow("Qualidade geral estimada", report.overallQualityScore)
                MetricRow("Nitidez", report.sharpnessScore)
                MetricRow("Textura e bordas", report.textureAndEdgeScore)
                MetricRow("Ruído detectado", report.noiseLevel)
                MetricRow("Perda de detalhes", report.detailLoss)
                MetricRow("Nível de compressão", report.compressionLevel)
            }
        }
    }
}

@Composable
private fun MetricRow(label: String, value: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${value.roundToInt()}%",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        LinearProgressIndicator(
            progress = { (value / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
        )
    }
}

@Composable
private fun ManualControlsCard(
    expanded: Boolean,
    settings: ManualQualitySettings,
    onToggleExpand: () -> Unit,
    onReset: () -> Unit,
    onUpdate: ((ManualQualitySettings) -> ManualQualitySettings) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Controles Manuais de Qualidade",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row {
                    IconButton(onClick = onReset) {
                        Icon(Icons.Default.Refresh, contentDescription = "Redefinir ajustes")
                    }
                    IconButton(onClick = onToggleExpand) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) "Recolher" else "Expandir"
                        )
                    }
                }
            }

            if (expanded) {
                QualitySlider(
                    title = "Nitidez (Sharpening)",
                    value = settings.sharpening,
                    onValueChange = { v -> onUpdate { it.copy(sharpening = v) } }
                )
                QualitySlider(
                    title = "Recuperação de detalhes",
                    value = settings.detailRecovery,
                    onValueChange = { v -> onUpdate { it.copy(detailRecovery = v) } }
                )
                QualitySlider(
                    title = "Estrutura e contraste local",
                    value = settings.structure,
                    onValueChange = { v -> onUpdate { it.copy(structure = v) } }
                )
                QualitySlider(
                    title = "Redução de ruído",
                    value = settings.noiseReduction,
                    onValueChange = { v -> onUpdate { it.copy(noiseReduction = v) } }
                )
                QualitySlider(
                    title = "Realce de textura",
                    value = settings.textureEnhancement,
                    onValueChange = { v -> onUpdate { it.copy(textureEnhancement = v) } }
                )
                QualitySlider(
                    title = "Intensidade da IA (Real-ESRGAN)",
                    value = settings.aiEnhancementStrength,
                    onValueChange = { v -> onUpdate { it.copy(aiEnhancementStrength = v) } }
                )
                QualitySlider(
                    title = "Suavização de blocos (Deblocking)",
                    value = settings.deblocking,
                    onValueChange = { v -> onUpdate { it.copy(deblocking = v) } }
                )
                QualitySlider(
                    title = "Preservação de cor",
                    value = settings.colorPreservation,
                    onValueChange = { v -> onUpdate { it.copy(colorPreservation = v) } }
                )
            }
        }
    }
}

@Composable
private fun QualitySlider(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = title, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "${value.roundToInt()}%",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..100f
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExportConfigCard(
    uiState: EnhancementUiState,
    onSelectResolution: (ExportResolution) -> Unit,
    onSelectFps: (ExportFps) -> Unit,
    onSelectCodec: (com.enhancequality.app.model.VideoCodecOption) -> Unit,
    onExport: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.MovieFilter,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Configuração de Exportação",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Text(
                text = "Resolução de saída",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportResolution.entries.forEach { res ->
                    FilterChip(
                        selected = uiState.exportConfig.resolution == res,
                        onClick = { onSelectResolution(res) },
                        label = { Text(res.label) },
                        enabled = !uiState.isProcessing
                    )
                }
            }

            Text(
                text = "Taxa de quadros (FPS)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportFps.entries.forEach { fps ->
                    FilterChip(
                        selected = uiState.exportConfig.fps == fps,
                        onClick = { onSelectFps(fps) },
                        label = { Text(fps.label) },
                        enabled = !uiState.isProcessing
                    )
                }
            }

            Text(
                text = "Codec / Formato",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                uiState.supportedCodecs.forEach { codec ->
                    FilterChip(
                        selected = uiState.exportConfig.codec == codec,
                        onClick = { onSelectCodec(codec) },
                        label = { Text(codec.label) },
                        enabled = !uiState.isProcessing
                    )
                }
            }

            if (uiState.isProcessing) {
                LinearProgressIndicator(
                    progress = { uiState.progress },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = uiState.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (uiState.lastExportedPath != null) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )

            Button(
                onClick = onExport,
                enabled = uiState.selectedVideo != null && !uiState.isProcessing,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.SaveAlt, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (uiState.isProcessing) "Exportando..." else "Exportar Vídeo Melhorado")
            }

            if (uiState.lastExportedPath != null) {
                OutlinedButton(
                    onClick = onExport,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Exportar novamente com novos ajustes")
                }
            }
        }
    }
}

@Composable
private fun CompatibilityCard(notes: List<String>) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Compatibilidade e Desempenho",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            notes.forEach { note ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
