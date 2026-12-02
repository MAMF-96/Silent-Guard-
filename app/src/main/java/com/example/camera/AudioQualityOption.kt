package com.example.camera

enum class AudioFormat(val label: String) { AAC("AAC"), WAV("WAV") }

enum class AudioBitrate(val label: String, val value: Int) { 
    B64("64 kbps", 64000), 
    B128("128 kbps", 128000), 
    B256("256 kbps", 256000) 
}
