package com.example.flixora20.data

internal object SparkBoxNative {
    init {
        System.loadLibrary("sparkbox_ffi")
        System.loadLibrary("flixora_jni")
    }

    external fun home(): String
    external fun setBlockAdult(blocked: Boolean): String
    external fun search(query: String, page: Int, perPage: Int): String
    external fun detailRich(itemJson: String): String
    external fun playDetail(itemJson: String): String
    external fun seasons(subjectId: String): String
    external fun streams(detailJson: String, season: Int, episode: Int, isSeries: Boolean): String
}
