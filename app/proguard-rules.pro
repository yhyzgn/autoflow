# Keep Kotlinx Serialization generated serializers & metadata
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.neo.autoflow.core.**$$serializer { *; }
-keepclassmembers class dev.neo.autoflow.core.** {
    *** Companion;
}
-keepclasseswithmembers class dev.neo.autoflow.core.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep libadb-android, Conscrypt JNI, and SPAKE2 native bindings
-keep class io.github.muntashirakon.adb.** { *; }
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**
-keep class io.github.muntashirakon.crypto.spake2.** { *; }
-dontwarn io.github.muntashirakon.crypto.spake2.**

# Keep BouncyCastle provider classes invoked reflectively for X.509 certificates
-keep class org.bouncycastle.jce.provider.BouncyCastleProvider { *; }
-keep class org.bouncycastle.jcajce.provider.** { *; }
-dontwarn org.bouncycastle.**
