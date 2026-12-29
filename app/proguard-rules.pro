# Amberly ProGuard / R8 Rules
# Keep source line numbers for readable stack traces while hiding original filenames in release builds.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Room entities and database subclasses
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }

# Keep Coil image loader internals referenced via reflection
-dontwarn coil.**
