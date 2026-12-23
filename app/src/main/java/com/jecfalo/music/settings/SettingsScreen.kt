package com.jecfalo.music.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jecfalo.music.library.LibraryViewModel
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.DividerGray
import com.jecfalo.music.theme.MutedGray
import com.jecfalo.music.theme.SearchBarBg
import com.jecfalo.music.theme.TrueBlack
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: LibraryViewModel,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }

    var showEqualizer by remember { mutableStateOf(false) }
    var showLyricsManager by remember { mutableStateOf(false) }
    var activeLegalDialog by remember { mutableStateOf<Pair<String, String>?>(null) }

    BackHandler(enabled = showEqualizer) {
        showEqualizer = false
    }

    if (showEqualizer) {
        EqualizerScreen(onBack = { showEqualizer = false })
        return
    }

    BackHandler(enabled = showLyricsManager) {
        showLyricsManager = false
    }

    if (showLyricsManager) {
        LyricsManagerScreen(
            viewModel = viewModel,
            onBack = { showLyricsManager = false }
        )
        return
    }

    var isCrossfadeEnabled by remember { mutableStateOf(settingsManager.isCrossfadeEnabled) }
    var isCrossfadeAuto by remember { mutableStateOf(settingsManager.isCrossfadeAuto) }
    var crossfadeDuration by remember { mutableFloatStateOf(settingsManager.crossfadeDurationSeconds.toFloat()) }

    val minDurationSeconds by viewModel.minSongDurationSeconds.collectAsState()
    var minDurationSlider by remember(minDurationSeconds) { mutableFloatStateOf(minDurationSeconds.toFloat()) }

    var isLosslessAudioEnabled by remember { mutableStateOf(settingsManager.isLosslessAudioEnabled) }

    val isSyncing by viewModel.isSyncingLyrics.collectAsState()
    val syncProgress by viewModel.syncProgress.collectAsState()
    val syncTotal by viewModel.syncTotal.collectAsState()
    val syncStatusMessage by viewModel.syncStatusMessage.collectAsState()

    val isDownloadingCovers by viewModel.isDownloadingCovers.collectAsState()
    val coverProgress by viewModel.downloadProgress.collectAsState()
    val coverProcessed by viewModel.coverProcessed.collectAsState()
    val coverTotal by viewModel.coverTotal.collectAsState()

    val isDownloadingArtistImages by viewModel.isDownloadingArtistImages.collectAsState()
    val artistImageProgress by viewModel.artistImageProgress.collectAsState()
    val artistImageProcessed by viewModel.artistImageProcessed.collectAsState()
    val artistImageTotal by viewModel.artistImageTotal.collectAsState()

    val appVersionName = remember(context) {
        try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = TrueBlack,
        checkedTrackColor = AuraYellow,
        checkedBorderColor = AuraYellow,
        uncheckedThumbColor = Color(0xFFB0B0B0),
        uncheckedTrackColor = Color(0xFF2C2C2E),
        uncheckedBorderColor = Color(0xFF555558)
    )

    val sliderColors = SliderDefaults.colors(
        thumbColor = AuraYellow,
        activeTrackColor = AuraYellow,
        inactiveTrackColor = Color(0xFF3E4A6D)
    )

    Scaffold(
        containerColor = TrueBlack,
        contentWindowInsets = WindowInsets.statusBars,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Ajustes",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TrueBlack,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                ),
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Atrás"
                            )
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(TrueBlack)
                .padding(padding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            SectionHeader(text = "Reproducción")

            // Encadenamiento (Crossfade)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Encadenamiento (Crossfade)",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Funde suavemente el final de una canción con el principio de la siguiente.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                Switch(
                    checked = isCrossfadeEnabled,
                    onCheckedChange = {
                        isCrossfadeEnabled = it
                        settingsManager.isCrossfadeEnabled = it
                    },
                    colors = switchColors
                )
            }

            if (isCrossfadeEnabled) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 40.dp, top = 8.dp, bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SegmentedOptionButton(
                            label = "Manual",
                            selected = !isCrossfadeAuto,
                            onClick = {
                                isCrossfadeAuto = false
                                settingsManager.isCrossfadeAuto = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SegmentedOptionButton(
                            label = "Automático",
                            selected = isCrossfadeAuto,
                            onClick = {
                                isCrossfadeAuto = true
                                settingsManager.isCrossfadeAuto = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (isCrossfadeAuto) {
                        Text(
                            text = "El encadenamiento se ajusta automáticamente según la energía de la canción.",
                            color = MutedGray,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    } else {
                        Text(
                            text = "Duración: ${crossfadeDuration.roundToInt()}s",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                        Slider(
                            value = crossfadeDuration,
                            onValueChange = { crossfadeDuration = it },
                            onValueChangeFinished = {
                                settingsManager.crossfadeDurationSeconds = crossfadeDuration.roundToInt()
                            },
                            valueRange = 1f..12f,
                            steps = 10,
                            colors = sliderColors
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Ocultar canciones cortas
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.FilterAlt,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(top = 2.dp).size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ocultar canciones cortas",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Las canciones que duren menos de los segundos indicados no se mostrarán en la biblioteca.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Duración mínima: ${minDurationSlider.roundToInt()}s",
                        color = Color.White,
                        fontSize = 13.sp
                    )
                    Slider(
                        value = minDurationSlider,
                        onValueChange = { rawValue ->
                            val snapped = ((rawValue / 5f).roundToInt() * 5).coerceIn(0, 120)
                            minDurationSlider = snapped.toFloat()
                        },
                        onValueChangeFinished = {
                            viewModel.setMinSongDurationSeconds(minDurationSlider.roundToInt())
                        },
                        valueRange = 0f..120f,
                        steps = 23,
                        colors = sliderColors
                    )
                }
            }

            HorizontalDivider(color = DividerGray, modifier = Modifier.padding(vertical = 16.dp))

            SectionHeader(text = "Audio")

            // Audio Sin Pérdida (Alta Resolución)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.HighQuality,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Audio Sin Pérdida (Alta Resolución)",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Solicita la mayor tasa de kbps posible al sistema y habilita Audio Offload.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                Switch(
                    checked = isLosslessAudioEnabled,
                    onCheckedChange = {
                        isLosslessAudioEnabled = it
                        settingsManager.isLosslessAudioEnabled = it
                    },
                    colors = switchColors
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Ajustes de Ecualizador y Efectos
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showEqualizer = true }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Ajustes de Ecualizador y Efectos",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Configura el ecualizador, bass boost y virtualizador.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Abrir ecualizador",
                    tint = MutedGray
                )
            }

            HorizontalDivider(color = DividerGray, modifier = Modifier.padding(vertical = 16.dp))

            SectionHeader(text = "Letras")

            // Descarga Masiva de Letras (LRCLIB)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isSyncing) { viewModel.syncAllLyrics() }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.Sync,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(top = 2.dp).size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Descarga Masiva de Letras",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Busca y descarga las letras de todas las canciones de tu biblioteca.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Proveedor: LRCLIB (Código Abierto)",
                        color = MutedGray,
                        fontSize = 12.sp
                    )
                    if (isSyncing) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = syncStatusMessage.ifBlank { "Descargando: $syncProgress / $syncTotal" },
                            color = AuraYellow,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                        LinearProgressIndicator(
                            progress = { if (syncTotal > 0) syncProgress.toFloat() / syncTotal.toFloat() else 0f },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            color = AuraYellow,
                            trackColor = DividerGray
                        )
                    } else if (syncStatusMessage.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = syncStatusMessage,
                            color = AuraYellow.copy(alpha = 0.85f),
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Gestor y Editor de Letras
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showLyricsManager = true }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.EditNote,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Gestor y Editor de Letras",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Edita letras manualmente o sincronízalas.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Abrir gestor de letras",
                    tint = MutedGray
                )
            }

            HorizontalDivider(color = DividerGray, modifier = Modifier.padding(vertical = 16.dp))

            SectionHeader(text = "Carátulas e Imágenes")

            // Descargar Carátulas de Álbumes (iTunes Search API)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isDownloadingCovers) {
                        viewModel.downloadAllMissingCovers(context)
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.Image,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(top = 2.dp).size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Descargar Carátulas de Álbumes",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Busca las portadas faltantes y las guarda en el dispositivo.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Proveedor: iTunes Search API",
                        color = MutedGray,
                        fontSize = 12.sp
                    )
                    if (isDownloadingCovers) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Descargando: $coverProcessed / $coverTotal",
                            color = AuraYellow,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                        LinearProgressIndicator(
                            progress = { coverProgress },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            color = AuraYellow,
                            trackColor = DividerGray
                        )
                    }
                }
            }

            // Descargar Imágenes de Artistas (Deezer API)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isDownloadingArtistImages) {
                        viewModel.downloadAllMissingArtistImages(context)
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.PersonSearch,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(top = 2.dp).size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Descargar Imágenes de Artistas",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Busca y descarga las fotos de los artistas.",
                        color = MutedGray,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Proveedor: Deezer API",
                        color = MutedGray,
                        fontSize = 12.sp
                    )
                    if (isDownloadingArtistImages) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Descargando: $artistImageProcessed / $artistImageTotal",
                            color = AuraYellow,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                        LinearProgressIndicator(
                            progress = { artistImageProgress },
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            color = AuraYellow,
                            trackColor = DividerGray
                        )
                    }
                }
            }

            HorizontalDivider(color = DividerGray, modifier = Modifier.padding(vertical = 16.dp))

            SectionHeader(text = "Legal")

            LegalNavigationRow(
                icon = Icons.Filled.PrivacyTip,
                title = "Políticas de Privacidad",
                onClick = {
                    activeLegalDialog = "Políticas de Privacidad" to
                        "Aura funciona de forma local sobre tu biblioteca de música almacenada en el dispositivo. No recopilamos datos personales, historial de reproducción ni identificadores de usuario. Las únicas solicitudes de red se realizan cuando inicias descargas de letras, carátulas o fotos de artistas."
                }
            )
            LegalNavigationRow(
                icon = Icons.Filled.Security,
                title = "Políticas de Privacidad de Terceros",
                onClick = {
                    activeLegalDialog = "Políticas de Privacidad de Terceros" to
                        "Para enriquecer tu biblioteca se consultan APIs públicas externas enviando únicamente título, artista o álbum:\n\n• LRCLIB (lrclib.net): obtención de letras sincronizadas y planas.\n• iTunes Search API (itunes.apple.com): búsqueda de carátulas de álbumes.\n• Deezer API (api.deezer.com): obtención de fotografías de artistas."
                }
            )
            LegalNavigationRow(
                icon = Icons.Filled.Description,
                title = "Acuerdos de Usuario",
                onClick = {
                    activeLegalDialog = "Acuerdos de Usuario" to
                        "El usuario es responsable de los archivos de audio almacenados localmente en su dispositivo. Las letras y carátulas descargadas mediante proveedores públicos se almacenan únicamente para uso personal dentro de la aplicación."
                }
            )
            LegalNavigationRow(
                icon = Icons.Filled.Code,
                title = "Licencias de Código Abierto",
                onClick = {
                    activeLegalDialog = "Licencias de Código Abierto" to
                        "Esta aplicación utiliza bibliotecas de código abierto:\n\n• Jetpack Compose & Material 3 (Apache 2.0)\n• AndroidX Media3 / ExoPlayer (Apache 2.0)\n• Coil Image Loading (Apache 2.0)\n• JAudiotagger (LGPL)\n• Kotlin Coroutines (Apache 2.0)\n• LRCLIB API pública (MIT / Open Source)"
                }
            )
            LegalNavigationRow(
                icon = Icons.Filled.NewReleases,
                title = "Novedades de la versión",
                onClick = {
                    activeLegalDialog = "Novedades de la versión" to
                        "Versión $appVersionName\n\n• Nueva interfaz Aura con navegación inferior de 5 pestañas.\n• Reproductor inmersivo con fusión dinámica de colores desde la carátula.\n• Encadenamiento automático/manual, filtro de canciones cortas y Audio Offload sin pérdida.\n• Ecualizador de 5 bandas, Bass Boost y Virtualizador.\n• Gestor y editor de letras con LRCLIB, carátulas vía iTunes Search API y fotos de artistas vía Deezer API."
                }
            )

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Versión de la aplicación: $appVersionName",
                color = MutedGray,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp)
            )
        }
    }

    val dialogData = activeLegalDialog
    if (dialogData != null) {
        AlertDialog(
            onDismissRequest = { activeLegalDialog = null },
            containerColor = SearchBarBg,
            titleContentColor = Color.White,
            textContentColor = Color(0xFFD0D0D5),
            title = {
                Text(
                    text = dialogData.first,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp
                )
            },
            text = {
                Text(
                    text = dialogData.second,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { activeLegalDialog = null }) {
                    Text("Cerrar", color = AuraYellow, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        color = AuraYellow,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp, bottom = 10.dp)
    )
}

@Composable
private fun LegalNavigationRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            color = Color.White,
            fontSize = 16.sp,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = MutedGray
        )
    }
}

@Composable
private fun SegmentedOptionButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(if (selected) Color(0xFF4B4257) else TrueBlack)
            .then(
                if (selected) {
                    Modifier
                } else {
                    Modifier.border(BorderStroke(1.dp, Color(0xFF48484A)), shape)
                }
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else Color(0xFFD0D0D5),
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal
        )
    }
}
