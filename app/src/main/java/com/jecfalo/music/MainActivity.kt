package com.jecfalo.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.jecfalo.music.bluetooth.BluetoothCodecDetector
import com.jecfalo.music.player.PlayerScreen
import com.jecfalo.music.theme.MusicTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Configurar jaudiotagger para evitar crashes de java.awt
        org.jaudiotagger.tag.TagOptionSingleton.getInstance().isAndroid = true
        
        setContent {
            MusicTheme(darkTheme = true) { // Forcing dark mode for AMOLED testing
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    var isHiRes by remember { mutableStateOf(false) }
                    
                    isHiRes = BluetoothCodecDetector.isHiResOutputAvailable(this@MainActivity)

                    AppNavigation(isHiRes = isHiRes)
                }
            }
        }
    }
}
