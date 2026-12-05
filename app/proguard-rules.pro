# SQLCipher is called from native code; keep its classes intact.
-keep class net.zetetic.database.** { *; }
-keep class net.zetetic.database.sqlcipher.** { *; }
-dontwarn net.zetetic.database.**

# OkHttp ships its own consumer rules; these only silence optional platform warnings.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Keep names readable so Sentry crash reports make sense without uploading mapping files
# (and without an auth token in the build). Unused code is still removed.
-dontobfuscate
