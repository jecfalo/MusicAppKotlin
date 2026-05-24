package com.jecfalo.music.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.foundation.verticalScroll

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import com.jecfalo.music.library.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }
    
    var isCrossfadeEnabled by remember { mutableStateOf(settingsManager.isCrossfadeEnabled) }
    var crossfadeDuration by remember { mutableFloatStateOf(settingsManager.crossfadeDurationSeconds.toFloat()) }

    val isSyncing by viewModel.isSyncingLyrics.collectAsState()
    val syncProgress by viewModel.syncProgress.collectAsState()
    val syncTotal by viewModel.syncTotal.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Ajustes") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Atrás")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
        ) {
            Text(
                text = "Reproducción",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Encadenamiento (Crossfade)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Funde suavemente el final de una canción con el principio de la siguiente.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isCrossfadeEnabled,
                    onCheckedChange = {
                        isCrossfadeEnabled = it
                        settingsManager.isCrossfadeEnabled = it
                    }
                )
            }

            if (isCrossfadeEnabled) {
                Spacer(modifier = Modifier.height(16.dp))
                Text("Duración: ${crossfadeDuration.roundToInt()}s")
                Slider(
                    value = crossfadeDuration,
                    onValueChange = { crossfadeDuration = it },
                    onValueChangeFinished = {
                        settingsManager.crossfadeDurationSeconds = crossfadeDuration.roundToInt()
                    },
                    valueRange = 1f..12f,
                    steps = 10
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 24.dp))

            Text(
                text = "Letras",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                Text("Descarga Masiva", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Busca y descarga las letras de todas las canciones de tu biblioteca para tenerlas disponibles sin conexión.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                
                if (isSyncing) {
                    Text("Descargando: $syncProgress / $syncTotal", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    LinearProgressIndicator(
                        progress = { if (syncTotal > 0) syncProgress.toFloat() / syncTotal.toFloat() else 0f },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                } else {
                    Button(
                        onClick = { viewModel.syncAllLyrics() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Sincronizar Letras Ahora")
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 24.dp))

            Text(
                text = "Carátulas e Imágenes",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                Text("Incrustar Carátulas de Álbumes", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Busca las portadas faltantes y las incrusta directamente en el archivo FLAC.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                
                val isDownloadingCovers by viewModel.isDownloadingCovers.collectAsState()
                val coverProgress by viewModel.downloadProgress.collectAsState()

                if (isDownloadingCovers) {
                    Text("Descargando...", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    LinearProgressIndicator(
                        progress = { coverProgress },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                } else {
                    Button(
                        onClick = { 
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
                                try {
                                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                    intent.data = Uri.parse("package:${context.packageName}")
                                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(intent)
                                } catch (e: Exception) {
                                    try {
                                        val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        context.startActivity(intent)
                                    } catch (e2: Exception) {
                                        // Último recurso
                                    }
                                }
                            } else {
                                viewModel.downloadAllMissingCovers(context) 
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Descargar e Incrustar Carátulas Ahora")
                    }
                }
            }
        }
    }
}
