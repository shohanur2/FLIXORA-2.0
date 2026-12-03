package com.example.flixora20.data

internal object SparkBoxNative {
    init {
        // Load the Rust cdylib first; JNI resolves its exported C ABI by name.
        System.loadLibrary("sparkbox_ffi")
        System.loadLibrary("flixora_jni")
    }

    external fun version(): String
    external fun setBlockAdult(blocked: Boolean): String
    external fun home(): String
    external fun suggest(query: String): String
    external fun search(query: String, page: Int, perPage: Int): String
    external fun detailRich(itemJson: String): String
    external fun playDetail(itemJson: String): String
    external fun seasons(subjectId: String): String
    external fun streams(detailJson: String, season: Int, episode: Int, isSeries: Boolean): String
    external fun streamsFast(detailJson: String, season: Int, episode: Int, isSeries: Boolean): String
    external fun typeLabel(subjectType: Int): String
    external fun streamKinds(): String
}
