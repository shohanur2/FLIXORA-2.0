package com.example.flixora20.data

internal object SparkBoxNative {
    init {
        System.loadLibrary("sparkbox_ffi")
        System.loadLibrary("flixora_jni")
    }

    external fun home(): String
}
