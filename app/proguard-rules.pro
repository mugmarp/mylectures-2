# ProGuard / R8 Rules for Lectures (MUST Timetable & Student Companion)
#
# Libraries (Kotlin Coroutines, Jetpack Compose, Lifecycle, Navigation, Room,
# WorkManager, OkHttp, Firebase) bundle their own consumer ProGuard rules.
# Keep only rules required for app entry points, Room reflection, Firestore
# @PropertyName fields, sync DTOs, and Credential Manager Play Services hooks.

# --- General Android & Readable Crash Traces ---
-keepattributes SourceFile,LineNumberTable
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod

# --- Room Persistence Library ---
-keep class androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep @androidx.room.TypeConverter class * { *; }
-keepclassmembers class * {
    @androidx.room.Dao *;
    @androidx.room.Database *;
    @androidx.room.Entity *;
    @androidx.room.TypeConverter *;
}

# --- WorkManager & BroadcastReceivers ---
-keep class * extends androidx.work.ListenableWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}
-keep class * extends android.content.BroadcastReceiver {
    public <init>();
}

# --- Targeted Cloud Sync DTOs ---
-keep class com.lectures.core.sync.UserSettingsSyncPayload { *; }
-keep class com.lectures.core.sync.SyncAccountInfo { *; }
-keep class com.lectures.core.sync.SyncMergeStats { *; }
-keep enum com.lectures.core.sync.SyncState { *; }

# --- Firebase, Credentials, and Networking ---
-dontwarn kotlinx.coroutines.**
-dontwarn androidx.compose.**
-dontwarn com.google.firebase.**
-dontwarn com.google.android.gms.**
-dontwarn androidx.credentials.**
-dontwarn okhttp3.**
-dontwarn okio.**
-keepclassmembers class * {
    @com.google.firebase.firestore.PropertyName <fields>;
    @com.google.firebase.firestore.PropertyName <methods>;
}
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
