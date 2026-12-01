#include <jni.h>
#include <string>
#include "sparkbox_core.h"

namespace {
std::string toUtf8(JNIEnv *env, jstring value) {
    if (value == nullptr) return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

jstring fromRust(JNIEnv *env, char *raw) {
    if (raw == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"SparkBoxCore returned an empty response\"}");
    }
    jstring result = env->NewStringUTF(raw);
    sparkbox_free_string(raw);
    return result;
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_home(JNIEnv *env, jobject) {
    return fromRust(env, sparkbox_home());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_setBlockAdult(JNIEnv *env, jobject, jboolean blocked) {
    return fromRust(env, sparkbox_set_block_adult(blocked == JNI_TRUE ? 1 : 0));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_search(JNIEnv *env, jobject, jstring query, jint page, jint perPage) {
    const std::string q = toUtf8(env, query);
    return fromRust(env, sparkbox_search(q.c_str(), page, perPage));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_detailRich(JNIEnv *env, jobject, jstring itemJson) {
    const std::string json = toUtf8(env, itemJson);
    return fromRust(env, sparkbox_detail_rich(json.c_str()));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_playDetail(JNIEnv *env, jobject, jstring itemJson) {
    const std::string json = toUtf8(env, itemJson);
    return fromRust(env, sparkbox_play_detail(json.c_str()));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_seasons(JNIEnv *env, jobject, jstring subjectId) {
    const std::string id = toUtf8(env, subjectId);
    return fromRust(env, sparkbox_seasons(id.c_str()));
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_streams(JNIEnv *env, jobject, jstring detailJson, jint season, jint episode, jboolean isSeries) {
    const std::string json = toUtf8(env, detailJson);
    return fromRust(env, sparkbox_streams(json.c_str(), season, episode, isSeries == JNI_TRUE ? 1 : 0));
}
