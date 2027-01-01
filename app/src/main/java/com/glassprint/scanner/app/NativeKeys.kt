package com.glassprint.scanner.app

object NativeKeys {
    init {
        System.loadLibrary("quiz_keys")
    }

    external fun getOpenAiKey(): String
}
