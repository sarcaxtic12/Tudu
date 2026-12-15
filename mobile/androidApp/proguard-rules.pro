# Tudu Android Release R8 / ProGuard Rules

# ---------------------------------------------------------------------------
# General reflection & metadata attributes
# ---------------------------------------------------------------------------
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod, RuntimeVisibleAnnotations

# ---------------------------------------------------------------------------
# 1. Room 3 (androidx.room3) & Bundled SQLite (androidx.sqlite)
# ---------------------------------------------------------------------------
-keep class * extends androidx.room3.RoomDatabase {
    public <init>(...);
    *;
}
-keep class * implements androidx.room3.RoomDatabaseConstructor {
    *;
}
-keep class com.hyder.tudu.data.local.*_Impl {
    public <init>(...);
    *;
}
-keep @androidx.room3.Entity class * { *; }
-keep @androidx.room3.Dao class * { *; }
-keep class com.hyder.tudu.data.local.** { *; }

-keep class androidx.sqlite.driver.bundled.** {
    native <methods>;
    *;
}

# ---------------------------------------------------------------------------
# 2. kotlinx.serialization & DTOs
# ---------------------------------------------------------------------------
-keep,includedescriptorclasses class kotlinx.serialization.** { *; }
-keep class * implements kotlinx.serialization.KSerializer { *; }

-keep @kotlinx.serialization.Serializable class * {
    *;
}
-keepclassmembers class * {
    *** serializer(...);
}
-keepclassmembers class **$Companion {
    public *** serializer(...);
}
-keep class **$$serializer { *; }

-keep class com.hyder.tudu.shared.sync.** { *; }
-keep class com.hyder.tudu.shared.TaskSubtask { *; }
-keep class com.hyder.tudu.shared.TaskSubtask$** { *; }
-keep class com.hyder.tudu.feature.settings.PaymentInstrumentConfig { *; }
-keep class com.hyder.tudu.feature.settings.PaymentInstrumentConfig$** { *; }

# ---------------------------------------------------------------------------
# 3. Ktor 3.6 CIO & Kotlin Coroutines
# ---------------------------------------------------------------------------
-keep class * implements io.ktor.client.HttpClientEngineContainer { *; }
-keep class io.ktor.client.engine.cio.** { *; }
-keep class * implements kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class * implements kotlinx.coroutines.CoroutineExceptionHandler { *; }

# ---------------------------------------------------------------------------
# 4. Android Components & WorkManager Workers
# ---------------------------------------------------------------------------
-keep class com.hyder.tudu.MainActivity { *; }
-keep class com.hyder.tudu.TuduApplication { *; }
-keep class com.hyder.tudu.service.TuduNotificationListenerService { *; }
-keep class com.hyder.tudu.service.FocusTimerForegroundService { *; }
-keep class com.hyder.tudu.service.FocusTimerActionReceiver { *; }
-keep class com.hyder.tudu.service.TaskReminderReceiver { *; }

-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.hyder.tudu.sync.TuduSyncWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.hyder.tudu.sync.TuduEvictionWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.hyder.tudu.sync.TuduNotificationFlushWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.hyder.tudu.sync.TuduListenerHealthWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

# ---------------------------------------------------------------------------
# 5. Compose Multiplatform Resources (bundled Inter TTF fonts & Res accessors)
# ---------------------------------------------------------------------------
-keep class com.hyder.tudu.core.designsystem.resources.** { *; }
-keep class tudu.core.designsystem.generated.resources.** { *; }
-keep class tudumobile.composeapp.generated.resources.** { *; }
-keep class org.jetbrains.compose.resources.** { *; }
