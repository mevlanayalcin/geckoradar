# Preserve Room / WorkManager / Startup reflective constructors under R8 full mode
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class androidx.room.** { *; }
-keep class androidx.work.** { *; }
-keep class androidx.startup.** { *; }
-keep class com.solanamobile.** { *; }
-keep class com.geckoradar.widget.** { *; }
-keep class com.geckoradar.sentinel.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn androidx.camera.**
