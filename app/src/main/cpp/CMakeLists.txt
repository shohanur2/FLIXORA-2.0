cmake_minimum_required(VERSION 3.22.1)
project(flixora_jni LANGUAGES CXX)

add_library(sparkbox_ffi SHARED IMPORTED)
set_target_properties(sparkbox_ffi PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libsparkbox_ffi.so"
)

add_library(flixora_jni SHARED sparkbox_jni.cpp)
target_compile_features(flixora_jni PRIVATE cxx_std_17)
target_link_libraries(flixora_jni PRIVATE sparkbox_ffi log)
