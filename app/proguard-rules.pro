# =============================================================================
# Rune Reader R8 / ProGuard Rules
# =============================================================================

# Preserve line numbers and source file names for readable release stack traces
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# -----------------------------------------------------------------------------
# kotlinx.serialization (DTOs, DataStore preferences/tokens, Navigation 3 NavKeys)
# -----------------------------------------------------------------------------
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt

# Keep serializers & companion objects on @Serializable classes
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class dev.vikingsen.runereader.**$$serializer { *; }
-keepclassmembers class dev.vikingsen.runereader.** {
    *** Companion;
}
-keepclasseswithmembers class dev.vikingsen.runereader.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Navigation 3 polymorphic NavKey route class names for SavedState serialization
-keep class * implements androidx.navigation3.runtime.NavKey { *; }

# Keep enum names serialized into DataStore preferences and Room string columns
-keep class dev.vikingsen.runereader.core.model.** { *; }

# -----------------------------------------------------------------------------
# Ktor / SLF4J / OkHttp
# -----------------------------------------------------------------------------
-dontwarn io.ktor.**
-dontwarn org.slf4j.**

# -----------------------------------------------------------------------------
# WorkManager Workers (instantiated reflectively by WorkerFactory)
# -----------------------------------------------------------------------------
-keep class dev.vikingsen.runereader.data.sync.ProgressSyncWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class dev.vikingsen.runereader.data.offline.PinnedDownloadWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
