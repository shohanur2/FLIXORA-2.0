# Keep this file minimal. Add rules only when a dependency requires them.

# JNI entry points are resolved by their exported native method names.
-keep class com.example.flixora20.data.SparkBoxNative { *; }

# MovieBox-Tui JNI entry points are looked up by their exported JVM names.
-keep class com.example.flixora20.data.MovieBoxTuiNative { *; }
