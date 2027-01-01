# Keep Kotlinx Serialization generated serializers & companion objects
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep @kotlinx.serialization.Serializable class com.notifilm.app.** { *; }
-keep,includedescriptorclasses class com.notifilm.app.**$$serializer { *; }
-keepclassmembers class com.notifilm.app.** {
    *** Companion;
}
-keepclasseswithmembers class com.notifilm.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Room entities & DAOs safely
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep WorkManager CoroutineWorkers & BroadcastReceivers for reflection
-keep class com.notifilm.app.worker.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
