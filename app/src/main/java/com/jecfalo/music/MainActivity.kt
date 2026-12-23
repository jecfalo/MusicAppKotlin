package com.jecfalo.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.jecfalo.music.bluetooth.BluetoothCodecDetector
import com.jecfalo.music.library.LibraryViewModel
import com.jecfalo.music.theme.MusicTheme

class MainActivity : ComponentActivity() {

    private val libraryViewModel: LibraryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MusicTheme(darkTheme = true) { // Forcing dark mode for AMOLED testing
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val isHiRes = remember {
                        BluetoothCodecDetector.isHiResOutputAvailable(this@MainActivity)
                    }

                    AppNavigation(
                        isHiRes = isHiRes,
                        libraryViewModel = libraryViewModel
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        libraryViewModel.restoreSearchIndexIfNeeded()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            (application as? AuraApplication)?.trimUiCaches()
            libraryViewModel.trimMemoryForBackground()
        }
        super.onStop()
    }
}
