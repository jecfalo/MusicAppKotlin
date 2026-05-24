package com.jecfalo.music.bluetooth

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager

object BluetoothCodecDetector {

    /**
     * Attempts to detect if the currently connected audio output device supports high-resolution audio formats.
     * This checks the sample rates and encodings supported by the device.
     */
    fun isHiResOutputAvailable(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        for (device in devices) {
            // Check if it's a Bluetooth A2DP device or a wired headset
            if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                device.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                device.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_USB_HEADSET) {

                // Check for high-resolution sample rates (>44.1kHz)
                val sampleRates = device.sampleRates
                val hasHighSampleRate = sampleRates.any { it > 44100 }

                // Alternatively, we can check for specific encodings if available (e.g. AAC, LDAC, APTX).
                // Usually LDAC isn't directly exposed as ENCODING_LDAC on all API levels, 
                // but checking sample rates and channel counts is a good proxy for Hi-Res support.
                
                // In API 33+, we have AudioFormat.ENCODING_LDAC, but for wider support we use raw values or sample rates.
                if (hasHighSampleRate) {
                    return true
                }
            }
        }
        return false
    }
}
