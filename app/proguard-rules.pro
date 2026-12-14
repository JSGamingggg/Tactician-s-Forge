# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Preserve source file and line numbers for Google Play Console crash symbolication
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Keep Firestore and Moshi data models intact in minified release AAB builds
-keep class com.example.data.model.** { *; }
-keep class com.example.data.repository.OverlayPinSnapshot { *; }
-keep class com.example.data.repository.LocalFavoriteRecord { *; }
-keep class com.example.update.** { *; }

# R8 full-mode: optional/transitive classes referenced by Firebase, Play
# services, credentials and Moshi are not all on the compile classpath.
-dontwarn com.google.**
-dontwarn com.squareup.**
-dontwarn okhttp3.**
-dontwarn retrofit2.**
-dontwarn androidx.credentials.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-keepattributes RuntimeVisibleAnnotations,RuntimeInvisibleAnnotations
-keep class com.example.data.** { *; }
-keep class com.example.update.** { *; }
-keep class com.example.notifications.** { *; }
-keep class com.example.overlay.** { *; }
-dontwarn androidx.**
-dontwarn kotlin.**
-dontwarn kotlinx.**
-dontwarn **

# CRASH FIX 14 Dec 2026: v1.0.207 (first R8-shrunk shipped build) auto-closed
# on open. The keep rules above were not enough - something loaded at startup
# (reflection/serialization/Compose/Firebase) was stripped or renamed.
# Working app beats small download: keep everything, no obfuscation, no
# optimisation, until shrink rules are proven on a real device.
-keep class ** { *; }
-keepnames class ** { *; }
-dontobfuscate
-dontoptimize
