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

# Preserve line numbers and keep all app and critical runtime classes intact.
-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-dontobfuscate
-keep class com.example.** { *; }
-keep class de.fabmax.kool.** { *; }
-keepclasseswithmembernames,includedescriptorclasses class de.fabmax.kool.** {
    native <methods>;
}
-keep class korlibs.** { *; }
-keep class androidx.glance.** { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { public <init>(); }
-keep class androidx.room.** { *; }
-keep class androidx.datastore.** { *; }
-keepclasseswithmembers class **$$serializer { *; }
-keep class kotlinx.serialization.** { *; }
