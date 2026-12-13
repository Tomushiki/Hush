# Hush release shrink rules.
#
# The daemon is not started by Android: the app (or an `adb shell`) launches it
# with `app_process`, which loads com.margycode.hush.server.HushServer from the
# installed base APK by name. R8 may shrink and optimise everything else, but
# these classes and all their methods must keep their original names.
-keep class com.margycode.hush.server.** { *; }
-keepclassmembers class com.margycode.hush.server.** { *; }

# Keep the entry point even if the rule above ever gets narrowed.
-keep class com.margycode.hush.server.HushServer {
    public static void main(java.lang.String[]);
}

# Readable stack traces in logcat and in /data/local/tmp/hush/server.log.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Compose and AndroidX ship their own consumer rules; keep the usual noise quiet.
-dontwarn org.jetbrains.annotations.**
