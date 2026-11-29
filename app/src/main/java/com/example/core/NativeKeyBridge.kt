package com.example.core

object NativeKeyBridge {

    private val nativeLoaded: Boolean = runCatching {
        System.loadLibrary("pao_native")
        true
    }.getOrDefault(false)

    @JvmStatic
    external fun nativeGetLockKey(): String

    fun getMasterKey(): String {
        if (nativeLoaded) {
            val fromNative = runCatching { nativeGetLockKey() }.getOrNull()
            if (!fromNative.isNullOrEmpty()) return fromNative
        }
        return decodeKeyFallback()
    }

    // Obfuscated byte reconstruction when native .so is absent (e.g. JVM unit tests / NDK-less build)
    private fun decodeKeyFallback(): String {
        val mask = intArrayOf(0x5A, 0x3C, 0x71, 0x19, 0x6E, 0x24, 0x4D, 0x83)
        val encoded = intArrayOf(
            0x0A, 0x7D, 0x3E, 0x46, 0x38, 0x16, 0x1F, 0xC2,
            0x03, 0x63, 0x3F, 0x5C, 0x3A, 0x7B, 0x0C, 0xC6,
            0x09, 0x0E, 0x44, 0x2F, 0x31, 0x68, 0x02, 0xC0,
            0x11, 0x63, 0x3A, 0x5C, 0x37, 0x7B, 0x7F, 0xB3,
            0x68, 0x0A
        )
        val chars = CharArray(encoded.size)
        for (i in encoded.indices) {
            chars[i] = (encoded[i] xor mask[i % mask.size]).toChar()
        }
        return String(chars)
    }
}
