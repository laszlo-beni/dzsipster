# Spotify App Remote
-keep class com.spotify.** { *; }
-keep interface com.spotify.** { *; }

# Moshi / Retrofit reflection
-keep class kotlin.reflect.jvm.internal.impl.builtins.BuiltInsLoaderImpl
-keepclassmembers class com.example.hitsterclone.data.** { *; }

# OkHttp uses platform-dependent classes
-dontwarn okhttp3.**
-dontwarn okio.**
