cmake_minimum_required(VERSION 3.22.1)
project(flixora_jni LANGUAGES CXX)

# SparkBoxCore is produced by cargo-ndk without a guaranteed DT_SONAME.
# Tell CMake to link by library name, not by the runner's absolute build path.
add_library(sparkbox_ffi SHARED IMPORTED)
set_target_properties(sparkbox_ffi PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/../jniLibs/${ANDROID_ABI}/libsparkbox_ffi.so"
    IMPORTED_NO_SONAME TRUE
)

add_library(flixora_jni SHARED sparkbox_jni.cpp)
target_compile_features(flixora_jni PRIVATE cxx_std_17)
target_link_libraries(flixora_jni PRIVATE sparkbox_ffi log)
