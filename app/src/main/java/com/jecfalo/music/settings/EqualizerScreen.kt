package com.jecfalo.music.settings

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jecfalo.music.theme.AuraYellow
import com.jecfalo.music.theme.DividerGray
import com.jecfalo.music.theme.MutedGray
import com.jecfalo.music.theme.SearchBarBg
import com.jecfalo.music.theme.TrueBlack
import kotlin.math.roundToInt

private val EqBandLabels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

private val EqPresets: List<Pair<String, List<Int>>> = listOf(
    "Plano" to listOf(0, 0, 0, 0, 0),
    "Rock" to listOf(5, 3, -1, 3, 5),
    "Pop" to listOf(-1, 2, 4, 2, -1),
    "Jazz" to listOf(4, 2, -2, 2, 4),
    "Clásica" to listOf(5, 3, -1, 3, 4),
    "Graves" to listOf(8, 5, 1, 0, 0),
    "Vocal" to listOf(-2, 0, 4, 3, 1),
    "Personalizado" to listOf(0, 0, 0, 0, 0)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val settingsManager = remember { SettingsManager(context) }

    var isEqEnabled by remember { mutableStateOf(settingsManager.isEqEnabled) }
    var selectedPreset by remember { mutableStateOf(settingsManager.eqPreset) }
    var bandLevels by remember { mutableStateOf(settingsManager.eqBandLevelsDb) }
    var bassBoost by remember { mutableIntStateOf(settingsManager.bassBoostStrength) }
    var virtualizer by remember { mutableIntStateOf(settingsManager.virtualizerStrength) }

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
                        text = "Ecualizador y Efectos",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Atrás"
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            selectedPreset = "Plano"
                            bandLevels = listOf(0, 0, 0, 0, 0)
                            bassBoost = 0
                            virtualizer = 0
                            settingsManager.eqPreset = "Plano"
                            settingsManager.eqBandLevelsDb = bandLevels
                            settingsManager.bassBoostStrength = 0
                            settingsManager.virtualizerStrength = 0
                        }
                    ) {
                        Text(
                            text = "Restablecer",
                            color = AuraYellow,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = TrueBlack,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        text = "Activar Ecualizador y Efectos",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Aplica ecualización de 5 bandas, refuerzo de graves y virtualizador.",
                        color = MutedGray,
                        fontSize = 13.sp
                    )
                }
                Switch(
                    checked = isEqEnabled,
                    onCheckedChange = {
                        isEqEnabled = it
                        settingsManager.isEqEnabled = it
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = TrueBlack,
                        checkedTrackColor = AuraYellow,
                        checkedBorderColor = AuraYellow,
                        uncheckedThumbColor = Color(0xFFB0B0B0),
                        uncheckedTrackColor = Color(0xFF2C2C2E),
                        uncheckedBorderColor = Color(0xFF555558)
                    )
                )
            }

            HorizontalDivider(color = DividerGray, modifier = Modifier.padding(vertical = 12.dp))

            Text(
                text = "Preajustes",
                color = AuraYellow,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EqPresets.forEach { (presetName, presetBands) ->
                    val isSelected = selectedPreset == presetName
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isSelected) AuraYellow else SearchBarBg)
                            .clickable {
                                selectedPreset = presetName
                                settingsManager.eqPreset = presetName
                                if (presetName != "Personalizado") {
                                    bandLevels = presetBands
                                    settingsManager.eqBandLevelsDb = presetBands
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = presetName,
                            color = if (isSelected) TrueBlack else Color.White,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Bandas de Frecuencia",
                color = AuraYellow,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            EqBandLabels.forEachIndexed { index, label ->
                val dbValue = bandLevels.getOrElse(index) { 0 }
                val formattedDb = when {
                    dbValue > 0 -> "+$dbValue dB"
                    else -> "$dbValue dB"
                }

                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = label, color = Color.White, fontSize = 14.sp)
                        Text(
                            text = formattedDb,
                            color = if (dbValue != 0) AuraYellow else MutedGray,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Slider(
                        value = dbValue.toFloat(),
                        onValueChange = { newVal ->
                            val rounded = newVal.roundToInt().coerceIn(-15, 15)
                            val updated = bandLevels.toMutableList().apply {
                                if (index in indices) set(index, rounded)
                            }
                            bandLevels = updated
                            selectedPreset = "Personalizado"
                            settingsManager.eqPreset = "Personalizado"
                            settingsManager.eqBandLevelsDb = updated
                        },
                        valueRange = -15f..15f,
                        enabled = isEqEnabled,
                        colors = sliderColors
                    )
                }
            }

            HorizontalDivider(color = DividerGray, modifier = Modifier.padding(vertical = 12.dp))

            Text(
                text = "Efectos de Audio",
                color = AuraYellow,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )

            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val bassPercent = (bassBoost / 10f).roundToInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Refuerzo de Graves (Bass Boost)", color = Color.White, fontSize = 14.sp)
                    Text("$bassPercent%", color = MutedGray, fontSize = 13.sp)
                }
                Slider(
                    value = bassBoost.toFloat(),
                    onValueChange = {
                        val strength = it.roundToInt().coerceIn(0, 1000)
                        bassBoost = strength
                        settingsManager.bassBoostStrength = strength
                    },
                    valueRange = 0f..1000f,
                    enabled = isEqEnabled,
                    colors = sliderColors
                )
            }

            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val virtPercent = (virtualizer / 10f).roundToInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Virtualizador", color = Color.White, fontSize = 14.sp)
                    Text("$virtPercent%", color = MutedGray, fontSize = 13.sp)
                }
                Slider(
                    value = virtualizer.toFloat(),
                    onValueChange = {
                        val strength = it.roundToInt().coerceIn(0, 1000)
                        virtualizer = strength
                        settingsManager.virtualizerStrength = strength
                    },
                    valueRange = 0f..1000f,
                    enabled = isEqEnabled,
                    colors = sliderColors
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedButton(
                onClick = {
                    try {
                        val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                            putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                            putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                        }
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        Toast.makeText(
                            context,
                            "No hay ecualizador del sistema disponible",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFF48484A)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Text("Ecualizador del sistema")
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
