# ProGuard / R8 rules for hsocial Android
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations

# Keep core protocol, models, Noise crypto, and serialization types intact
-keep class app.hsocial.mobile.core.** { *; }
-keep class app.hsocial.mobile.features.remote.RemoteShortcutAction { *; }
-keep class app.hsocial.mobile.features.remote.RemoteShortcutAction$** { *; }
-keep class app.hsocial.mobile.features.remote.RemoteShortcutProfile { *; }
-keep class app.hsocial.mobile.features.remote.RemoteShortcutProfile$** { *; }

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault
-dontwarn kotlinx.serialization.**
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.hsocial.mobile.**$$serializer { *; }
-keepclassmembers class app.hsocial.mobile.** {
    *** Companion;
}
-keepclasseswithmembers class app.hsocial.mobile.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# BouncyCastle (X25519 / ChaCha20-Poly1305)
-keep class org.bouncycastle.crypto.** { *; }
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.jsse.**
