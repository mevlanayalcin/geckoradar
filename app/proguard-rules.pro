# Preserve WorkManager / Startup / Solana Mobile MWA reflective constructors under R8 full mode
-keep class androidx.work.** { *; }
-keep class androidx.startup.** { *; }
-keep class com.solanamobile.** { *; }
-keep class com.solana.** { *; }
-keep class com.funkatronics.** { *; }
-keep class com.geckoradar.widget.** { *; }
-keep class com.geckoradar.sentinel.** { *; }
-dontwarn com.google.mlkit.**
-dontwarn androidx.camera.**
