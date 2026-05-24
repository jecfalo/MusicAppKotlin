# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# Preserve line number information for debugging stack traces.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ---- Jaudiotagger ----
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
-dontwarn javax.imageio.**

# ---- Media3 / ExoPlayer ----
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# ---- Coil ----
-dontwarn coil.**

# ---- Compose ----
-dontwarn androidx.compose.**

# ---- Keep Kotlin data classes used with reflection ----
-keepclassmembers class com.jecfalo.music.library.model.** {
    *;
}

# ---- Keep the PlaybackService for MediaSession ----
-keep class com.jecfalo.music.player.PlaybackService { *; }