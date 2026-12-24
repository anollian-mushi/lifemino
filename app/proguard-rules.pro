# Readable error reports.
-keepattributes SourceFile,LineNumberTable

# Databases are created by name: our own, and the one of WorkManager, which the widgets use.
-keep class * extends androidx.room3.RoomDatabase { <init>(); }
-keep class * extends androidx.room.RoomDatabase { <init>(); }
