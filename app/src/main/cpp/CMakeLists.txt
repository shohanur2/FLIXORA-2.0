cmake_minimum_required(VERSION 3.22.1)
project(flixora_jni LANGUAGES CXX)

# Resolve SparkBoxCore at runtime. This avoids embedding the GitHub runner's
# absolute imported-library path in DT_NEEDED and keeps the APK ABI-local.
add_library(flixora_jni SHARED sparkbox_jni.cpp)
target_compile_features(flixora_jni PRIVATE cxx_std_17)
target_link_libraries(flixora_jni PRIVATE log dl)
