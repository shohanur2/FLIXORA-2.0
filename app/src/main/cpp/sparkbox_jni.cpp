#include <jni.h>
#include <dlfcn.h>
#include <mutex>
#include <string>

namespace {
using CStringResult = char *;
using VersionFn = CStringResult (*)();
using AdultFn = CStringResult (*)(int);
using HomeFn = CStringResult (*)();
using SuggestFn = CStringResult (*)(const char *);
using SearchFn = CStringResult (*)(const char *, int, int);
using ItemFn = CStringResult (*)(const char *);
using SeasonsFn = CStringResult (*)(const char *);
using StreamsFn = CStringResult (*)(const char *, int, int, int);
using LabelFn = CStringResult (*)(int);
using FreeFn = void (*)(char *);

void *coreHandle() {
    static void *handle = dlopen("libsparkbox_ffi.so", RTLD_NOW);
    return handle;
}

template <typename T>
T symbol(const char *name) {
    void *handle = coreHandle();
    return handle == nullptr ? nullptr : reinterpret_cast<T>(dlsym(handle, name));
}

std::string toUtf8(JNIEnv *env, jstring value) {
    if (value == nullptr) return {};
    const char *chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

jstring errorJson(JNIEnv *env, const char *message) {
    std::string json = "{\"ok\":false,\"error\":\"";
    json += message;
    json += "\"}";
    return env->NewStringUTF(json.c_str());
}

jstring invoke(JNIEnv *env, CStringResult raw) {
    if (raw == nullptr) return errorJson(env, "SparkBoxCore returned an empty response");
    jstring result = env->NewStringUTF(raw);
    if (auto freeFn = symbol<FreeFn>("sparkbox_free_string")) freeFn(raw);
    return result;
}

template <typename Fn, typename... Args>
jstring call(JNIEnv *env, const char *name, Args... args) {
    Fn fn = symbol<Fn>(name);
    if (fn == nullptr) return errorJson(env, "SparkBoxCore native symbol unavailable");
    return invoke(env, fn(args...));
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_version(JNIEnv *env, jobject) {
    return call<VersionFn>(env, "sparkbox_core_version");
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_setBlockAdult(JNIEnv *env, jobject, jboolean blocked) {
    return call<AdultFn>(env, "sparkbox_set_block_adult", blocked == JNI_TRUE ? 1 : 0);
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_home(JNIEnv *env, jobject) {
    return call<HomeFn>(env, "sparkbox_home");
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_suggest(JNIEnv *env, jobject, jstring query) {
    const std::string q = toUtf8(env, query);
    return call<SuggestFn>(env, "sparkbox_suggest", q.c_str());
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_search(JNIEnv *env, jobject, jstring query, jint page, jint perPage) {
    const std::string q = toUtf8(env, query);
    return call<SearchFn>(env, "sparkbox_search", q.c_str(), static_cast<int>(page), static_cast<int>(perPage));
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_detailRich(JNIEnv *env, jobject, jstring itemJson) {
    const std::string json = toUtf8(env, itemJson);
    return call<ItemFn>(env, "sparkbox_detail_rich", json.c_str());
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_playDetail(JNIEnv *env, jobject, jstring itemJson) {
    const std::string json = toUtf8(env, itemJson);
    return call<ItemFn>(env, "sparkbox_play_detail", json.c_str());
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_seasons(JNIEnv *env, jobject, jstring subjectId) {
    const std::string id = toUtf8(env, subjectId);
    return call<SeasonsFn>(env, "sparkbox_seasons", id.c_str());
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_streams(JNIEnv *env, jobject, jstring detailJson, jint season, jint episode, jboolean isSeries) {
    const std::string json = toUtf8(env, detailJson);
    return call<StreamsFn>(env, "sparkbox_streams", json.c_str(), static_cast<int>(season), static_cast<int>(episode), isSeries == JNI_TRUE ? 1 : 0);
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_typeLabel(JNIEnv *env, jobject, jint subjectType) {
    return call<LabelFn>(env, "sparkbox_type_label", static_cast<int>(subjectType));
}
extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_streamKinds(JNIEnv *env, jobject) {
    using KindsFn = CStringResult (*)();
    return call<KindsFn>(env, "sparkbox_stream_kinds");
}
