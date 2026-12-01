#include <jni.h>
#include <string>
#include "sparkbox_core.h"

extern "C" JNIEXPORT jstring JNICALL
Java_com_example_flixora20_data_SparkBoxNative_home(JNIEnv *env, jobject) {
    char *raw = sparkbox_home();
    if (raw == nullptr) {
        return env->NewStringUTF("{\"ok\":false,\"error\":\"SparkBoxCore returned an empty response\"}");
    }

    jstring result = env->NewStringUTF(raw);
    sparkbox_free_string(raw);
    return result;
}
