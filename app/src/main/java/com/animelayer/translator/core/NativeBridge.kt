package com.animelayer.translator.core

object NativeBridge {
    private external fun nativeAbiVersion(): Int

    val isAvailable: Boolean by lazy {
        runCatching {
            System.loadLibrary("alt_native")
            nativeAbiVersion() == 1
        }.getOrDefault(false)
    }
}
