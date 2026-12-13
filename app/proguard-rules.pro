# FrameShift R8 configuration.
#
# Retrofit, OkHttp, Moshi (codegen), Room, WorkManager, Coroutines and Compose all ship consumer
# rules inside their AARs/JARs, so only app-specific rules belong here.

# Keep line numbers so crash reports from release builds are actionable, but hide source names.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
