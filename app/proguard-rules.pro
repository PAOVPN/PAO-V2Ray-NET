# R8 / ProGuard Obfuscation & Keep Rules for PAO V2Ray NET

-repackageclasses 'o'
-allowaccessmodification
-keepattributes Signature,*Annotation*,InnerClasses,EnclosingMethod

# 1. C++ Native JNI Bridge (must not be renamed or stripped)
-keepclasseswithmembernames class * {
    native <methods>;
}
-keep class com.example.core.NativeKeyBridge { *; }

# 2. Xray Core / LibXray / Go Mobile Bindings
-keep class libv2ray.** { *; }
-keep class libXray.** { *; }
-keep class go.** { *; }
-dontwarn libv2ray.**
-dontwarn libXray.**
-dontwarn go.**

# 3. Gson Serialization Keep Rules
-keep class com.google.gson.** { *; }
-keepclassmembers class * {
    @com.google.gson.annotations.SerializedName <fields>;
}
-dontwarn com.google.gson.**

# 4. Kotlin Coroutines Keep Rules
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# 5. OkHttp & Android VPN Service / Models
-keep class com.example.vpn.PaoVpnService { *; }
-keep class com.example.model.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
