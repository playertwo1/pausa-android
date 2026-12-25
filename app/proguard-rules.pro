# Regras ProGuard / R8 para Pausa Android (MVP 0.1.0-alpha.1)

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.pausa.android.**$$serializer { *; }
-keepclassmembers class com.pausa.android.** {
    *** Companion;
}
-keepclasseswithmembers class com.pausa.android.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room Database e entidades
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Ponte JNI futura (whisper.cpp)
-keep class com.pausa.android.core.asr.WhisperNativeBridge {
    native <methods>;
}
