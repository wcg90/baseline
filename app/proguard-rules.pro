# ==============================================================================
# Baseline ProGuard / R8 Rules
# ==============================================================================

# ------------------------------------------------------------------------------
# Kotlinx Serialization
# ------------------------------------------------------------------------------
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.SerializationKt

-keep @kotlinx.serialization.Serializable class com.baseline.app.** { *; }
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$Companion Companion;
}
-keepclasseswithmembers class <1>$Companion {
    kotlinx.serialization.KSerializer serializer(...);
}

# ------------------------------------------------------------------------------
# Room Persistence Library
# ------------------------------------------------------------------------------
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class com.baseline.app.data.local.** { *; }
-keep @androidx.room.Dao class com.baseline.app.data.local.** { *; }
-keep class com.baseline.app.data.local.**_Impl { *; }
-dontwarn androidx.room.paging.**

# ------------------------------------------------------------------------------
# Android Health Connect SDK
# ------------------------------------------------------------------------------
-keep class androidx.health.connect.client.** { *; }
-keep class androidx.health.platform.client.** { *; }
-keepclassmembers class * implements android.os.Parcelable {
    public static final ** CREATOR;
}
-dontwarn androidx.health.connect.**
-dontwarn androidx.health.platform.**

# ------------------------------------------------------------------------------
# WorkManager & Jetpack Glance
# ------------------------------------------------------------------------------
-keep class * extends androidx.work.CoroutineWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class com.baseline.app.notifications.MorningBriefWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * implements androidx.glance.appwidget.action.ActionCallback {
    public <init>();
}
-keep class * extends androidx.glance.appwidget.GlanceAppWidgetReceiver {
    public <init>();
}
-keep class com.baseline.app.widget.** { *; }
-keep class androidx.glance.** { *; }
-dontwarn androidx.glance.**

# ------------------------------------------------------------------------------
# Enums (serialized in DataStore, backups, and Room/domain mappers)
# ------------------------------------------------------------------------------
-keep enum com.baseline.app.domain.model.** { *; }
-keepclassmembers enum com.baseline.app.domain.model.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-keep enum com.baseline.app.data.preferences.** { *; }
-keepclassmembers enum com.baseline.app.data.preferences.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# ------------------------------------------------------------------------------
# Coroutines
# ------------------------------------------------------------------------------
-dontwarn kotlinx.coroutines.debug.**
