# ProGuard & R8 optimization rules for Yuzin

# Preserve Room Database Entities and DAOs
-keep class androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keepclassmembers class * {
    @androidx.room.TypeConverter *;
}

# Preserve Moshi JSON models and adapters
-keepattributes *Annotation*, Signature, InnerClasses, EnclosingMethod
-keep @com.squareup.moshi.JsonClass class * { *; }
-keepclassmembers class * {
    @com.squareup.moshi.FromJson *;
    @com.squareup.moshi.ToJson *;
}

# Preserve Firebase AI Logic, App Check and Google Play Services
-keep class com.google.firebase.** { *; }
-dontwarn com.google.firebase.**
-keep class com.google.android.gms.** { *; }

# Preserve Coroutines internal stack frames
-keepclassmembernames class kotlinx.coroutines.internal.MainDispatcherFactory {
    java.lang.String getLoadPriority();
    kotlinx.coroutines.MainCoroutineDispatcher createDispatcher(java.util.List);
}
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory {
    public <init>();
}
